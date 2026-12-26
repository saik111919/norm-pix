package com.example.normpix.finance.data

import com.example.normpix.banks.BankCatalog
import com.example.normpix.finance.domain.Account
import com.example.normpix.finance.domain.AccountKind
import com.example.normpix.finance.domain.BILLING_DAYS
import com.example.normpix.finance.domain.Budget
import com.example.normpix.finance.domain.Category
import com.example.normpix.finance.domain.pathName
import com.example.normpix.finance.domain.CategoryType
import com.example.normpix.finance.domain.EMOJI_ICON_PREFIX
import com.example.normpix.finance.domain.emojiOf
import com.example.normpix.finance.domain.CurrencySpec
import com.example.normpix.finance.domain.CustomBank
import com.example.normpix.finance.domain.FinanceTransaction
import com.example.normpix.finance.domain.GoalFault
import com.example.normpix.finance.domain.LoanTerms
import com.example.normpix.finance.domain.MAX_SPLIT_GROUP_LENGTH
import com.example.normpix.finance.domain.MonthKey
import com.example.normpix.finance.domain.NUMBER_ENDING_LENGTH
import com.example.normpix.finance.domain.NUMBER_START_LENGTH
import com.example.normpix.finance.domain.Person
import com.example.normpix.finance.domain.RecurrenceFrequency
import com.example.normpix.finance.domain.MAX_LOAN_RATE_BP
import com.example.normpix.finance.domain.RecurringRule
import com.example.normpix.finance.domain.SavingsGoal
import com.example.normpix.finance.domain.DebtEntry
import com.example.normpix.finance.domain.DebtKind
import com.example.normpix.finance.domain.MAX_TAG_NAME
import com.example.normpix.finance.domain.Tag
import com.example.normpix.finance.domain.TransactionType
import com.example.normpix.finance.domain.cleanGoalName
import com.example.normpix.finance.domain.cleanPersonName
import com.example.normpix.finance.domain.cleanTagName
import com.example.normpix.finance.domain.tagNameFault
import com.example.normpix.finance.domain.emiFor
import com.example.normpix.finance.domain.fault
import com.example.normpix.finance.domain.isPictureName
import com.example.normpix.finance.domain.isSingleEmoji
import com.example.normpix.finance.domain.minorToDecimalString
import com.example.normpix.finance.domain.numberEndingOrNull
import com.example.normpix.finance.domain.numberStartOrNull
import com.example.normpix.finance.domain.splitFault
import com.example.normpix.finance.domain.splitGroupsOf
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * Everything needed to reconstruct the ledger: the unit of export, import,
 * and restore. Identities (ids) are preserved so references stay valid.
 */
data class FinanceSnapshot(
    val currencyCode: String,
    val defaultAccountId: Long? = null,
    val accounts: List<Account>,
    val categories: List<Category>,
    val transactions: List<FinanceTransaction>,
    val budgets: List<Budget>,
    val recurringRules: List<RecurringRule>,
    /** The banks the user added; backups from before banks existed simply have none. */
    val banks: List<CustomBank> = emptyList(),
    /** The people expenses were spent on; backups from before people existed simply have none. */
    val people: List<Person> = emptyList(),
    /**
     * Null: [categories] is every category there is - a backup from before 2026-11-12, or the ledger as it stands (what an undo
     * puts back). Not null: [categories] leaves out the app's own default categories that nothing used and nobody changed
     * ([trimmedForBackup]), and these are the defaults the user had removed - so putting it back gives the app's defaults
     * again, all but these.
     */
    val removedDefaults: List<DefaultCategoryRef>? = null,
    /** The tags the user named (the transactions say which they carry); backups from before tags existed simply have none. */
    val tags: List<Tag> = emptyList(),
    /** The savings goals the user set; backups from before goals existed simply have none. */
    val goals: List<SavingsGoal> = emptyList(),
    /** The records of money lent and borrowed with the people; backups from before them simply have none. */
    val debts: List<DebtEntry> = emptyList(),
)

/** A default category by what the app calls it: its kind ("expense" / "income"), its name and, for a sub-category, its family's. */
data class DefaultCategoryRef(val type: String, val name: String, val parent: String? = null)

/**
 * This ledger as a backup holds it (owner, 2026-11-12: "why include all the categories when it is related to the app; if the user
 * added any then they can be exported"): without the default categories that are still exactly as the app made them and that
 * nothing refers to - no transaction, budget or repeating payment, and no sub-category that is itself kept. Those are the app's, not
 * the user's, and a restore makes them again (`FinanceDatabase.addMissingDefaults`). Of some 250 categories a new ledger keeps a
 * handful.
 *
 * Everything else is kept whole, with its id, so the file still stands on its own for all that is the user's: a category they
 * made, renamed, recoloured, gave another icon, moved or archived, and every default category in use. A default they removed is
 * named in [FinanceSnapshot.removedDefaults] - by the name no category goes by any more - so it does not come back.
 */
fun FinanceSnapshot.trimmedForBackup(): FinanceSnapshot {
    val plan = FinanceDatabase.defaultSeedPlan
    val byId = categories.associateBy { it.id }
    val seeds = plan.associateBy { Triple(it.type, it.parent, it.name) }
    // How many categories of a kind go by a name. A default is only made again where its name is free (nothing is ever doubled),
    // so one that shares its name - the user made a "Hobbies" of their own beside the app's, under Entertainment - could not be
    // made again, and is kept in the file instead. Found by BackupCategoriesTest: left out, it was gone after a restore.
    val namesakes = categories.groupingBy { it.type.key to it.name.trim().lowercase() }.eachCount()
    fun alone(c: Category) = namesakes[c.type.key to c.name.trim().lowercase()] == 1

    /**
     * Whether [c] is a default category exactly as the app makes it - its name, family, icon and colour, and not archived - and
     * can be made again on a restore: the only one of its name, under a family that is the only one of its own.
     */
    fun untouched(c: Category): Boolean {
        val family = c.parentId?.let { byId[it] ?: return false }
        if (family != null && (family.parentId != null || !alone(family))) return false
        val seed = seeds[Triple(c.type.key, family?.name, c.name)] ?: return false
        return alone(c) && !c.archived && c.icon == seed.icon && c.color == seed.color
    }

    val used = HashSet<Long>()
    accounts.mapNotNullTo(used) { it.loan?.categoryId }
    transactions.mapNotNullTo(used) { it.categoryId }
    budgets.mapNotNullTo(used) { it.categoryId }
    recurringRules.mapNotNullTo(used) { it.categoryId }
    val dropped = categories.filter { it.id !in used && untouched(it) }.mapNotNullTo(HashSet()) { it.id }
    // A family stays while anything under it does.
    for (c in categories) if (c.id !in dropped) c.parentId?.let { dropped -= it }

    val names = categories.mapTo(HashSet()) { it.type.key to it.name.trim().lowercase() }
    return copy(
        categories = categories.filter { it.id !in dropped },
        removedDefaults = plan.filter { (it.type to it.name.lowercase()) !in names }.map { DefaultCategoryRef(it.type, it.name, it.parent) },
    )
}

