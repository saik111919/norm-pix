package com.example.normpix.finance.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.example.normpix.finance.domain.Account
import com.example.normpix.finance.domain.AccountKind
import com.example.normpix.finance.domain.CalendarFacts
import com.example.normpix.finance.domain.CardFacts
import com.example.normpix.finance.domain.CategoryType
import com.example.normpix.finance.domain.FinanceTransaction
import com.example.normpix.finance.domain.ForecastFacts
import com.example.normpix.finance.domain.INDIAN_CC_EMI_GST_BP
import com.example.normpix.finance.domain.MonthKey
import com.example.normpix.finance.domain.Person
import com.example.normpix.finance.domain.SpendingMode
import com.example.normpix.finance.domain.Tag
import com.example.normpix.finance.domain.TransactionType
import com.example.normpix.finance.domain.billsMonth
import com.example.normpix.finance.domain.buildForecast
import com.example.normpix.finance.domain.cardBill
import com.example.normpix.finance.domain.cardLimitAlerts
import com.example.normpix.finance.domain.checkLedger
import com.example.normpix.finance.domain.creditRoom
import com.example.normpix.finance.domain.effectiveCardBalance
import com.example.normpix.finance.domain.emiCommitments
import com.example.normpix.finance.domain.emiFor
import com.example.normpix.finance.domain.emiSplit
import com.example.normpix.finance.domain.noCostInstantDiscount
import com.example.normpix.finance.domain.quotePurchaseEmi
import com.example.normpix.finance.domain.taxOnAmount
import com.example.normpix.finance.statement.StatementImport
import com.example.normpix.finance.statement.StatementRow
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * End-to-end verification of Milestone M2 (Unified Child Sub-Loan Bulk-Purchase EMIs):
 * - Credit card limit-hold vs statement-bill separation + 18% GST + zero double-counting
 * - No-Cost EMI instant discount & Bank-funded merchant EMI (no Day-0 bank debit)
 * - Cash-Basis vs Accrual spending parity across Home/Budgets/Insights/People
 * - Convert-to-EMI (single & split), Early Foreclosure, and Backup v9 round-trip + v18->v19 migration
 * - Forecast, BillsCalendar, RepeatingCosts, CardLimit, LedgerCheck, and StatementImport guardrails
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PurchaseEmiTest {
    private lateinit var context: Context
    private var now = LocalDateTime.of(2026, 11, 10, 10, 0)
    private lateinit var db: FinanceDatabase
    private lateinit var repo: FinanceRepository

    @BeforeTest
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = FinanceDatabase(context, name = null, clock = { now })
        repo = FinanceRepository(db, clock = { now }, dispatcher = Dispatchers.Unconfined)
    }

    @AfterTest
    fun tearDown() = repo.close()

    private suspend fun setupCardAndCategory(): Triple<Account, Account, Long> {
        val bank = repo.saveAccount(
            Account(
                name = "HDFC Savings",
                kind = AccountKind.Bank,
                openingBalance = 2_00_000_00L,
                createdAt = now,
                updatedAt = now,
            ),
        )
        val card = repo.saveAccount(
            Account(
                name = "HDFC Millennia",
                kind = AccountKind.Card,
                openingBalance = 0L,
                creditLimit = 1_00_000_00L,
                statementDay = 15,
                dueDay = 5,
                createdAt = now,
                updatedAt = now,
            ),
        )
        val electronics = repo.categories().first { it.type == CategoryType.Expense && !it.archived }.id!!
        return Triple(bank, card, electronics)
    }

    @Test
    fun creditCardEmiHoldsLimitSeparatelyFromStatementBillAndPostsGst() = runBlocking {
        val (bank, card, electronics) = setupCardAndCategory()
        val cardId = card.id!!
        val principal = 60_000_00L
        val rateBp = 1_500 // 15% p.a.
        val emi = emiFor(principal, rateBp, 6)
        val firstEmi = LocalDate.of(2026, 12, 10)

        val result = repo.createPurchaseEmi(
            PurchaseEmiRequest(
                title = "Laptop",
                fundingAccountId = cardId,
                categoryId = electronics,
                purchaseAmount = principal,
                rateBp = rateBp,
                tenureMonths = 6,
                emi = emi,
                taxBp = INDIAN_CC_EMI_GST_BP,
                occurredAt = now,
                firstEmiDate = firstEmi,
                recordInitialDebitOnParent = true,
            ),
        )
        val subId = result.subLoan.id!!
        assertTrue(result.subLoan.isSubLoan)
        assertNotNull(result.emiRule)

        // Day 0: direct card balance is 0 (statement bill = 0), sub-loan holds -60,000, effective card used = 60,000!
        val day0Balances = repo.accountBalances(asOf = repo.settledCutoff())
        val accounts = repo.accounts()
        assertEquals(0L, day0Balances[cardId])
        assertEquals(-principal, day0Balances[subId])
        assertEquals(-principal, effectiveCardBalance(cardId, day0Balances, accounts))
        val day0Room = creditRoom(card.creditLimit, effectiveCardBalance(cardId, day0Balances, accounts))!!
        assertEquals(60_000_00L, day0Room.owed)
        assertEquals(40_000_00L, day0Room.available)

        // Card limit alert at 30% threshold sees the 60% EMI hold!
        val alerts = cardLimitAlerts(accounts, day0Balances, warnAtPercent = 30)
        assertEquals(1, alerts.size)
        assertEquals(cardId, alerts.single().account.id)

        // Cash-Basis Nov summary = 0; Accrual Nov summary = 60,000!
        val novRange = MonthKey(2026, 11).range
        assertEquals(0L, repo.summary(novRange, SpendingMode.CashFlow).expense)
        assertEquals(principal, repo.summary(novRange, SpendingMode.Accrual).expense)

        // Advance to Month 1 EMI date (Dec 10) and run processRecurring
        now = LocalDateTime.of(2026, 12, 10, 12, 0)
        val created = repo.processRecurring()
        assertEquals(3, created, "principal transfer + interest expense + 18% GST expense")

        val split1 = emiSplit(principal, rateBp, emi, INDIAN_CC_EMI_GST_BP)!!
        assertTrue(split1.tax > 0L)
        assertEquals(taxOnAmount(split1.interest, INDIAN_CC_EMI_GST_BP), split1.tax)

        val month1Balances = repo.accountBalances(asOf = repo.settledCutoff())
        assertEquals(-(split1.principal + split1.interest + split1.tax), month1Balances[cardId])
        assertEquals(-(principal - split1.principal), month1Balances[subId])
        // Effective card balance = -(60,000 + interest + GST) — ZERO double-counting of billed principal!
        assertEquals(-(principal + split1.interest + split1.tax), effectiveCardBalance(cardId, month1Balances, accounts))

        // Cash-Basis Dec spending = principal (under Electronics) + interest + GST (under Loans & EMI)
        val decRange = MonthKey(2026, 12).range
        val decCash = repo.summary(decRange, SpendingMode.CashFlow)
        assertEquals(split1.principal + split1.interest + split1.tax, decCash.expense)
        val decCategories = repo.categoryTotals(decRange, TransactionType.Expense, SpendingMode.CashFlow)
        assertEquals(split1.principal, decCategories.first { it.categoryId == electronics }.amount)

        // Accrual Dec spending = interest + GST only (principal was counted in Nov)
        val decAccrual = repo.summary(decRange, SpendingMode.Accrual)
        assertEquals(split1.interest + split1.tax, decAccrual.expense)

        // Combined Nov + Dec lifetime spend is IDENTICAL between Cash-Basis and Accrual once paid off (check Nov+Dec delta = remaining principal)
        val paidToDateCash = repo.summary(novRange, SpendingMode.CashFlow).expense + decCash.expense
        val paidToDateAccrual = repo.summary(novRange, SpendingMode.Accrual).expense + decAccrual.expense
        assertEquals(paidToDateAccrual - (principal - split1.principal), paidToDateCash)

        // Pay the card bill from bank -> available credit rises by split1.principal!
        repo.saveTransaction(
            FinanceTransaction(
                type = TransactionType.Transfer,
                amount = split1.principal + split1.interest + split1.tax,
                accountId = bank.id!!,
                toAccountId = cardId,
                occurredAt = now.plusDays(1),
                createdAt = now,
                updatedAt = now,
            ),
        )
        now = now.plusDays(1)
        val afterBillPay = repo.accountBalances(asOf = repo.settledCutoff())
        assertEquals(0L, afterBillPay[cardId])
        val roomAfter = creditRoom(card.creditLimit, effectiveCardBalance(cardId, afterBillPay, accounts))!!
        assertEquals(40_000_00L + split1.principal, roomAfter.available)
    }

    @Test
    fun noCostEmiQuoteAndBankMerchantEmiWithoutDay0BankDebit() = runBlocking {
        val (bank, _, electronics) = setupCardAndCategory()
        val mrp = 30_000_00L
        val quote = assertNotNull(
            quotePurchaseEmi(
                purchaseAmount = mrp,
                downPayment = 0L,
                rateBp = 1_500,
                months = 6,
                noCost = true,
                taxBp = INDIAN_CC_EMI_GST_BP,
                processingFee = 199_00L,
            ),
        )
        assertEquals(noCostInstantDiscount(mrp, 1_500, 6), quote.upfrontDiscount)
        assertTrue(quote.upfrontDiscount > 0L)
        assertTrue(quote.totalTax > 0L)
        assertTrue(quote.extraCost >= quote.totalTax + quote.processingFeeTotal)

        // Bank-funded merchant EMI (recordInitialDebitOnParent = false): bank untouched on Day 0
        val created = repo.createPurchaseEmi(
            PurchaseEmiRequest(
                title = "Washing Machine",
                fundingAccountId = bank.id!!,
                categoryId = electronics,
                purchaseAmount = mrp,
                upfrontDiscount = quote.upfrontDiscount,
                rateBp = 1_500,
                tenureMonths = 6,
                emi = quote.baseEmi,
                taxBp = 0,
                occurredAt = now,
                firstEmiDate = LocalDate.of(2026, 12, 10),
                recordInitialDebitOnParent = false,
            ),
        )
        val balances = repo.accountBalances(asOf = repo.settledCutoff())
        assertEquals(2_00_000_00L, balances[bank.id!!], "bank balance untouched on Day 0")
        assertEquals(-quote.financedPrincipal, balances[created.subLoan.id!!])
    }

    @Test
    fun convertExistingExpensePreservesReceiptTagsPersonAndStatementBillingRules() = runBlocking<Unit> {
        val (_, card, electronics) = setupCardAndCategory()
        val cardId = card.id!!
        val person = repo.savePerson(Person(name = "Asha", createdAt = now, updatedAt = now))
        val tag = repo.saveTag(Tag(name = "Gadgets", createdAt = now))
        val picture = "pic-01234567-89ab-cdef-0123-456789abcdef.jpg"

        // Swipe on Nov 10 (before Nov 15 statement)
        val oldSwipe = repo.saveTransaction(
            FinanceTransaction(
                type = TransactionType.Expense,
                amount = 10_000_00L,
                accountId = cardId,
                categoryId = electronics,
                occurredAt = LocalDateTime.of(2026, 11, 10, 11, 0),
                payee = "Old Store",
                createdAt = now,
                updatedAt = now,
            ),
        )
        // New swipe on Nov 18 (AFTER Nov 15 statement) with picture, tag, person
        now = LocalDateTime.of(2026, 11, 18, 12, 0)
        val newSwipe = repo.saveTransaction(
            FinanceTransaction(
                type = TransactionType.Expense,
                amount = 24_000_00L,
                accountId = cardId,
                categoryId = electronics,
                occurredAt = now,
                payee = "Apple Store",
                personId = person.id,
                tagIds = setOf(tag.id!!),
                picture = picture,
                createdAt = now,
                updatedAt = now,
            ),
        )

        // Convert the Nov 18 unbilled swipe to 6m 0% EMI
        val emiResult = repo.createPurchaseEmi(
            PurchaseEmiRequest(
                title = "iPad",
                fundingAccountId = cardId,
                categoryId = electronics,
                purchaseAmount = 24_000_00L,
                rateBp = 0,
                tenureMonths = 6,
                emi = 4_000_00L,
                taxBp = 0,
                occurredAt = now,
                firstEmiDate = LocalDate.of(2026, 12, 18),
                convertTransactionId = newSwipe.id,
            ),
        )

        // Original swipe preserved with picture, tag, person, and linked to sub-loan!
        val updatedSwipe = assertNotNull(repo.transactionById(newSwipe.id!!))
        assertEquals(emiResult.subLoan.id, updatedSwipe.financedByAccountId)
        assertEquals(picture, updatedSwipe.picture)
        assertEquals(setOf(tag.id!!), updatedSwipe.tagIds)
        assertEquals(person.id, updatedSwipe.personId)
        assertTrue(picture in repo.pictureNames())

        // Statement figures after Nov 15: the ₹24k unbilled conversion credit must NOT wipe out the ₹10k closed statement bill!
        val figs = repo.cardStatementFigures(listOf(card), LocalDate.of(2026, 11, 20))
        val cardFig = assertNotNull(figs[cardId])
        assertEquals(10_000_00L, cardFig.owedAtStatement)
        assertEquals(0L, cardFig.paidSince, "unbilled EMI conversion credit must not reduce prior closed statement due")
        val bill = assertNotNull(cardBill(card.statementDay, card.dueDay, balance = -10_000_00L, figures = cardFig, today = LocalDate.of(2026, 11, 20)))
        assertEquals(10_000_00L, bill.amount)

        // Now convert the Nov 10 swipe (which WAS billed on Nov 15) after statement close: that conversion credit DOES offset the Nov 15 bill!
        repo.createPurchaseEmi(
            PurchaseEmiRequest(
                title = "Old Store EMI",
                fundingAccountId = cardId,
                categoryId = electronics,
                purchaseAmount = 10_000_00L,
                rateBp = 0,
                tenureMonths = 5,
                emi = 2_000_00L,
                taxBp = 0,
                occurredAt = LocalDateTime.of(2026, 11, 19, 10, 0),
                firstEmiDate = LocalDate.of(2026, 12, 19),
                convertTransactionId = oldSwipe.id,
            ),
        )
        val figsAfterOld = repo.cardStatementFigures(listOf(card), LocalDate.of(2026, 11, 20))
        assertEquals(10_000_00L, figsAfterOld[cardId]!!.paidSince)

        // LedgerCheck ignores financed rows & sub-loan conversion transfers
        val snap = repo.snapshot()
        val issues = checkLedger(
            accounts = snap.accounts,
            categories = snap.categories,
            transactions = snap.transactions,
            rules = snap.recurringRules,
            budgets = snap.budgets,
            balances = repo.accountBalances(asOf = repo.settledCutoff()),
            defaultAccountId = snap.defaultAccountId,
            now = now,
        )
        assertTrue(issues.cardBills.isEmpty())
        assertTrue(issues.selfTransfers.isEmpty())

        // StatementImport detects the ₹24k conversion credit as already recorded (duplicate)!
        val drafts = StatementImport.prepare(
            rows = listOf(
                StatementRow(
                    index = 0,
                    date = LocalDate.of(2026, 11, 18),
                    time = null,
                    type = TransactionType.Income,
                    amount = 24_000_00L,
                    description = "EMI CONVERSION CREDIT IPAD",
                    reference = null,
                ),
            ),
            categories = repo.categories(),
            repository = repo,
            accountId = cardId,
        )
        assertNotNull(drafts.single().duplicate, "conversion credit on statement must match existing subLoan->card transfer")
    }

    @Test
    fun forecloseLoanStopsAutoEmiAndReleasesCreditLimitImmediately() = runBlocking {
        val (_, card, electronics) = setupCardAndCategory()
        val cardId = card.id!!
        val res = repo.createPurchaseEmi(
            PurchaseEmiRequest(
                title = "Phone",
                fundingAccountId = cardId,
                categoryId = electronics,
                purchaseAmount = 36_000_00L,
                rateBp = 1_200,
                tenureMonths = 6,
                emi = emiFor(36_000_00L, 1_200, 6),
                taxBp = INDIAN_CC_EMI_GST_BP,
                occurredAt = now,
                firstEmiDate = LocalDate.of(2026, 12, 10),
            ),
        )
        val subId = res.subLoan.id!!
        assertNotNull(repo.emiRuleOf(subId))

        // Foreclose early with ₹36,000 principal + ₹200 accrued interest + ₹36 GST + ₹500 foreclosure fee
        val settled = repo.forecloseLoan(
            ForecloseLoanRequest(
                loanId = subId,
                fromAccountId = cardId,
                at = now.plusDays(5),
                principal = 36_000_00L,
                accruedInterest = 200_00L,
                tax = 36_00L,
                foreclosureFee = 500_00L,
            ),
        )
        assertEquals(4, settled.size)
        assertEquals(null, repo.emiRuleOf(subId), "foreclosure must stop the auto-EMI rule")

        now = now.plusDays(5)
        val balances = repo.accountBalances(asOf = repo.settledCutoff())
        assertEquals(0L, balances[subId], "sub-loan principal is fully cleared")
        assertEquals(-36_736_00L, balances[cardId], "card carries the closing settlement on its statement")
        assertEquals(-36_736_00L, effectiveCardBalance(cardId, balances, repo.accounts()))
    }

    @Test
    fun backupV9RoundTripAndV18ToV19MigrationPreserveAllEmiLinks() = runBlocking {
        val (_, card, electronics) = setupCardAndCategory()
        val res = repo.createPurchaseEmi(
            PurchaseEmiRequest(
                title = "Camera",
                fundingAccountId = card.id!!,
                categoryId = electronics,
                purchaseAmount = 48_000_00L,
                rateBp = 1_400,
                tenureMonths = 12,
                emi = emiFor(48_000_00L, 1_400, 12),
                taxBp = INDIAN_CC_EMI_GST_BP,
                occurredAt = now,
                firstEmiDate = LocalDate.of(2026, 12, 10),
            ),
        )

        // Backup v9 encode/decode + trimmedForBackup + full restore round-trip
        val original = repo.snapshot()
        val trimmed = original.trimmedForBackup()
        assertTrue(trimmed.categories.any { it.id == electronics }, "trimmedForBackup must keep loan.categoryId")
        val json = FinanceBackupCodec.encode(trimmed, now)
        assertTrue("\"version\": 9" in json || "\"version\":9" in json)
        val decoded = FinanceBackupCodec.decode(json)
        assertTrue(decoded.isValid, "v9 backup must validate cleanly: ${decoded.errors}")
        repo.restore(decoded.snapshot!!)
        val restoredSub = repo.accounts().first { it.id == res.subLoan.id }
        assertEquals(card.id, restoredSub.loan?.parentAccountId)
        assertEquals(INDIAN_CC_EMI_GST_BP, restoredSub.loan?.taxBp)
        assertEquals(electronics, restoredSub.loan?.categoryId)
        val restoredPurchase = repo.transactionById(res.purchaseTransaction.id!!)!!
        assertEquals(res.subLoan.id, restoredPurchase.financedByAccountId)

        // Hand-built v18 -> v19 migration on disk
        val dbName = "test_migrate_v18_to_v19.db"
        val file = context.getDatabasePath(dbName)
        SQLiteDatabase.deleteDatabase(file)
        try {
            SQLiteDatabase.openOrCreateDatabase(file, null).use { legacy ->
                legacy.version = 18
                legacy.execSQL("CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT NOT NULL)")
                legacy.execSQL("CREATE TABLE banks (key TEXT PRIMARY KEY, name TEXT NOT NULL, created_at INTEGER NOT NULL)")
                legacy.execSQL(
                    "CREATE TABLE accounts (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, kind TEXT NOT NULL, " +
                        "opening_balance INTEGER NOT NULL DEFAULT 0, archived INTEGER NOT NULL DEFAULT 0, sort_order INTEGER NOT NULL DEFAULT 0, " +
                        "created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, bank_key TEXT, credit_limit INTEGER, statement_day INTEGER, " +
                        "due_day INTEGER, number_ending TEXT, number_start TEXT, card_id TEXT, loan_principal INTEGER, loan_rate_bp INTEGER, " +
                        "loan_tenure_months INTEGER, loan_emi INTEGER, loan_start INTEGER)",
                )
                legacy.execSQL(
                    "CREATE TABLE categories (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, type TEXT NOT NULL, " +
                        "icon TEXT NOT NULL, color INTEGER NOT NULL DEFAULT 0, archived INTEGER NOT NULL DEFAULT 0, sort_order INTEGER NOT NULL DEFAULT 0, " +
                        "parent_id INTEGER, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL)",
                )
                legacy.execSQL(
                    "CREATE TABLE people (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, emoji TEXT, color INTEGER NOT NULL DEFAULT 0, " +
                        "archived INTEGER NOT NULL DEFAULT 0, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL)",
                )
                legacy.execSQL("CREATE TABLE tags (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, created_at INTEGER NOT NULL)")
                legacy.execSQL(
                    "CREATE TABLE transactions (id INTEGER PRIMARY KEY AUTOINCREMENT, type TEXT NOT NULL, amount INTEGER NOT NULL, " +
                        "account_id INTEGER NOT NULL, to_account_id INTEGER, category_id INTEGER, occurred_at INTEGER NOT NULL, " +
                        "payee TEXT, note TEXT, recurring_id INTEGER, person_id INTEGER, picture TEXT, split_group TEXT, " +
                        "created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL)",
                )
                legacy.execSQL("CREATE TABLE transaction_tags (transaction_id INTEGER NOT NULL, tag_id INTEGER NOT NULL, PRIMARY KEY (transaction_id, tag_id))")
                legacy.execSQL("CREATE TABLE budgets (id INTEGER PRIMARY KEY AUTOINCREMENT, category_id INTEGER, amount INTEGER, effective_month INTEGER NOT NULL, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL)")
                legacy.execSQL(
                    "CREATE TABLE recurring_rules (id INTEGER PRIMARY KEY AUTOINCREMENT, type TEXT NOT NULL, amount INTEGER NOT NULL, " +
                        "account_id INTEGER NOT NULL, to_account_id INTEGER, category_id INTEGER, payee TEXT, note TEXT, " +
                        "frequency TEXT NOT NULL, interval INTEGER NOT NULL DEFAULT 1, start_date INTEGER NOT NULL, " +
                        "end_date INTEGER, next_date INTEGER NOT NULL, active INTEGER NOT NULL DEFAULT 1, person_id INTEGER, " +
                        "created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL)",
                )
                legacy.execSQL("CREATE TABLE goals (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, target INTEGER NOT NULL, target_date INTEGER, emoji TEXT, account_id INTEGER, saved INTEGER NOT NULL DEFAULT 0, sort_order INTEGER NOT NULL DEFAULT 0, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL)")
                legacy.execSQL("CREATE TABLE debts (id INTEGER PRIMARY KEY AUTOINCREMENT, person_id INTEGER NOT NULL, kind TEXT NOT NULL, amount INTEGER NOT NULL, occurred_at INTEGER NOT NULL, note TEXT, transaction_id INTEGER, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL)")
                val ts = now.toStorage()
                legacy.execSQL("INSERT INTO accounts (name, kind, opening_balance, created_at, updated_at) VALUES ('Cash', 'cash', 50000, $ts, $ts)")
                legacy.execSQL("INSERT INTO categories (name, type, icon, created_at, updated_at) VALUES ('Food', 'expense', 'food', $ts, $ts)")
                legacy.execSQL("INSERT INTO transactions (type, amount, account_id, category_id, occurred_at, created_at, updated_at) VALUES ('expense', 12000, 1, 1, $ts, $ts, $ts)")
            }

            FinanceDatabase(context, name = dbName, clock = { now }).use { upgraded ->
                val migratedRepo = FinanceRepository(upgraded, clock = { now }, dispatcher = Dispatchers.Unconfined)
                assertEquals(1, migratedRepo.accounts().size)
                assertEquals(12_000L, migratedRepo.transactions(TransactionQuery()).items.single().amount)
                // Can now write v19 EMI columns immediately
                val cardId = migratedRepo.saveAccount(Account(name = "Card", kind = AccountKind.Card, createdAt = now, updatedAt = now)).id!!
                val created = migratedRepo.createPurchaseEmi(
                    PurchaseEmiRequest(
                        title = "Watch",
                        fundingAccountId = cardId,
                        categoryId = 1L,
                        purchaseAmount = 12_000_00L,
                        rateBp = 0,
                        tenureMonths = 3,
                        emi = 4_000_00L,
                        occurredAt = now,
                        firstEmiDate = LocalDate.of(2026, 12, 10),
                    ),
                )
                assertEquals(cardId, created.subLoan.loan?.parentAccountId)
            }
        } finally {
            SQLiteDatabase.deleteDatabase(file)
        }
    }

    @Test
    fun forecastBillsCalendarAndRepeatingCostsRouteCardEmisWithGstCorrectly() = runBlocking {
        val (bank, card, electronics) = setupCardAndCategory()
        val emi = emiFor(60_000_00L, 1_500, 6)
        repo.createPurchaseEmi(
            PurchaseEmiRequest(
                title = "TV",
                fundingAccountId = card.id!!,
                categoryId = electronics,
                purchaseAmount = 60_000_00L,
                rateBp = 1_500,
                tenureMonths = 6,
                emi = emi,
                taxBp = INDIAN_CC_EMI_GST_BP,
                occurredAt = now,
                firstEmiDate = LocalDate.of(2026, 12, 10),
            ),
        )
        val accounts = repo.accounts()
        val balances = repo.accountBalances(asOf = repo.settledCutoff())
        val rules = repo.recurringRules()

        // Forecast routes Card -> SubLoan EMI (including estimated GST) onto the card's bill due date (Jan 5)!
        val forecast = buildForecast(
            ForecastFacts(
                today = LocalDate.of(2026, 11, 20),
                accounts = accounts,
                balances = balances,
                upcoming = emptyList(),
                rules = rules,
                cards = listOf(CardFacts(card, bill = null, owedNow = 0L)),
                everydayTotal = 0L,
            ),
            end = LocalDate.of(2027, 1, 10),
            everyday = false,
        )
        val janBill = forecast.items.firstOrNull { it.date == LocalDate.of(2027, 1, 5) && it.accountId == card.id }
        assertNotNull(janBill, "CC EMI on Dec 10 must land on card bill due Jan 5 in Forecast")
        val expectedSplit = emiSplit(60_000_00L, 1_500, emi, INDIAN_CC_EMI_GST_BP)!!
        assertEquals(-(emi + expectedSplit.tax), janBill.effect)

        // BillsCalendar lists Dec 10 EMI without double-counting it as direct cash outflow from billed card
        val decCal = billsMonth(
            CalendarFacts(
                today = LocalDate.of(2026, 11, 20),
                accounts = accounts,
                bills = emptyList(),
                rules = rules,
                upcoming = emptyList(),
                reminders = emptyList(),
            ),
            YearMonth.of(2026, 12),
        )
        assertEquals(0L, decCal.due, "billed card EMI belongs to next month's card bill, not direct Dec due")

        // RepeatingCosts computes EMI commitments including GST capped to remaining months (6 <= 12)
        val commitments = emiCommitments(rules, accounts, balances, LocalDate.of(2026, 11, 20))
        assertEquals(1, commitments.active.size)
        assertEquals(emi + expectedSplit.tax, commitments.perMonth)
        assertTrue(commitments.perYear > 60_000_00L)
        assertEquals(2_00_000_00L, balances[bank.id!!])
    }
}
