package com.example.normpix.finance.data

import android.content.ContentValues
import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import com.example.normpix.banks.BankCatalog
import com.example.normpix.finance.domain.AccountKind
import com.example.normpix.storage.DatabaseEngine
import com.example.normpix.storage.insertOrThrow
import com.example.normpix.storage.rawQuery
import com.example.normpix.storage.transaction
import java.io.Closeable
import java.time.LocalDateTime

/**
 * Local SQLite database for the expense tracker (accounts, categories,
 * transactions, budgets, recurring rules, ledger settings).
 *
 * Lives in its own file, separate from the reminders database, so each
 * feature migrates independently. Integrity rules that must never be violated
 * (positive amounts, transfer shape, foreign keys) are enforced here as well
 * as in the repository, so even a bug upstream can't write an impossible
 * ledger.
 *
 * Pass a null [name] for a private in-memory database (tests, the sample data). [engine] opens the file: plain SQLite unless
 * another is given - the app gives the encrypted one (see `storage/EncryptedDatabases`).
 */
class FinanceDatabase(
    context: Context,
    name: String? = DB_NAME,
    private val clock: () -> LocalDateTime = { LocalDateTime.now() },
    engine: DatabaseEngine = DatabaseEngine.Plain,
) : Closeable {
    private val helper = engine.open(
        context.applicationContext,
        name,
        object : SupportSQLiteOpenHelper.Callback(VERSION) {
            override fun onConfigure(db: SupportSQLiteDatabase) {
                db.setForeignKeyConstraintsEnabled(true)
                if (name != null) {
                    runCatching { db.enableWriteAheadLogging() }
                    if (!db.isReadOnly) {
                        runCatching { db.query("PRAGMA synchronous = NORMAL").use { it.moveToFirst() } }
                    }
                }
                if (!db.isReadOnly) {
                    runCatching { db.query("PRAGMA temp_store = MEMORY").use { it.moveToFirst() } }
                }
            }

            override fun onCreate(db: SupportSQLiteDatabase) {
                createSchema(db)
                seedDefaults(db, clock())
                db.execSQL(
                    "INSERT OR REPLACE INTO $META (key, value) VALUES (?, ?)",
                    arrayOf<Any>(META_BRAND_ICONS_MIGRATED, "1"),
                )
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                // Version 1 is the first schema. Migrations add `if (oldVersion < N) { ... }`
                // steps here (ALTER TABLE / new tables), never drop-and-recreate, so users
                // keep their financial history.
                if (oldVersion < 2) addBanks(db)
                if (oldVersion < 3) addSubCategories(db)
                if (oldVersion < 4) addCreditLimits(db)
                if (oldVersion < 5) addPeople(db)
                if (oldVersion < 6) addRulePeople(db)
                if (oldVersion < 7) migrateBrandCategoryIcons(db)
                if (oldVersion < 8) addTransactionPictures(db)
                if (oldVersion < 9) addBillingDays(db)
                if (oldVersion < 10) addAccountNumbers(db)
                if (oldVersion < 11) addNewDefaultCategories(db, clock())
                if (oldVersion < 12) addAccountNumberStarts(db)
                if (oldVersion < 13) addDefaultFamilies(db, clock(), CategorySuggestions.addedIn13)
                if (oldVersion < 14) addLoanColumns(db)
                if (oldVersion < 15) addTags(db)
                if (oldVersion < 16) addGoals(db)
                if (oldVersion < 17) addSplitGroup(db)
                if (oldVersion < 18) addDebts(db)
                if (oldVersion < 19) addBulkEmis(db)
            }

            override fun onOpen(db: SupportSQLiteDatabase) {
                migrateBrandCategoryIconsIfNeeded(db)
                // A safety net, not a migration: a database whose version says it has every column but which lacks one (a build that
                // numbered its versions differently, a restore of an older file) would refuse every account write. Only ever adds.
                runCatching { ensureAccountColumns(db) }
                // The same for the two tag tables (version 15): every read of a transaction reads its tags, so a database numbered 15
                // without them would show no history at all. Only ever creates what is missing; never touches a row.
                runCatching { if (!db.isReadOnly) addTags(db) }
                // And the goals table (version 16): the ledger reads every goal with the rest of its reference data, so a database
                // numbered 16 without it would not load at all. The same: only ever creates what is missing, never touches a row.
                runCatching { if (!db.isReadOnly) addGoals(db) }
                // And the split group on transactions (version 17): every read of a transaction names the column, so a database numbered
                // 17 without it would show no history at all. Only ever adds the empty column and its index; never touches a row.
                runCatching { if (!db.isReadOnly) addSplitGroup(db) }
                // And the money owed between the user and people (version 18): read with the rest of the reference data, so a database
                // numbered 18 without the table would not load. Only ever creates what is missing; never touches a row.
                runCatching { if (!db.isReadOnly) addDebts(db) }
                // And bulk-purchase / credit-card EMI links (version 19): only adds missing columns/index; never touches a row.
                runCatching { if (!db.isReadOnly) addBulkEmis(db) }
            }
        },
    ).apply {
        if (name != null) setWriteAheadLoggingEnabled(true)
    }

    /** The database, opened - and made, or brought up to this version - the first time it is asked for. */
    val writableDatabase: SupportSQLiteDatabase get() = helper.writableDatabase

    val readableDatabase: SupportSQLiteDatabase get() = helper.readableDatabase

    override fun close() = helper.close()

    companion object {
        const val DB_NAME = "normpix_finance.db"
        const val VERSION = 19

        /**
         * The five columns that make an account a loan (version 14): all empty for an account that is not one.
         * An account is a loan when `loan_principal` is not null.
         */
        private val LOAN_COLUMNS = listOf(
            "loan_principal" to "INTEGER",
            "loan_rate_bp" to "INTEGER",
            "loan_tenure_months" to "INTEGER",
            "loan_emi" to "INTEGER",
            "loan_start" to "INTEGER",
        )

        /**
         * Additional columns for hidden child EMI sub-loans tied to a parent card or bank account (version 19):
         * all empty for standalone loans and regular accounts.
         */
        private val SUB_LOAN_COLUMNS = listOf(
            "loan_parent_account_id" to "INTEGER",
            "loan_tax_bp" to "INTEGER",
            "loan_category_id" to "INTEGER",
        )

        /** The columns an account has beyond its first ones, as the migrations from version 2 on add them, with their types. */
        private val ACCOUNT_EXTRA_COLUMNS = listOf(
            "bank_key" to "TEXT",
            "credit_limit" to "INTEGER",
            "statement_day" to "INTEGER",
            "due_day" to "INTEGER",
            "number_ending" to "TEXT",
            "card_id" to "TEXT",
            "number_start" to "TEXT",
        ) + LOAN_COLUMNS + SUB_LOAN_COLUMNS

        /** Adds any of [ACCOUNT_EXTRA_COLUMNS] the accounts table lacks (empty for every account, as the migrations leave them). */
        fun ensureAccountColumns(db: SupportSQLiteDatabase) {
            if (db.isReadOnly) return
            val have = db.rawQuery("PRAGMA table_info(accounts)", null).use { cursor ->
                buildSet { while (cursor.moveToNext()) add(cursor.getString(cursor.getColumnIndexOrThrow("name"))) }
            }
            if (have.isEmpty()) return
            for ((column, type) in ACCOUNT_EXTRA_COLUMNS) {
                if (column !in have) db.execSQL("ALTER TABLE accounts ADD COLUMN $column $type")
            }
        }

        const val ACCOUNTS = "accounts"
        const val PEOPLE = "people"
        const val BANKS = "banks"
        const val CATEGORIES = "categories"
        const val TRANSACTIONS = "transactions"
        const val BUDGETS = "budgets"
        const val RECURRING_RULES = "recurring_rules"
        const val META = "meta"

        /** `meta` flag set to `"1"` once [migrateBrandCategoryIcons] has run so `onOpen` skips redundant updates. */
        const val META_BRAND_ICONS_MIGRATED = "brand_icons_migrated"

        /** The tags the user named (version 15). */
        const val TAGS = "tags"

        /** Which tag is on which transaction (version 15): one row a link, gone with either side. */
        const val TRANSACTION_TAGS = "transaction_tags"

        /** The savings goals the user set (version 16). */
        const val GOALS = "goals"

        /** Money lent and borrowed between the user and the people (version 18). */
        const val DEBTS = "debts"

        fun createSchema(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE $ACCOUNTS (
                  id INTEGER PRIMARY KEY AUTOINCREMENT,
                  name TEXT NOT NULL,
                  kind TEXT NOT NULL,
                  opening_balance INTEGER NOT NULL DEFAULT 0,
                  archived INTEGER NOT NULL DEFAULT 0,
                  sort_order INTEGER NOT NULL DEFAULT 0,
                  created_at INTEGER NOT NULL,
                  updated_at INTEGER NOT NULL,
                  bank_key TEXT,
                  credit_limit INTEGER,
                  statement_day INTEGER,
                  due_day INTEGER,
                  number_ending TEXT,
                  card_id TEXT,
                  number_start TEXT,
                  loan_principal INTEGER,
                  loan_rate_bp INTEGER,
                  loan_tenure_months INTEGER,
                  loan_emi INTEGER,
                  loan_start INTEGER,
                  loan_parent_account_id INTEGER REFERENCES accounts(id) ON DELETE SET NULL,
                  loan_tax_bp INTEGER,
                  loan_category_id INTEGER REFERENCES categories(id) ON DELETE SET NULL
                )
                """.trimIndent(),
            )
            createBanksTable(db)
            createPeopleTable(db)
            db.execSQL(
                """
                CREATE TABLE $CATEGORIES (
                  id INTEGER PRIMARY KEY AUTOINCREMENT,
                  name TEXT NOT NULL,
                  type TEXT NOT NULL CHECK (type IN ('expense', 'income')),
                  icon TEXT NOT NULL,
                  color INTEGER NOT NULL DEFAULT 0,
                  archived INTEGER NOT NULL DEFAULT 0,
                  sort_order INTEGER NOT NULL DEFAULT 0,
                  created_at INTEGER NOT NULL,
                  updated_at INTEGER NOT NULL,
                  parent_id INTEGER REFERENCES $CATEGORIES(id)
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX idx_category_parent ON $CATEGORIES(parent_id)")
            db.execSQL(
                """
                CREATE TABLE $RECURRING_RULES (
                  id INTEGER PRIMARY KEY AUTOINCREMENT,
                  type TEXT NOT NULL CHECK (type IN ('expense', 'income', 'transfer')),
                  amount INTEGER NOT NULL CHECK (amount > 0),
                  account_id INTEGER NOT NULL REFERENCES $ACCOUNTS(id),
                  to_account_id INTEGER REFERENCES $ACCOUNTS(id),
                  category_id INTEGER REFERENCES $CATEGORIES(id),
                  payee TEXT,
                  note TEXT,
                  frequency TEXT NOT NULL
                    CHECK (frequency IN ('daily', 'weekly', 'monthly', 'yearly')),
                  interval INTEGER NOT NULL DEFAULT 1 CHECK (interval >= 1),
                  start_date INTEGER NOT NULL,
                  end_date INTEGER,
                  next_date INTEGER NOT NULL,
                  active INTEGER NOT NULL DEFAULT 1,
                  created_at INTEGER NOT NULL,
                  updated_at INTEGER NOT NULL,
                  person_id INTEGER REFERENCES $PEOPLE(id) ON DELETE SET NULL,
                  CHECK (
                    (type = 'transfer' AND to_account_id IS NOT NULL
                       AND to_account_id != account_id AND category_id IS NULL)
                    OR (type != 'transfer' AND to_account_id IS NULL
                       AND category_id IS NOT NULL)
                  )
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TABLE $TRANSACTIONS (
                  id INTEGER PRIMARY KEY AUTOINCREMENT,
                  type TEXT NOT NULL CHECK (type IN ('expense', 'income', 'transfer')),
                  amount INTEGER NOT NULL CHECK (amount > 0),
                  account_id INTEGER NOT NULL REFERENCES $ACCOUNTS(id),
                  to_account_id INTEGER REFERENCES $ACCOUNTS(id),
                  category_id INTEGER REFERENCES $CATEGORIES(id),
                  occurred_at INTEGER NOT NULL,
                  payee TEXT,
                  note TEXT,
                  recurring_id INTEGER REFERENCES $RECURRING_RULES(id) ON DELETE SET NULL,
                  created_at INTEGER NOT NULL,
                  updated_at INTEGER NOT NULL,
                  person_id INTEGER REFERENCES $PEOPLE(id) ON DELETE SET NULL,
                  picture TEXT,
                  split_group TEXT,
                  financed_by_account_id INTEGER REFERENCES $ACCOUNTS(id) ON DELETE SET NULL,
                  CHECK (
                    (type = 'transfer' AND to_account_id IS NOT NULL
                       AND to_account_id != account_id AND category_id IS NULL)
                    OR (type != 'transfer' AND to_account_id IS NULL
                       AND category_id IS NOT NULL)
                  )
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX idx_tx_occurred ON $TRANSACTIONS(occurred_at DESC, id DESC)")
            db.execSQL("CREATE INDEX idx_tx_account ON $TRANSACTIONS(account_id, type)")
            db.execSQL("CREATE INDEX idx_tx_to_account ON $TRANSACTIONS(to_account_id)")
            db.execSQL("CREATE INDEX idx_tx_category ON $TRANSACTIONS(category_id, occurred_at)")
            db.execSQL("CREATE INDEX idx_tx_type_occurred ON $TRANSACTIONS(type, occurred_at)")
            db.execSQL("CREATE INDEX idx_tx_recurring ON $TRANSACTIONS(recurring_id)")
            db.execSQL("CREATE INDEX idx_tx_person ON $TRANSACTIONS(person_id, occurred_at)")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_tx_split ON $TRANSACTIONS(split_group)")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_tx_financed ON $TRANSACTIONS(financed_by_account_id)")
            createPersonGuards(db)
            createPersonGuards(db, RECURRING_RULES, "rule")
            db.execSQL(
                """
                CREATE TABLE $BUDGETS (
                  id INTEGER PRIMARY KEY AUTOINCREMENT,
                  category_id INTEGER REFERENCES $CATEGORIES(id) ON DELETE CASCADE,
                  amount INTEGER CHECK (amount IS NULL OR amount > 0),
                  effective_month INTEGER NOT NULL,
                  created_at INTEGER NOT NULL,
                  updated_at INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            db.execSQL(
                "CREATE UNIQUE INDEX idx_budget_target_month " +
                    "ON $BUDGETS(COALESCE(category_id, -1), effective_month)",
            )
            db.execSQL("CREATE TABLE $META (key TEXT PRIMARY KEY, value TEXT NOT NULL)")
            addTags(db)
            addGoals(db)
            addDebts(db)
        }

        /**
         * Version 19: bulk-purchase and credit-card EMIs modelled as hidden child sub-loans (`finance/domain/Loans.kt`).
         * Adds three nullable columns on `accounts` (`loan_parent_account_id`, `loan_tax_bp`, `loan_category_id` via
         * [ensureAccountColumns]) and one nullable column + index on `transactions` (`financed_by_account_id`).
         * Strictly additive and idempotent: never modifies existing rows and safe to re-run from `onOpen`.
         */
        fun addBulkEmis(db: SupportSQLiteDatabase) {
            if (db.isReadOnly) return
            ensureAccountColumns(db)
            val have = db.rawQuery("PRAGMA table_info($TRANSACTIONS)", null).use { cursor ->
                buildSet { while (cursor.moveToNext()) add(cursor.getString(cursor.getColumnIndexOrThrow("name"))) }
            }
            if (have.isEmpty()) return
            if ("financed_by_account_id" !in have) {
                db.execSQL("ALTER TABLE $TRANSACTIONS ADD COLUMN financed_by_account_id INTEGER REFERENCES $ACCOUNTS(id) ON DELETE SET NULL")
            }
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_tx_financed ON $TRANSACTIONS(financed_by_account_id)")
        }

        /**
         * Version 18: money lent and borrowed between the user and the people (`finance/domain/Debts.kt`). Adds one new, empty table and
         * its indexes - nothing that was there is touched: no row, column or table - and is safe to run again (`IF NOT EXISTS`), so a
         * retried migration, or the safety net in `onOpen`, can never fail on "already exists" and leave the database refusing to open.
         *
         * - `kind` is one of `lent`, `borrowed`, `repaid_to_me`, `repaid_by_me` ([com.example.normpix.finance.domain.DebtKind]); `amount`
         *   is above zero (the kind says which way it counts); `occurred_at` is kept as every moment here is (INTEGER milliseconds of the
         *   wall clock, see `toStorage`).
         * - `person_id` is who it is with; deleting the person takes their records with them (`ON DELETE CASCADE` - the person's delete
         *   says so first, and Undo puts both back): a record about nobody means nothing.
         * - `transaction_id` is the transaction that moved the money through one of the user's accounts, or null. Deleting that
         *   transaction leaves the record, without it (`ON DELETE SET NULL`): what is owed is not undone by a mistyped entry going.
         */
        fun addDebts(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS $DEBTS (
                  id INTEGER PRIMARY KEY AUTOINCREMENT,
                  person_id INTEGER NOT NULL REFERENCES $PEOPLE(id) ON DELETE CASCADE,
                  kind TEXT NOT NULL CHECK (kind IN ('lent', 'borrowed', 'repaid_to_me', 'repaid_by_me')),
                  amount INTEGER NOT NULL CHECK (amount > 0),
                  occurred_at INTEGER NOT NULL,
                  note TEXT,
                  transaction_id INTEGER REFERENCES $TRANSACTIONS(id) ON DELETE SET NULL,
                  created_at INTEGER NOT NULL,
                  updated_at INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_debts_person ON $DEBTS(person_id)")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_debts_transaction ON $DEBTS(transaction_id)")
        }

        /**
         * Version 17: a payment can be split into categories (`finance/domain/Splits.kt`). Adds one (empty) column to transactions,
         * `split_group` - the random id the parts of one split payment share, null for every row that is not one - and an index to find a
         * group's rows by. Every existing transaction stays exactly as it was, with none: nothing is worked out for a row that was never
         * split, and no row, value, table or other column is touched. The column is added only where it is missing, and the index only
         * where it is, so a retried migration, or the safety net in `onOpen`, can never fail on "duplicate column name" or "already
         * exists" and leave the database refusing to open.
         */
        fun addSplitGroup(db: SupportSQLiteDatabase) {
            val have = db.rawQuery("PRAGMA table_info($TRANSACTIONS)", null).use { cursor ->
                buildSet { while (cursor.moveToNext()) add(cursor.getString(cursor.getColumnIndexOrThrow("name"))) }
            }
            // No transactions table at all (a hand-built database in a test): nothing to add the column to, and no reason to refuse to open.
            if (have.isEmpty()) return
            if ("split_group" !in have) db.execSQL("ALTER TABLE $TRANSACTIONS ADD COLUMN split_group TEXT")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_tx_split ON $TRANSACTIONS(split_group)")
        }

        /**
         * Version 16: savings goals (`finance/domain/Goals.kt`). Adds one new, empty table - nothing that was there is touched: no row,
         * column or table - and is safe to run again (`IF NOT EXISTS`), so a retried migration, or the safety net in `onOpen`, can never
         * fail on "already exists" and leave the database refusing to open.
         *
         * - `target` is what the user wants saved, above zero; `target_date` is the day by which, kept as every date here is (INTEGER
         *   milliseconds of the wall-clock day, see `toStorage`), or null for none.
         * - `account_id` is the account whose balance counts as saved, or null for a goal that keeps its own amount in `saved` (never
         *   below zero). The account row going away sets it to null (`ON DELETE SET NULL`): the goal is then on its own, and a linked
         *   goal keeps no amount of its own (the repository stores it as zero), so it has nothing saved.
         */
        fun addGoals(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS $GOALS (
                  id INTEGER PRIMARY KEY AUTOINCREMENT,
                  name TEXT NOT NULL,
                  target INTEGER NOT NULL CHECK (target > 0),
                  target_date INTEGER,
                  emoji TEXT,
                  account_id INTEGER REFERENCES $ACCOUNTS(id) ON DELETE SET NULL,
                  saved INTEGER NOT NULL DEFAULT 0 CHECK (saved >= 0),
                  sort_order INTEGER NOT NULL DEFAULT 0,
                  created_at INTEGER NOT NULL,
                  updated_at INTEGER NOT NULL
                )
                """.trimIndent(),
            )
        }

        /**
         * Version 15: transactions can carry tags (`finance/domain/Tags.kt`). Adds two new, empty tables and their indexes - nothing that
         * was there is touched: no row, column or table - and is safe to run again (every statement is `IF NOT EXISTS`), so a retried
         * migration, or the safety net in `onOpen`, can never fail on "already exists" and leave the database refusing to open.
         *
         * - [TAGS]: a name (unique whatever its case, as people's are) and when it was made, as every moment here is kept (INTEGER
         *   milliseconds of the wall clock, see `toStorage`).
         * - [TRANSACTION_TAGS]: one row a link, its key the pair, so a tag is on a transaction once at most. Both sides are foreign keys
         *   that cascade: deleting a transaction or a tag takes its links with it, and a link can never point at nothing (foreign keys
         *   are on, `onConfigure`). The index on `tag_id` finds a tag's transactions; the key finds a transaction's tags.
         */
        fun addTags(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS $TAGS (
                  id INTEGER PRIMARY KEY AUTOINCREMENT,
                  name TEXT NOT NULL,
                  created_at INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_tags_name ON $TAGS(name COLLATE NOCASE)")
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS $TRANSACTION_TAGS (
                  transaction_id INTEGER NOT NULL REFERENCES $TRANSACTIONS(id) ON DELETE CASCADE,
                  tag_id INTEGER NOT NULL REFERENCES $TAGS(id) ON DELETE CASCADE,
                  PRIMARY KEY (transaction_id, tag_id)
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_transaction_tags_tag ON $TRANSACTION_TAGS(tag_id)")
        }

        /** The banks the user added (built-in banks are not stored; accounts refer to them by directory id). */
        private fun createBanksTable(db: SupportSQLiteDatabase) {
            db.execSQL("CREATE TABLE $BANKS (key TEXT PRIMARY KEY, name TEXT NOT NULL, created_at INTEGER NOT NULL)")
        }

        /**
         * Version 2: accounts can belong to a bank. Adds the column and the table for the user's own banks, then links the
         * accounts whose name *starts with* a known bank's ("HDFC Savings", "ICICI Credit Card", "Paytm Wallet") - the only
         * evidence there is. Everything else stays unlinked for the user to set when editing; nothing is removed or renamed.
         */
        fun addBanks(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE $ACCOUNTS ADD COLUMN bank_key TEXT")
            createBanksTable(db)
            val catalog = BankCatalog.BuiltIn
            db.rawQuery("SELECT id, name, kind FROM $ACCOUNTS", null).use { cursor ->
                while (cursor.moveToNext()) {
                    if (cursor.getString(2) == AccountKind.Cash.key) continue
                    val bank = catalog.leading(cursor.getString(1)) ?: continue
                    db.execSQL("UPDATE $ACCOUNTS SET bank_key = ? WHERE id = ?", arrayOf<Any>(bank.key, cursor.getLong(0)))
                }
            }
        }

        /** The people expenses can be spent on. Names are unique whatever their case, so one person is never two. */
        private fun createPeopleTable(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE $PEOPLE (
                  id INTEGER PRIMARY KEY AUTOINCREMENT,
                  name TEXT NOT NULL,
                  emoji TEXT,
                  color INTEGER NOT NULL DEFAULT 0,
                  archived INTEGER NOT NULL DEFAULT 0,
                  created_at INTEGER NOT NULL,
                  updated_at INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE UNIQUE INDEX idx_people_name ON $PEOPLE(name COLLATE NOCASE)")
        }

        /**
         * Only an expense can name a person (spending is what is tracked per person; income and transfers are not). The
         * repository checks this first and says so kindly; the triggers keep a bug upstream from writing it anyway, and they
         * hold for a database that was migrated just as for a new one.
         */
        private fun createPersonGuards(db: SupportSQLiteDatabase, table: String = TRANSACTIONS, prefix: String = "tx") {
            for ((name, event) in listOf("insert" to "INSERT", "update" to "UPDATE OF type, person_id")) {
                db.execSQL(
                    """
                    CREATE TRIGGER trg_${prefix}_person_$name BEFORE $event ON $table
                    WHEN NEW.person_id IS NOT NULL AND NEW.type != 'expense'
                    BEGIN SELECT RAISE(ABORT, 'Only an expense can be linked to a person'); END
                    """.trimIndent(),
                )
            }
        }

        /**
         * Version 5: expenses can be spent on a person. Adds the people table and the (empty) link on transactions - every
         * existing transaction stays exactly as it was, with no one on it - and an index to find a person's expenses by.
         */
        fun addPeople(db: SupportSQLiteDatabase) {
            createPeopleTable(db)
            db.execSQL("ALTER TABLE $TRANSACTIONS ADD COLUMN person_id INTEGER REFERENCES $PEOPLE(id) ON DELETE SET NULL")
            db.execSQL("CREATE INDEX idx_tx_person ON $TRANSACTIONS(person_id, occurred_at)")
            createPersonGuards(db)
        }

        /**
         * Version 6: a recurring payment can be for a person, so what it records is too. Adds the (empty) link - every existing
         * rule stays as it was, for no one - and the same only-an-expense guard the transactions have.
         */
        fun addRulePeople(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE $RECURRING_RULES ADD COLUMN person_id INTEGER REFERENCES $PEOPLE(id) ON DELETE SET NULL")
            createPersonGuards(db, RECURRING_RULES, "rule")
        }

        private fun runBrandCategoryIconUpdates(db: SupportSQLiteDatabase) {
            for ((name, brandKey) in brandNamesToKey) {
                db.execSQL(
                    "UPDATE $CATEGORIES SET icon = ? WHERE LOWER(TRIM(name)) = ? AND icon != ?",
                    arrayOf<Any>(brandKey, name, brandKey),
                )
            }
        }

        /**
         * Version 7: updates categories whose names match known services/brands to use their authentic brand icon key.
         */
        fun migrateBrandCategoryIcons(db: SupportSQLiteDatabase) {
            db.transaction { runBrandCategoryIconUpdates(this) }
        }

        /**
         * Runs [migrateBrandCategoryIcons] at most once per database, recording [META_BRAND_ICONS_MIGRATED] in [META]
         * inside the same transaction so subsequent opens execute zero category `UPDATE`s.
         */
        private fun migrateBrandCategoryIconsIfNeeded(db: SupportSQLiteDatabase) {
            if (db.isReadOnly) return
            val alreadyMigrated = runCatching {
                db.rawQuery(
                    "SELECT value FROM $META WHERE key = ?",
                    arrayOf(META_BRAND_ICONS_MIGRATED),
                ).use { cursor -> cursor.moveToFirst() && cursor.getString(0) == "1" }
            }.getOrNull()
            if (alreadyMigrated == true) return
            if (alreadyMigrated == null) {
                runCatching { migrateBrandCategoryIcons(db) }
                return
            }
            db.transaction {
                runBrandCategoryIconUpdates(this)
                execSQL(
                    "INSERT OR REPLACE INTO $META (key, value) VALUES (?, ?)",
                    arrayOf<Any>(META_BRAND_ICONS_MIGRATED, "1"),
                )
            }
        }

        /**
         * Version 11: the categories a later release added to the ready-made set ([CategorySuggestions.addedLater], with their
         * sub-categories) reach a database that was filled before them. Seeding only ever runs on the first launch, so an
         * update never brought them: a phone that had NormPix kept the older, shorter list.
         *
         * Nothing is doubled or moved: a family is added only where no category of its kind already goes by its name (one
         * the user made, renamed to it, or archived, or an older sub-category of that name, which stays where it is), and each
         * of its sub-categories likewise. A database first filled with them already is left alone, so one the user deleted
         * since doesn't come back.
         */
        fun addNewDefaultCategories(db: SupportSQLiteDatabase, now: LocalDateTime) {
            if (seededWithLaterDefaults(db)) return
            addDefaultFamilies(db, now, CategorySuggestions.addedLater)
        }

        /**
         * Gives a database the default families named in [names], each with its sub-categories, after everything it has - the
         * rule of [addNewDefaultCategories], for whichever families a version brings (version 13: `CategorySuggestions.addedIn13`).
         * Nothing is doubled or moved: a family, and each of its sub-categories, is added only where no category of its kind
         * already goes by its name.
         */
        fun addDefaultFamilies(db: SupportSQLiteDatabase, now: LocalDateTime, names: Set<String>) {
            val stamp = now.toStorage()
            val taken = mutableSetOf<Pair<String, String>>()
            db.rawQuery("SELECT type, name FROM $CATEGORIES", null).use { cursor ->
                while (cursor.moveToNext()) taken += cursor.getString(0) to cursor.getString(1).trim().lowercase()
            }
            var order = db.rawQuery("SELECT MAX(sort_order) FROM $CATEGORIES", null).use { if (it.moveToFirst()) it.getInt(0) else 0 }
            for (family in defaultCategories.filter { it.name in names }) {
                if (!taken.add(family.type to family.name.lowercase())) continue
                val parentId = db.insertOrThrow(
                    CATEGORIES,
                    null,
                    ContentValues().apply {
                        put("name", family.name)
                        put("type", family.type)
                        put("icon", family.icon)
                        put("color", family.color)
                        put("archived", 0)
                        put("sort_order", ++order)
                        put("created_at", stamp)
                        put("updated_at", stamp)
                    },
                )
                for (sub in CategorySuggestions.byParent[family.name].orEmpty()) {
                    if (!taken.add(family.type to sub.name.trim().lowercase())) continue
                    db.insertOrThrow(
                        CATEGORIES,
                        null,
                        ContentValues().apply {
                            put("name", sub.name)
                            put("type", family.type)
                            put("icon", sub.icon)
                            put("color", family.color)
                            put("archived", 0)
                            put("sort_order", ++order)
                            put("created_at", stamp)
                            put("updated_at", stamp)
                            put("parent_id", parentId)
                        },
                    )
                }
            }
        }

        /**
         * Whether the database was first filled with the later families already: one of them is a top-level category seeded
         * together with the first category of all (seeding stamps every row it writes alike). Only names no older release
         * seeded count - an older sub-category of the same name, moved to the top, would say so wrongly.
         */
        private fun seededWithLaterDefaults(db: SupportSQLiteDatabase): Boolean {
            val seeded = db.rawQuery("SELECT created_at FROM $CATEGORIES ORDER BY id LIMIT 1", null)
                .use { if (it.moveToFirst()) it.getLong(0) else null } ?: return false
            val markers = (CategorySuggestions.addedLater - CategorySuggestions.formerSubCategories).map { it.lowercase() }.toSet()
            db.rawQuery(
                "SELECT name FROM $CATEGORIES WHERE parent_id IS NULL AND created_at = ?",
                arrayOf(seeded.toString()),
            ).use { cursor ->
                while (cursor.moveToNext()) if (cursor.getString(0).trim().lowercase() in markers) return true
            }
            return false
        }

        /**
         * Version 14: an account can be a loan (`finance/domain/Loans.kt`). Adds the five (empty) columns of [LOAN_COLUMNS]: every
         * account stays exactly as it was, with no loan - nothing is worked out for an account that was never told it is one - and no
         * row, value or table is touched. A column that is there already (a retried migration) is left alone, so this can never fail on
         * "duplicate column name" and leave the database refusing to open.
         */
        fun addLoanColumns(db: SupportSQLiteDatabase) {
            val have = db.rawQuery("PRAGMA table_info($ACCOUNTS)", null).use { cursor ->
                buildSet { while (cursor.moveToNext()) add(cursor.getString(cursor.getColumnIndexOrThrow("name"))) }
            }
            for ((column, type) in LOAN_COLUMNS) {
                if (column !in have) db.execSQL("ALTER TABLE $ACCOUNTS ADD COLUMN $column $type")
            }
        }

        /**
         * Version 12: a card account can keep the first six digits of its number beside the last four, so a receipt that shows
         * both ends of the number is told from another card's. Adds the (empty) column: every account stays as it was, with
         * none - nothing is worked out for an account that was never told.
         */
        fun addAccountNumberStarts(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE $ACCOUNTS ADD COLUMN number_start TEXT")
        }

        /**
         * Version 10: an account can say what its number ends with and which Wallet card is its card, so a shared receipt that
         * shows those digits is put on the right account. Adds the two (empty) columns: every account stays as it was, with
         * neither - nothing is worked out for an account that was never told.
         */
        fun addAccountNumbers(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE $ACCOUNTS ADD COLUMN number_ending TEXT")
            db.execSQL("ALTER TABLE $ACCOUNTS ADD COLUMN card_id TEXT")
        }

        /**
         * Version 9: a credit card can have a statement day and a payment-due day. Adds the two (empty) columns: every account
         * stays as it was, with neither - no date is made up for a card that was never given one.
         */
        fun addBillingDays(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE $ACCOUNTS ADD COLUMN statement_day INTEGER")
            db.execSQL("ALTER TABLE $ACCOUNTS ADD COLUMN due_day INTEGER")
        }

        /**
         * Version 8: a transaction can have a picture attached (a bill, a receipt, a payment screenshot). Adds the (empty)
         * column for its file name: every transaction stays as it was, with none.
         */
        fun addTransactionPictures(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE $TRANSACTIONS ADD COLUMN picture TEXT")
        }

        /** Version 4: a credit card can have a limit. Adds the (empty) column: every account stays as it was. */
        fun addCreditLimits(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE $ACCOUNTS ADD COLUMN credit_limit INTEGER")
        }

        /**
         * Version 3: a category can sit under another. Adds the (empty) parent column - every existing category stays
         * top-level, exactly as it was - and an index to find a category's sub-categories by.
         */
        fun addSubCategories(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE $CATEGORIES ADD COLUMN parent_id INTEGER REFERENCES $CATEGORIES(id)")
            db.execSQL("CREATE INDEX idx_category_parent ON $CATEGORIES(parent_id)")
        }

        /**
         * First-run defaults: one Cash account and a small, editable set of
         * categories. These are starting points, not user data.
         */
        fun seedDefaults(db: SupportSQLiteDatabase, now: LocalDateTime) {
            val stamp = now.toStorage()
            db.insertOrThrow(
                ACCOUNTS,
                null,
                ContentValues().apply {
                    put("name", "Cash")
                    put("kind", "cash")
                    put("opening_balance", 0)
                    put("archived", 0)
                    put("sort_order", 0)
                    put("created_at", stamp)
                    put("updated_at", stamp)
                },
            )
            val parents = mutableMapOf<String, DefaultCategory>()
            val parentIds = mutableMapOf<String, Long>()
            var order = 0
            for (category in defaultCategories) {
                parentIds[category.name] = db.insertOrThrow(
                    CATEGORIES,
                    null,
                    ContentValues().apply {
                        put("name", category.name)
                        put("type", category.type)
                        put("icon", category.icon)
                        put("color", category.color)
                        put("archived", 0)
                        put("sort_order", order++)
                        put("created_at", stamp)
                        put("updated_at", stamp)
                    },
                )
                parents[category.name] = category
            }
            // The ready-made sub-categories under them: a new user starts with a full tree to rename, archive or
            // extend (and the Categories page folds each family away), instead of an empty one to build.
            for ((parentName, subs) in CategorySuggestions.byParent) {
                val parent = parents[parentName] ?: continue
                val parentId = parentIds.getValue(parentName)
                for (sub in subs) {
                    db.insertOrThrow(
                        CATEGORIES,
                        null,
                        ContentValues().apply {
                            put("name", sub.name)
                            put("type", parent.type)
                            put("icon", sub.icon)
                            // A sub-category takes its parent's colour, so a family reads as one.
                            put("color", parent.color)
                            put("archived", 0)
                            put("sort_order", order++)
                            put("created_at", stamp)
                            put("updated_at", stamp)
                            put("parent_id", parentId)
                        },
                    )
                }
            }
            db.insertOrThrow(
                META,
                null,
                ContentValues().apply {
                    put("key", "currency")
                    put("value", "INR")
                },
            )
        }

        data class DefaultCategory(val name: String, val type: String, val icon: String, val color: Int)

        /**
         * One default category as [seedDefaults] writes it: a family ([parent] null) or a sub-category of the family named
         * [parent], with the place ([order]) it has among them all.
         */
        data class DefaultSeed(val type: String, val name: String, val parent: String?, val icon: String, val color: Int, val order: Int)

        /**
         * Every default category, in the order and with the values [seedDefaults] gives them: the families first, then each
         * family's sub-categories in its colour. It is what a backup compares a category with to tell the app's own from the
         * user's (`trimmedForBackup`), and what [addMissingDefaults] makes again.
         */
        val defaultSeedPlan: List<DefaultSeed> by lazy {
            buildList {
                var order = 0
                for (family in defaultCategories) add(DefaultSeed(family.type, family.name, null, family.icon, family.color, order++))
                val families = defaultCategories.associateBy { it.name }
                for ((parentName, subs) in CategorySuggestions.byParent) {
                    val family = families[parentName] ?: continue
                    for (sub in subs) add(DefaultSeed(family.type, sub.name, parentName, sub.icon, family.color, order++))
                }
            }
        }

        /**
         * After a backup that left the unused default categories out has been put back (`FinanceRepository.restore`): gives the
         * database every default it does not have, except those in [removed] - the ones the user had removed, which stay
         * removed. As everywhere, nothing is doubled: a default is added only where no category of its kind goes by its name,
         * and a sub-category only under a family that is there at the top level by its own name. Each takes the place it has in
         * a new ledger ([DefaultSeed.order]), so in a ledger that began with these defaults the list reads as it did.
         */
        fun addMissingDefaults(db: SupportSQLiteDatabase, now: LocalDateTime, removed: Set<DefaultCategoryRef>) {
            val stamp = now.toStorage()
            val taken = mutableSetOf<Pair<String, String>>()
            val families = mutableMapOf<Pair<String, String>, Long>()
            db.rawQuery("SELECT id, type, name, parent_id FROM $CATEGORIES", null).use { cursor ->
                while (cursor.moveToNext()) {
                    val key = cursor.getString(1) to cursor.getString(2).trim().lowercase()
                    taken += key
                    if (cursor.isNull(3)) families[key] = cursor.getLong(0)
                }
            }
            for (seed in defaultSeedPlan) {
                val key = seed.type to seed.name.lowercase()
                if (key in taken || DefaultCategoryRef(seed.type, seed.name, seed.parent) in removed) continue
                val parentId = if (seed.parent == null) null else families[seed.type to seed.parent.lowercase()] ?: continue
                val id = db.insertOrThrow(
                    CATEGORIES,
                    null,
                    ContentValues().apply {
                        put("name", seed.name)
                        put("type", seed.type)
                        put("icon", seed.icon)
                        put("color", seed.color)
                        put("archived", 0)
                        put("sort_order", seed.order)
                        put("created_at", stamp)
                        put("updated_at", stamp)
                        if (parentId != null) put("parent_id", parentId)
                    },
                )
                taken += key
                if (seed.parent == null) families[key] = id
            }
        }

        /** name, type, icon key, palette index */
        val defaultCategories = listOf(
            DefaultCategory("Food & dining", "expense", "restaurant", 0),
            DefaultCategory("Groceries", "expense", "grocery", 1),
            DefaultCategory("Transport", "expense", "transport", 2),
            DefaultCategory("Shopping", "expense", "shopping", 3),
            DefaultCategory("Bills & utilities", "expense", "bills", 4),
            DefaultCategory("Rent & housing", "expense", "home", 5),
            DefaultCategory("Health", "expense", "health", 6),
            DefaultCategory("Personal care", "expense", "personal", 3),
            DefaultCategory("Fitness", "expense", "fitness", 1),
            DefaultCategory("Entertainment", "expense", "entertainment", 7),
            DefaultCategory("Events", "expense", "party", 0),
            DefaultCategory("Education", "expense", "education", 2),
            DefaultCategory("Kids", "expense", "kids", 4),
            DefaultCategory("Pets", "expense", "pets", 1),
            DefaultCategory("Travel", "expense", "travel", 5),
            DefaultCategory("Subscriptions", "expense", "subscriptions", 3),
            DefaultCategory("Insurance", "expense", "insurance", 7),
            DefaultCategory("Loans & EMI", "expense", "loan", 4),
            DefaultCategory("Taxes", "expense", "tax", 2),
            DefaultCategory("Investments", "expense", "investment", 1),
            DefaultCategory("Family support", "expense", "family", 6),
            DefaultCategory("Donations", "expense", "charity", 0),
            // Version 13 (see CategorySuggestions.addedIn13): money between people, presents, charges, and what work costs.
            DefaultCategory("Money sent", "expense", "money_sent", 2),
            DefaultCategory("Gifts given", "expense", "gift", 7),
            DefaultCategory("Fees & charges", "expense", "bank_fees", 6),
            DefaultCategory("Work expenses", "expense", "work", 5),
            DefaultCategory("Other", "expense", "other", 4),
            DefaultCategory("Salary", "income", "salary", 1),
            DefaultCategory("Freelance", "income", "work", 0),
            DefaultCategory("Business", "income", "business", 5),
            DefaultCategory("Interest", "income", "interest", 6),
            DefaultCategory("Gifts", "income", "gift", 7),
            // Version 13: money from people, what investments pay back, and what is sold.
            DefaultCategory("Money received", "income", "money_received", 3),
            DefaultCategory("Investment returns", "income", "dividend", 4),
            DefaultCategory("Sold items", "income", "sold_items", 0),
            DefaultCategory("Other income", "income", "refund", 2),
        )
    }
}