/**
 * Result of reading a backup file: either a validated snapshot or a list of
 * human-readable problems. Nothing is written until the caller restores a
 * snapshot that validated cleanly.
 */
class BackupReadResult private constructor(val snapshot: FinanceSnapshot?, val errors: List<String>) {
    val isValid: Boolean get() = snapshot != null

    companion object {
        fun ok(snapshot: FinanceSnapshot) = BackupReadResult(snapshot, emptyList())
        fun invalid(errors: List<String>) = BackupReadResult(null, errors)
    }
}

private class BackupFormatError(message: String) : Exception(message)

/** JSON backup format (versioned) and CSV transaction export. */
object FinanceBackupCodec {
    const val FORMAT = "normpix-finance-backup"
    /**
     * 2 adds people and the person on an expense. Version 1 files still read (they just have no people); a file with a newer
     * version than this is refused, so an older app never restores a backup and silently drops who the spending was on.
     *
     * 3 (2026-11-12): the file may leave out the default categories nothing used ([trimmedForBackup]) and names the ones the
     * user removed ("removedDefaultCategories"). Version 1 and 2 files list every category and are restored exactly as before;
     * an app from before this refuses a version 3 file rather than restoring it short of the categories it left out.
     *
     * 4 (2026-11-15): an account may carry a "loan" - what was borrowed, the rate, the length, the EMI and the day of the first one -
     * and its kind may be "loan". Only a loan has the key, so a file of version 1 to 3 (which has none) is read and restored exactly as
     * before; an app from before this refuses a version 4 file rather than restoring a loan as a plain account without its terms.
     *
     * 5 (2026-11-15): tags. A top-level "tags" list (`{"id", "name", "createdAt"}`) and, on a transaction that has any, a "tags" list
     * of their ids. Both are optional - absent is none - so a file of version 1 to 4 is read and restored exactly as before; an app
     * from before this refuses a version 5 file rather than restoring it without its tags.
     *
     * 6 (2026-11-15): savings goals. A top-level "goals" list (`{"id", "name", "target", "targetDate", "emoji", "accountId", "saved",
     * "sortOrder", "createdAt", "updatedAt"}`; the account by its id, `targetDate` as "yyyy-MM-dd"). Optional - absent is none - so a file
     * of version 1 to 5 is read and restored exactly as before; an app from before this refuses a version 6 file rather than restoring
     * it without its goals.
     *
     * 7 (2026-11-15): split payments. A transaction that is one part of a split payment carries `"splitGroup": "<id>"` - the id all its
     * parts share (a random UUID; any string of 1 to 64 characters is read). Optional - absent is not split - so a file of version 1
     * to 6 is read and restored exactly as before; an app from before this refuses a version 7 file rather than restoring a payment's
     * parts as separate payments. A group is only valid when it holds together (`splitFault` in `Splits.kt`): 2 to 10 rows, all
     * expenses or all income, on one account, at one date and time, with one payee and one person; else the file is refused. A file
     * this app writes never carries the mark of a group that does not hold.
     *
     * 8 (2026-11-19): money lent and borrowed with the people. A top-level "debts" list (`{"id", "personId", "kind", "amount",
     * "occurredAt", "note", "transactionId", "createdAt", "updatedAt"}`; `kind` is "lent", "borrowed", "repaid_to_me" or "repaid_by_me";
     * `transactionId` the transaction that moved the money, or null). Optional - absent is none - so a file of version 1 to 7 is read and
     * restored exactly as before; an app from before this refuses a version 8 file rather than restoring it without what people owe.
     *
     * 9 (2026-12-25): bulk-purchase and credit-card EMIs as hidden child sub-loans. Optional fields on `accounts[].loan`
     * (`"parentAccountId"`, `"taxBp"`, `"categoryId"`) and on `transactions[]` (`"financedByAccountId"`). All optional - absent is none/0 -
     * so version 1 to 8 files read and restore identically; older apps refuse version 9 rather than dropping EMI links or GST settings.
     */
    const val FORMAT_VERSION = 9

    private val prettyJson = Json { prettyPrint = true }
    private val isoLocal: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS")

    // ---------------------------------------------------------------- JSON

    private fun iso(d: LocalDateTime): String = isoLocal.format(d)

    fun encode(s: FinanceSnapshot, exportedAt: LocalDateTime): String {
        // Only the marks of groups that hold together are written: a file that this app wrote must be one it can read back, and a mark on a
        // group that doesn't (nothing the app writes makes one) would make the whole file refused. The rows themselves are written as they are.
        val holding = splitGroupsOf(s.transactions).filterValues { splitFault(it) == null }.keys
        val root = buildJsonObject {
            put("format", FORMAT)
            put("version", FORMAT_VERSION)
            put("exportedAt", iso(exportedAt))
            put("currency", s.currencyCode)
            put("settings", buildJsonObject { put("defaultAccountId", s.defaultAccountId) })
            put(
                "accounts",
                buildJsonArray {
                    for (a in s.accounts) {
                        add(
                            buildJsonObject {
                                put("id", a.id)
                                put("name", a.name)
                                put("kind", a.kind.key)
                                put("openingBalance", a.openingBalance)
                                put("archived", a.archived)
                                put("sortOrder", a.sortOrder)
                                put("createdAt", iso(a.createdAt))
                                put("updatedAt", iso(a.updatedAt))
                                put("bankKey", a.bankKey)
                                put("creditLimit", a.creditLimit)
                                put("statementDay", a.statementDay)
                                put("dueDay", a.dueDay)
                                put("numberEnding", a.numberEnding)
                                put("numberStart", a.numberStart)
                                put("cardId", a.cardId)
                                // Only a loan has one: every other account is written as it always was.
                                a.loan?.let { loan ->
                                    put(
                                        "loan",
                                        buildJsonObject {
                                            put("principal", loan.principal)
                                            put("rateBp", loan.rateBp)
                                            put("tenureMonths", loan.tenureMonths)
                                            put("emi", loan.emi)
                                            put("start", loan.start.toString())
                                            loan.parentAccountId?.let { put("parentAccountId", it) }
                                            if (loan.taxBp != 0) put("taxBp", loan.taxBp)
                                            loan.categoryId?.let { put("categoryId", it) }
                                        },
                                    )
                                }
                            },
                        )
                    }
                },
            )
            put(
                "banks",
                buildJsonArray {
                    for (b in s.banks) {
                        add(
                            buildJsonObject {
                                put("key", b.key)
                                put("name", b.name)
                                put("createdAt", iso(b.createdAt))
                            },
                        )
                    }
                },
            )
            put(
                "people",
                buildJsonArray {
                    for (p in s.people) {
                        add(
                            buildJsonObject {
                                put("id", p.id)
                                put("name", p.name)
                                put("emoji", p.emoji)
                                put("color", p.color)
                                put("archived", p.archived)
                                put("createdAt", iso(p.createdAt))
                                put("updatedAt", iso(p.updatedAt))
                            },
                        )
                    }
                },
            )
            put(
                "tags",
                buildJsonArray {
                    for (tag in s.tags) {
                        add(
                            buildJsonObject {
                                put("id", tag.id)
                                put("name", tag.name)
                                put("createdAt", iso(tag.createdAt))
                            },
                        )
                    }
                },
            )
            put(
                "goals",
                buildJsonArray {
                    for (g in s.goals) {
                        add(
                            buildJsonObject {
                                put("id", g.id)
                                put("name", g.name)
                                put("target", g.target)
                                put("targetDate", g.targetDate?.toString())
                                put("emoji", g.emoji)
                                put("accountId", g.accountId)
                                // A linked goal keeps no amount of its own (see FinanceRows.goal): the account's balance is what is saved.
                                put("saved", if (g.accountId != null) 0L else g.saved)
                                put("sortOrder", g.sortOrder)
                                put("createdAt", iso(g.createdAt))
                                put("updatedAt", iso(g.updatedAt))
                            },
                        )
                    }
                },
            )
            put(
                "debts",
                buildJsonArray {
                    for (d in s.debts) {
                        add(
                            buildJsonObject {
                                put("id", d.id)
                                put("personId", d.personId)
                                put("kind", d.kind.key)
                                put("amount", d.amount)
                                put("occurredAt", iso(d.occurredAt))
                                put("note", d.note)
                                put("transactionId", d.transactionId)
                                put("createdAt", iso(d.createdAt))
                                put("updatedAt", iso(d.updatedAt))
                            },
                        )
                    }
                },
            )
            put(
                "categories",
                buildJsonArray {
                    for (c in s.categories) {
                        add(
                            buildJsonObject {
                                put("id", c.id)
                                put("name", c.name)
                                put("type", c.type.key)
                                put("icon", c.icon)
                                put("color", c.color)
                                put("archived", c.archived)
                                put("parentId", c.parentId)
                                put("sortOrder", c.sortOrder)
                                put("createdAt", iso(c.createdAt))
                                put("updatedAt", iso(c.updatedAt))
                            },
                        )
                    }
                },
            )
            // Only in a file that leaves the unused default categories out: the defaults the user had removed, so that putting
            // the file back does not bring them back with the rest.
            s.removedDefaults?.let { removed ->
                put(
                    "removedDefaultCategories",
                    buildJsonArray {
                        for (r in removed) {
                            add(
                                buildJsonObject {
                                    put("type", r.type)
                                    put("name", r.name)
                                    put("parent", r.parent)
                                },
                            )
                        }
                    },
                )
            }
            put(
                "transactions",
                buildJsonArray {
                    for (t in s.transactions) {
                        add(
                            buildJsonObject {
                                put("id", t.id)
                                put("type", t.type.key)
                                put("amount", t.amount)
                                put("accountId", t.accountId)
                                put("toAccountId", t.toAccountId)
                                put("categoryId", t.categoryId)
                                put("occurredAt", iso(t.occurredAt))
                                put("payee", t.payee)
                                put("note", t.note)
                                put("recurringId", t.recurringId)
                                put("personId", t.personId)
                                put("picture", t.picture)
                                put("createdAt", iso(t.createdAt))
                                put("updatedAt", iso(t.updatedAt))
                                // Only on a transaction that has tags: every other one is written as it always was.
                                if (t.tagIds.isNotEmpty()) {
                                    put("tags", buildJsonArray { for (id in t.tagIds.sorted()) add(JsonPrimitive(id)) })
                                }
                                // Only on a part of a split payment (that holds): every other one is written as it always was.
                                if (t.splitGroup != null && t.splitGroup in holding) put("splitGroup", t.splitGroup)
                                // Only on a purchase financed by a child EMI sub-loan (version 9).
                                t.financedByAccountId?.let { put("financedByAccountId", it) }
                            },
                        )
                    }
                },
            )
            put(
                "budgets",
                buildJsonArray {
                    for (b in s.budgets) {
                        add(
                            buildJsonObject {
                                put("id", b.id)
                                put("categoryId", b.categoryId)
                                put("amount", b.amount)
                                put("effectiveMonth", b.effectiveMonth.toInt())
                            },
                        )
                    }
                },
            )
            put(
                "recurringRules",
                buildJsonArray {
                    for (r in s.recurringRules) {
                        add(
                            buildJsonObject {
                                put("id", r.id)
                                put("type", r.type.key)
                                put("amount", r.amount)
                                put("accountId", r.accountId)
                                put("toAccountId", r.toAccountId)
                                put("categoryId", r.categoryId)
                                put("payee", r.payee)
                                put("note", r.note)
                                put("frequency", r.frequency.key)
                                put("interval", r.interval)
                                put("startDate", iso(r.startDate))
                                put("endDate", r.endDate?.let(::iso))
                                put("nextDate", iso(r.nextDate))
                                put("active", r.active)
                                put("createdAt", iso(r.createdAt))
                                put("updatedAt", iso(r.updatedAt))
                                put("personId", r.personId)
                            },
                        )
                    }
                },
            )
        }
        return prettyJson.encodeToString(JsonElement.serializer(), root)
    }

    /** Parses and fully validates a backup. Never throws for bad input. */
    fun decode(text: String): BackupReadResult {
        val root = try {
            Json.parseToJsonElement(text)
        } catch (_: Exception) {
            return BackupReadResult.invalid(listOf("This file isn't a NormPix backup (it isn't valid JSON)."))
        }
        if (root !is JsonObject || root.string("format") != FORMAT) {
            return BackupReadResult.invalid(listOf("This file isn't a NormPix finance backup."))
        }
        val version = (root["version"] as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull
        if (version == null || version > FORMAT_VERSION) {
            return BackupReadResult.invalid(
                listOf("This backup was made by a newer version of NormPix. Update the app, then try again."),
            )
        }
        return try {
            val snapshot = parse(root)
            val problems = validate(snapshot)
            if (problems.isEmpty()) BackupReadResult.ok(snapshot) else BackupReadResult.invalid(problems)
        } catch (e: BackupFormatError) {
            BackupReadResult.invalid(listOf(e.message ?: "The backup is damaged."))
        }
    }

    private fun parse(root: JsonObject): FinanceSnapshot {
        val currency = root.requireString("currency", "backup")
        val defaultAccountId = (root["settings"] as? JsonObject)?.longOrNull("defaultAccountId", "settings")

        fun list(key: String): List<JsonObject> {
            val value = root[key]
            if (value == null || value is JsonNull) return emptyList()
            if (value !is JsonArray) throw BackupFormatError("\"$key\" must be a list.")
            return value.map { it as? JsonObject ?: throw BackupFormatError("\"$key\" contains an invalid entry.") }
        }

        // Absent in every file that lists all its categories (versions 1 and 2, and a version 3 file that was not trimmed).
        val removedDefaults = if (root["removedDefaultCategories"].let { it == null || it is JsonNull }) {
            null
        } else {
            list("removedDefaultCategories").map { m ->
                DefaultCategoryRef(
                    type = m.requireString("type", "removed category"),
                    name = m.requireString("name", "removed category"),
                    parent = m.stringOrNull("parent"),
                )
            }
        }

        // When the file was made: what a tag written without its own date is said to have been made at.
        val exportedAt = root.string("exportedAt")?.let(::parseDateTime)

        return FinanceSnapshot(
            currencyCode = currency,
            defaultAccountId = defaultAccountId,
            removedDefaults = removedDefaults,
            // Absent in every file before version 5: no tags.
            tags = list("tags").map { m ->
                Tag(
                    id = m.requireLong("id", "tag"),
                    name = cleanTagName(m.requireString("name", "tag")),
                    createdAt = if (m["createdAt"].let { it == null || it is JsonNull }) {
                        exportedAt ?: LocalDateTime.now()
                    } else {
                        m.date("createdAt", "tag")
                    },
                )
            },
            // Absent in every file before version 6: no goals.
            goals = list("goals").map(::goalOf),
            // Absent in every file before version 8: no records of money owed.
            debts = list("debts").map { m ->
                DebtEntry(
                    id = m.requireLong("id", "debt"),
                    personId = m.requireLong("personId", "debt"),
                    kind = m.string("kind")?.let(DebtKind::of) ?: throw BackupFormatError("A record of money owed has an unknown \"kind\"."),
                    amount = m.requireLong("amount", "debt"),
                    occurredAt = m.date("occurredAt", "debt"),
                    note = m.stringOrNull("note"),
                    transactionId = m.longOrNull("transactionId", "debt"),
                    createdAt = m.date("createdAt", "debt"),
                    updatedAt = m.date("updatedAt", "debt"),
                )
            },
            accounts = list("accounts").map { m ->
                Account(
                    id = m.requireLong("id", "account"),
                    name = m.requireString("name", "account"),
                    kind = m.enumValue(AccountKind.entries, { it.key }, "kind", "account"),
                    openingBalance = m.requireLong("openingBalance", "account"),
                    archived = m.bool("archived"),
                    sortOrder = (m.longOrNull("sortOrder", "account") ?: 0).toInt(),
                    createdAt = m.date("createdAt", "account"),
                    updatedAt = m.date("updatedAt", "account"),
                    bankKey = accountBank(m),
                    creditLimit = m.longOrNull("creditLimit", "account"),
                    statementDay = m.dayOrNull("statementDay", "account"),
                    dueDay = m.dayOrNull("dueDay", "account"),
                    numberEnding = m.stringOrNull("numberEnding"),
                    // Absent in backups made before a card account could keep the start of its number.
                    numberStart = m.stringOrNull("numberStart"),
                    cardId = m.stringOrNull("cardId"),
                    // Absent in every file before version 4, and in the account of one that is not a loan.
                    loan = loanOf(m),
                )
            },
            banks = list("banks").map { m ->
                CustomBank(
                    key = m.requireString("key", "bank"),
                    name = m.requireString("name", "bank"),
                    createdAt = m.date("createdAt", "bank"),
                )
            },
            people = list("people").map { m ->
                Person(
                    id = m.requireLong("id", "person"),
                    name = m.requireString("name", "person"),
                    emoji = m.stringOrNull("emoji"),
                    color = (m.longOrNull("color", "person") ?: 0).toInt(),
                    archived = m.bool("archived"),
                    createdAt = m.date("createdAt", "person"),
                    updatedAt = m.date("updatedAt", "person"),
                )
            },
            categories = list("categories").map { m ->
                Category(
                    id = m.requireLong("id", "category"),
                    name = m.requireString("name", "category"),
                    type = m.enumValue(CategoryType.entries, { it.key }, "type", "category"),
                    icon = m.requireString("icon", "category"),
                    color = (m.longOrNull("color", "category") ?: 0).toInt(),
                    archived = m.bool("archived"),
                    sortOrder = (m.longOrNull("sortOrder", "category") ?: 0).toInt(),
                    createdAt = m.date("createdAt", "category"),
                    updatedAt = m.date("updatedAt", "category"),
                    parentId = m.longOrNull("parentId", "category"),
                )
            },
            transactions = list("transactions").map { m ->
                val id = m.requireLong("id", "transaction")
                FinanceTransaction(
                    id = id,
                    type = m.enumValue(TransactionType.entries, { it.key }, "type", "transaction"),
                    amount = m.requireLong("amount", "transaction"),
                    accountId = m.requireLong("accountId", "transaction"),
                    toAccountId = m.longOrNull("toAccountId", "transaction"),
                    categoryId = m.longOrNull("categoryId", "transaction"),
                    occurredAt = m.date("occurredAt", "transaction"),
                    payee = m.stringOrNull("payee"),
                    note = m.stringOrNull("note"),
                    recurringId = m.longOrNull("recurringId", "transaction"),
                    createdAt = m.date("createdAt", "transaction"),
                    updatedAt = m.date("updatedAt", "transaction"),
                    personId = m.longOrNull("personId", "transaction"),
                    // Only a name the app could have given it: anything else is not a picture of this app's.
                    picture = m.stringOrNull("picture")?.takeIf(::isPictureName),
                    // Absent in every file before version 5, and on a transaction with none.
                    tagIds = tagIdsOf(m, id),
                    // Absent in every file before version 7, and on a transaction that is not part of a split payment.
                    splitGroup = splitGroupOf(m, id),
                    // Absent in every file before version 9, and on an unfinanced transaction.
                    financedByAccountId = m.longOrNull("financedByAccountId", "transaction"),
                )
            },
            budgets = list("budgets").map { m ->
                Budget(
                    id = m.requireLong("id", "budget"),
                    categoryId = m.longOrNull("categoryId", "budget"),
                    amount = m.longOrNull("amount", "budget"),
                    effectiveMonth = m.month("effectiveMonth"),
                )
            },
            recurringRules = list("recurringRules").map { m ->
                RecurringRule(
                    id = m.requireLong("id", "recurring rule"),
                    type = m.enumValue(TransactionType.entries, { it.key }, "type", "recurring rule"),
                    amount = m.requireLong("amount", "recurring rule"),
                    accountId = m.requireLong("accountId", "recurring rule"),
                    toAccountId = m.longOrNull("toAccountId", "recurring rule"),
                    categoryId = m.longOrNull("categoryId", "recurring rule"),
                    payee = m.stringOrNull("payee"),
                    note = m.stringOrNull("note"),
                    frequency = m.enumValue(RecurrenceFrequency.entries, { it.key }, "frequency", "recurring rule"),
                    interval = (m.longOrNull("interval", "recurring rule") ?: 1).toInt(),
                    startDate = m.date("startDate", "recurring rule"),
                    endDate = if (m["endDate"].let { it == null || it is JsonNull }) null else m.date("endDate", "recurring rule"),
                    nextDate = m.date("nextDate", "recurring rule"),
                    active = (m["active"] as? JsonPrimitive)?.booleanOrNull != false,
                    createdAt = m.date("createdAt", "recurring rule"),
                    updatedAt = m.date("updatedAt", "recurring rule"),
                    personId = m.longOrNull("personId", "recurring rule"),
                )
            },
        )
    }

    /**
     * An account's loan, or null where it has none (the key is missing or null). The terms are read as they are written - a number
     * that is no number, or a day that is no day, is a damaged file - and checked by [validate] with the rest. An EMI left out is worked
     * out from the other terms, when those hold.
     */
    private fun loanOf(account: JsonObject): LoanTerms? {
        val value = account["loan"]
        if (value == null || value is JsonNull) return null
        val loan = value as? JsonObject ?: throw BackupFormatError("An account has an invalid \"loan\".")
        val principal = loan.requireLong("principal", "loan")
        val rateBp = loan.requireLong("rateBp", "loan").toIntOrClamped()
        val tenure = loan.requireLong("tenureMonths", "loan").toIntOrClamped()
        val start = loan.string("start")?.let(::parseDateTime)?.toLocalDate()
            ?: throw BackupFormatError("A loan has an invalid date in \"start\".")
        val given = loan.longOrNull("emi", "loan")
        val emi = given ?: if (principal > 0 && tenure in 1..600 && rateBp in 0..MAX_LOAN_RATE_BP) emiFor(principal, rateBp, tenure) else 0L
        val parentAccountId = loan.longOrNull("parentAccountId", "loan")
        val taxBp = loan.longOrNull("taxBp", "loan")?.toIntOrClamped() ?: 0
        val categoryId = loan.longOrNull("categoryId", "loan")
        return LoanTerms(principal, rateBp, tenure, emi, start, parentAccountId = parentAccountId, taxBp = taxBp, categoryId = categoryId)
    }

    /**
     * One goal as the file writes it. Every number and date is read as it is written - one that is no number, or a day that is no day, is a
     * damaged file - and what is read is checked by [validate] with the rest. `targetDate` is a day ("yyyy-MM-dd"), or missing or null for
     * a goal with no date; `saved` missing is nothing saved.
     */
    private fun goalOf(m: JsonObject): SavingsGoal {
        val date = m["targetDate"]
        val targetDate = if (date == null || date is JsonNull) {
            null
        } else {
            m.string("targetDate")?.let(::parseDateTime)?.toLocalDate() ?: throw BackupFormatError("A goal has an invalid date in \"targetDate\".")
        }
        return SavingsGoal(
            id = m.requireLong("id", "goal"),
            name = cleanGoalName(m.requireString("name", "goal")),
            target = m.requireLong("target", "goal"),
            targetDate = targetDate,
            emoji = m.stringOrNull("emoji"),
            accountId = m.longOrNull("accountId", "goal"),
            saved = m.longOrNull("saved", "goal") ?: 0L,
            sortOrder = (m.longOrNull("sortOrder", "goal") ?: 0L).coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt(),
            createdAt = m.date("createdAt", "goal"),
            updatedAt = m.date("updatedAt", "goal"),
        )
    }

    /**
     * The tags of the transaction [transactionId] as its "tags" list names them (their ids), or none where the key is missing or null.
     * A list that is no list of whole numbers is a damaged file, and so is one that names a tag twice: a set would quietly drop the
     * second, and nothing this app writes has one. Whether each tag is in the file is for [validate].
     */
    private fun tagIdsOf(transaction: JsonObject, transactionId: Long): Set<Long> {
        val value = transaction["tags"]
        if (value == null || value is JsonNull) return emptySet()
        val list = value as? JsonArray ?: throw BackupFormatError("Transaction #$transactionId has an invalid \"tags\".")
        val ids = list.map { entry ->
            (entry as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull
                ?: throw BackupFormatError("Transaction #$transactionId has an invalid \"tags\".")
        }
        val set = LinkedHashSet(ids)
        if (set.size != ids.size) throw BackupFormatError("Transaction #$transactionId has the same tag twice.")
        return set
    }

    /**
     * The split group of the transaction [transactionId] as its "splitGroup" says, or none where the key is missing or null. Anything
     * but a text of 1 to [MAX_SPLIT_GROUP_LENGTH] characters (that isn't blank) is a damaged file. Whether the group holds together is for
     * [validate].
     */
    private fun splitGroupOf(transaction: JsonObject, transactionId: Long): String? {
        val value = transaction["splitGroup"]
        if (value == null || value is JsonNull) return null
        val group = (value as? JsonPrimitive)?.takeIf { it.isString }?.content
        if (group == null || group.isBlank() || group.length > MAX_SPLIT_GROUP_LENGTH) {
            throw BackupFormatError("Transaction #$transactionId has an invalid \"splitGroup\".")
        }
        return group
    }

    /** A number as an Int, one outside Int's range kept as the nearest Int that is outside any range a loan allows (not wrapped into one). */
    private fun Long.toIntOrClamped(): Int = coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()

    /**
     * An account's bank. Backups made before banks existed have no `bankKey` at all (not even null), so they get the same
     * leading-bank-name link the database migration gives the same account; a `bankKey` that is present is taken as it is.
     */
    private fun accountBank(m: JsonObject): String? {
        if ("bankKey" in m) return m.stringOrNull("bankKey")
        if (m.string("kind") == AccountKind.Cash.key) return null
        return m.string("name")?.let { BankCatalog.BuiltIn.leading(it)?.key }
    }

    /**
     * Referential and semantic checks (the same invariants the database
     * enforces), reported as a short list of readable problems.
     */
    fun validate(s: FinanceSnapshot): List<String> {
        val problems = mutableListOf<String>()
        fun add(message: String) {
            if (problems.size < 8) problems += message
        }

        if (CurrencySpec.all.none { it.code == s.currencyCode }) {
            add("Unsupported currency \"${s.currencyCode}\".")
        }

        fun ids(values: List<Long?>, what: String): Set<Long> {
            val seen = mutableSetOf<Long>()
            for (id in values) {
                if (id == null || !seen.add(id)) {
                    add("The backup has missing or duplicate $what ids.")
                    break
                }
            }
            return seen
        }

        val accountIds = ids(s.accounts.map { it.id }, "account")
        val categoryIds = ids(s.categories.map { it.id }, "category")
        val ruleIds = ids(s.recurringRules.map { it.id }, "recurring rule")
        val personIds = ids(s.people.map { it.id }, "person")
        val tagIds = ids(s.tags.map { it.id }, "tag")
        ids(s.goals.map { it.id }, "goal")
        val transactionIds = ids(s.transactions.map { it.id }, "transaction")
        ids(s.debts.map { it.id }, "record of money owed")
        ids(s.budgets.map { it.id }, "budget")
        val categoryTypes = s.categories.associate { it.id to it.type }

        for (a in s.accounts) if (a.name.isBlank()) add("An account has no name.")
        for (a in s.accounts) {
            val limit = a.creditLimit ?: continue
            if (limit <= 0) add("Account \"${a.name}\" has a credit limit that is not above zero.")
            if (a.kind != AccountKind.Card) add("Account \"${a.name}\" has a credit limit but is not a card.")
        }
        for (a in s.accounts) {
            if (a.statementDay == null && a.dueDay == null) continue
            if (a.statementDay != null && a.statementDay !in BILLING_DAYS) add("Account \"${a.name}\" has a statement date that is not a day of the month.")
            if (a.dueDay != null && a.dueDay !in BILLING_DAYS) add("Account \"${a.name}\" has a payment due date that is not a day of the month.")
            if (a.kind != AccountKind.Card) add("Account \"${a.name}\" has a statement or due date but is not a card.")
        }
        for (a in s.accounts) {
            if (a.numberEnding == null && a.numberStart == null && a.cardId == null) continue
            if (a.numberEnding != null && numberEndingOrNull(a.numberEnding) == null) add("Account \"${a.name}\" has a number ending that is not $NUMBER_ENDING_LENGTH digits.")
            if (a.numberStart != null && numberStartOrNull(a.numberStart) == null) add("Account \"${a.name}\" has a number start that is not $NUMBER_START_LENGTH digits.")
            if (a.kind == AccountKind.Cash) add("Account \"${a.name}\" has a number or a card but is cash.")
        }
        val accountsById = s.accounts.associateBy { it.id }
        for (a in s.accounts) {
            val loan = a.loan
            if (loan == null) {
                if (a.kind == AccountKind.Loan) add("Account \"${a.name}\" is a loan but has no loan details.")
                continue
            }
            loan.fault()?.let { add("Account \"${a.name}\" ${it.reason}.") }
            if (a.kind == AccountKind.Card) add("Account \"${a.name}\" has loan details but is a card.")
            val parentId = loan.parentAccountId
            if (parentId != null) {
                val parent = accountsById[parentId]
                when {
                    parentId == a.id -> add("Account \"${a.name}\" cannot be an EMI under itself.")
                    parent == null -> add("Account \"${a.name}\" is an EMI under an account that is not in the backup.")
                    parent.isLoan -> add("Account \"${a.name}\" is an EMI under another loan.")
                }
            }
            val catId = loan.categoryId
            if (catId != null) {
                if (catId !in categoryIds) {
                    add("Account \"${a.name}\" refers to a missing EMI category.")
                } else if (categoryTypes[catId] != CategoryType.Expense) {
                    add("Account \"${a.name}\" uses a non-expense EMI category.")
                }
            }
        }
        val bankKeys = s.banks.mapTo(mutableSetOf()) { it.key }
        if (bankKeys.size != s.banks.size) add("The backup has duplicate banks.")
        for (b in s.banks) if (b.name.isBlank()) add("A bank has no name.")
        for (a in s.accounts) {
            val bank = a.bankKey ?: continue
            if (bank !in bankKeys && BankCatalog.BuiltIn.byKey(bank) == null) add("Account \"${a.name}\" refers to a missing bank.")
        }
        for (p in s.people) {
            if (p.name.isBlank()) add("A person has no name.")
            if (p.emoji != null && !isSingleEmoji(p.emoji)) add("Person \"${p.name}\" has a picture that is not one emoji.")
        }
        if (s.people.map { cleanPersonName(it.name).lowercase() }.let { it.size != it.toSet().size }) {
            add("The backup has two people with the same name.")
        }
        // A tag's name holds as the app's own does (1 to 30 characters), and no two tags share one whatever its case.
        for (tag in s.tags) {
            val name = cleanTagName(tag.name)
            when {
                name.isEmpty() -> add("A tag has no name.")
                tagNameFault(name) != null -> add("Tag \"$name\" has a name longer than $MAX_TAG_NAME characters.")
            }
        }
        if (s.tags.map { cleanTagName(it.name).lowercase() }.let { it.size != it.toSet().size }) {
            add("The backup has two tags with the same name.")
        }
        // A goal holds as the app's own do (a name of 1 to 40 characters, a target above zero, nothing saved below zero, one emoji or none)
        // and counts an account that is in the file, or none. What kind the account is does not matter here: it may have been changed
        // since the goal was made (a goal is never refused for that), and a card or a loan then counts as nothing saved.
        for (g in s.goals) {
            when (val fault = g.fault()) {
                null -> Unit
                GoalFault.Name -> add("A goal has no name.")
                else -> add("Goal \"${cleanGoalName(g.name)}\" ${fault.reason}.")
            }
            if (g.accountId != null && g.accountId !in accountIds) add("Goal \"${cleanGoalName(g.name)}\" is linked to an account that is not in the backup.")
        }
        // A record of money owed holds as the app's own do (an amount above zero, a short note), is with a person in the file, and names
        // a transaction in the file or none.
        for (d in s.debts) {
            when (val fault = d.fault()) {
                null -> Unit
                else -> add("A record of money owed ${fault.reason}.")
            }
            if (d.personId !in personIds) add("A record of money owed is with a person who is not in the backup.")
            if (d.transactionId != null && d.transactionId !in transactionIds) add("A record of money owed names a transaction that is not in the backup.")
        }
        for (c in s.categories) if (c.name.isBlank()) add("A category has no name.")
        val categoriesById = s.categories.associateBy { it.id }
        for (c in s.categories) {
            if (c.icon.startsWith(EMOJI_ICON_PREFIX) && emojiOf(c.icon) == null) add("Category \"${c.name}\" has an icon that is not one emoji.")
            val parentId = c.parentId ?: continue
            val parent = categoriesById[parentId]
            when {
                parent == null -> add("Category \"${c.name}\" is under a category that is not in the backup.")
                parent.parentId != null -> add("Category \"${c.name}\" is more than one level down.")
                parent.type != c.type -> add("Category \"${c.name}\" is not the same kind as its parent.")
            }
        }

        fun shapeProblem(
            type: TransactionType,
            amount: Long,
            accountId: Long,
            toAccountId: Long?,
            categoryId: Long?,
        ): String? {
            if (amount <= 0) return "has an amount that is zero or negative"
            if (accountId !in accountIds) return "refers to a missing account"
            if (type == TransactionType.Transfer) {
                if (toAccountId == null || toAccountId !in accountIds) return "is a transfer to a missing account"
                if (toAccountId == accountId) return "transfers to the same account"
                if (categoryId != null) return "is a transfer with a category"
            } else {
                if (toAccountId != null) return "has a destination but is no transfer"
                if (categoryId == null || categoryId !in categoryIds) return "refers to a missing category"
                if (categoryTypes[categoryId] != CategoryType.forTransaction(type)) {
                    return "uses a category of the wrong type"
                }
            }
            return null
        }

        for (t in s.transactions) {
            shapeProblem(t.type, t.amount, t.accountId, t.toAccountId, t.categoryId)
                ?.let { add("Transaction #${t.id} $it.") }
            if (t.recurringId != null && t.recurringId !in ruleIds) {
                add("Transaction #${t.id} refers to a missing recurring rule.")
            }
            if (t.personId != null) {
                if (t.type != TransactionType.Expense) add("Transaction #${t.id} names a person but is not an expense.")
                if (t.personId !in personIds) add("Transaction #${t.id} refers to a missing person.")
            }
            if (t.tagIds.isNotEmpty()) {
                if (t.type == TransactionType.Transfer) add("Transaction #${t.id} is a transfer with tags.")
                if (t.tagIds.any { it !in tagIds }) add("Transaction #${t.id} refers to a missing tag.")
            }
            val financedBy = t.financedByAccountId
            if (financedBy != null) {
                if (t.type != TransactionType.Expense) add("Transaction #${t.id} is marked as financed by an EMI but is not an expense.")
                val loanAcc = accountsById[financedBy]
                if (loanAcc == null || !loanAcc.isLoan) add("Transaction #${t.id} refers to a missing EMI loan account.")
            }
        }
        // A split payment holds together as the app's own do: 2 to 10 rows, all spending or all income (never a transfer), on one account,
        // at one date and time, with one payee and one person. The first of its rows names it, as the rows themselves have no name.
        for ((_, rows) in splitGroupsOf(s.transactions)) {
            splitFault(rows)?.let { add("A split payment (transaction #${rows.first().id}) ${it.problem}.") }
        }
        for (r in s.recurringRules) {
            shapeProblem(r.type, r.amount, r.accountId, r.toAccountId, r.categoryId)
                ?.let { add("Recurring rule #${r.id} $it.") }
            if (r.interval < 1) add("Recurring rule #${r.id} has an invalid interval.")
            if (r.personId != null) {
                if (r.type != TransactionType.Expense) add("Recurring rule #${r.id} names a person but is not an expense.")
                if (r.personId !in personIds) add("Recurring rule #${r.id} refers to a missing person.")
            }
        }
        val budgetTargets = mutableSetOf<String>()
        for (b in s.budgets) {
            if (b.amount != null && b.amount <= 0) add("Budget #${b.id} has an amount that is zero or negative.")
            if (b.categoryId != null && b.categoryId !in categoryIds) add("Budget #${b.id} refers to a missing category.")
            if (!budgetTargets.add("${b.categoryId}:${b.effectiveMonth.toInt()}")) {
                add("The backup has two budgets for the same month and target.")
            }
        }
        if (s.defaultAccountId != null && s.defaultAccountId !in accountIds) {
            add("The default account in the backup does not exist.")
        }
        return problems
    }

    // ----------------------------------------------------------------- CSV

    /**
     * Transactions as CSV (one row each, newest first as given). Amounts are
     * plain decimals; text cells are quoted and neutralized against formula
     * injection when opened in a spreadsheet.
     */
    fun encodeCsv(s: FinanceSnapshot, formatDate: (LocalDateTime) -> String): String {
        val currency = CurrencySpec.byCode(s.currencyCode)
        val accounts = s.accounts.associate { it.id to it.name }
        val categories = s.categories.associate { it.id to s.categories.pathName(it) }
        val people = s.people.associate { it.id to it.name }
        val tags = s.tags.associate { it.id to it.name }
        return buildString {
            appendLine(
                csvRow(listOf("Date", "Type", "Amount", "Currency", "Account", "To account", "Category", "Payee", "Note", "Person", "Tags")),
            )
            for (t in s.transactions) {
                appendLine(
                    csvRow(
                        listOf(
                            formatDate(t.occurredAt),
                            t.type.key,
                            minorToDecimalString(t.amount, currency.decimals),
                            currency.code,
                            accounts[t.accountId] ?: "",
                            t.toAccountId?.let { accounts[it] } ?: "",
                            t.categoryId?.let { categories[it] } ?: "",
                            t.payee ?: "",
                            t.note ?: "",
                            t.personId?.let { people[it] } ?: "",
                            // Its tags' names, alphabetical, in one cell ("Reimbursable; Tax-deductible").
                            t.tagIds.mapNotNull { tags[it] }.sortedWith(String.CASE_INSENSITIVE_ORDER).joinToString("; "),
                        ),
                    ),
                )
            }
        }
    }

    private fun csvRow(cells: List<String>): String = cells.joinToString(",") { csvCell(it) }

    private val csvSpecial = Regex("[\",\\r\\n]")

    private fun csvCell(value: String): String {
        var text = value
        // Spreadsheet formula-injection guard. Amounts are unaffected: they are
        // always plain positive decimals starting with a digit.
        if (text.isNotEmpty() && text[0] in "=+-@\t\r") text = "'$text"
        if (csvSpecial.containsMatchIn(text)) text = "\"" + text.replace("\"", "\"\"") + "\""
        return text
    }

    // ------------------------------------------------------- JSON readers

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonObject.requireString(key: String, what: String): String =
        string(key) ?: throw BackupFormatError("A $what has an invalid \"$key\".")

    private fun JsonObject.stringOrNull(key: String): String? = string(key)?.takeIf { it.isNotEmpty() }

    private fun JsonObject.requireLong(key: String, what: String): Long =
        (this[key] as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull
            ?: throw BackupFormatError("A $what has an invalid \"$key\".")

    private fun JsonObject.longOrNull(key: String, what: String): Long? {
        val value = this[key]
        if (value == null || value is JsonNull) return null
        return (value as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull
            ?: throw BackupFormatError("A $what has an invalid \"$key\".")
    }

    /**
     * A day of the month, or null where the key is missing (a backup from before cards had dates). A number that is no day
     * is kept as one that [validate] will refuse, instead of being wrapped into range by a narrowing conversion.
     */
    private fun JsonObject.dayOrNull(key: String, what: String): Int? =
        longOrNull(key, what)?.coerceIn(-1L, 100L)?.toInt()

    private fun JsonObject.bool(key: String): Boolean = (this[key] as? JsonPrimitive)?.booleanOrNull == true

    private fun JsonObject.date(key: String, what: String): LocalDateTime =
        string(key)?.let(::parseDateTime) ?: throw BackupFormatError("A $what has an invalid date in \"$key\".")

    private fun JsonObject.month(key: String): MonthKey {
        val value = (this[key] as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull
        if (value != null && value % 100 in 1..12 && value in 100..999_912) return MonthKey.fromInt(value.toInt())
        throw BackupFormatError("A budget has an invalid month.")
    }

    private fun <T> JsonObject.enumValue(values: List<T>, key: (T) -> String, field: String, what: String): T {
        val value = string(field)
        return values.firstOrNull { key(it) == value } ?: throw BackupFormatError("A $what has an unknown \"$field\".")
    }
}

/**
 * Parses an ISO-8601 moment leniently: local date-times (what NormPix
 * writes), plain dates, and zoned timestamps (converted to local time).
 */
internal fun parseDateTime(text: String): LocalDateTime? {
    val value = text.trim()
    return try {
        when {
            value.endsWith("Z") || value.matches(Regex(".*[+-]\\d\\d:?\\d\\d$")) && value.contains('T') ->
                OffsetDateTime.parse(value).atZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime()
            value.contains('T') || value.contains(' ') ->
                LocalDateTime.parse(value.replace(' ', 'T'))
            else -> LocalDate.parse(value).atStartOfDay()
        }
    } catch (_: DateTimeParseException) {
        try {
            Instant.parse(value).atZone(ZoneId.systemDefault()).toLocalDateTime()
        } catch (_: DateTimeParseException) {
            null
        }
    }
}
