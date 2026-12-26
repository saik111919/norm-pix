package com.example.normpix.finance.data

import android.content.ContentValues
import android.database.Cursor
import com.example.normpix.finance.domain.Account
import com.example.normpix.finance.domain.AccountKind
import com.example.normpix.finance.domain.Budget
import com.example.normpix.finance.domain.Category
import com.example.normpix.finance.domain.CategoryType
import com.example.normpix.finance.domain.DebtEntry
import com.example.normpix.finance.domain.DebtKind
import com.example.normpix.finance.domain.CustomBank
import com.example.normpix.finance.domain.FinanceTransaction
import com.example.normpix.finance.domain.LoanTerms
import com.example.normpix.finance.domain.MAX_LOAN_RATE_BP
import com.example.normpix.finance.domain.MonthKey
import com.example.normpix.finance.domain.Person
import com.example.normpix.finance.domain.RecurrenceFrequency
import com.example.normpix.finance.domain.RecurringRule
import com.example.normpix.finance.domain.SavingsGoal
import com.example.normpix.finance.domain.Tag
import com.example.normpix.finance.domain.TransactionType
import com.example.normpix.finance.domain.emiFor
import java.time.LocalDateTime
import java.time.ZoneOffset

/*
 * Conversions between SQLite rows and domain entities.
 *
 * Moments are stored as the *wall-clock* time the user saw, encoded as
 * milliseconds since epoch as if that wall clock were UTC. A purchase entered
 * at 23:30 therefore stays on that calendar day no matter what time zone the
 * phone later travels to, and SQL day/month grouping needs no `localtime`
 * conversion - results are identical on every device and in tests.
 */

internal fun LocalDateTime.toStorage(): Long = toEpochSecond(ZoneOffset.UTC) * 1000 + nano / 1_000_000

internal fun Long.toLocalDateTime(): LocalDateTime =
    LocalDateTime.ofEpochSecond(Math.floorDiv(this, 1000L), Math.floorMod(this, 1000L).toInt() * 1_000_000, ZoneOffset.UTC)

// ---- Cursor access ---------------------------------------------------------

internal fun Cursor.long(column: String): Long = getLong(getColumnIndexOrThrow(column))

internal fun Cursor.int(column: String): Int = getInt(getColumnIndexOrThrow(column))

internal fun Cursor.string(column: String): String = getString(getColumnIndexOrThrow(column))

internal fun Cursor.longOrNull(column: String): Long? {
    val index = getColumnIndexOrThrow(column)
    return if (isNull(index)) null else getLong(index)
}

internal fun Cursor.intOrNull(column: String): Int? {
    val index = getColumnIndexOrThrow(column)
    return if (isNull(index)) null else getInt(index)
}

internal fun Cursor.stringOrNull(column: String): String? {
    val index = getColumnIndexOrThrow(column)
    return if (isNull(index)) null else getString(index)
}

internal inline fun <T> Cursor.map(transform: (Cursor) -> T): List<T> = use {
    buildList(count) { while (moveToNext()) add(transform(this@map)) }
}

// ---- ContentValues ---------------------------------------------------------

internal fun ContentValues.putNullable(key: String, value: Long?) {
    if (value == null) putNull(key) else put(key, value)
}

internal fun ContentValues.putNullable(key: String, value: Int?) {
    if (value == null) putNull(key) else put(key, value)
}

internal fun ContentValues.putNullable(key: String, value: String?) {
    if (value == null) putNull(key) else put(key, value)
}

// ---- Entities <-> rows -----------------------------------------------------

internal object FinanceRows {
    fun account(a: Account) = ContentValues().apply {
        a.id?.let { put("id", it) }
        put("name", a.name)
        put("kind", a.kind.key)
        put("opening_balance", a.openingBalance)
        put("archived", if (a.archived) 1 else 0)
        put("sort_order", a.sortOrder)
        put("created_at", a.createdAt.toStorage())
        put("updated_at", a.updatedAt.toStorage())
        putNullable("bank_key", a.bankKey)
        putNullable("credit_limit", a.creditLimit)
        putNullable("statement_day", a.statementDay)
        putNullable("due_day", a.dueDay)
        putNullable("number_ending", a.numberEnding)
        putNullable("number_start", a.numberStart)
        putNullable("card_id", a.cardId)
        // An account is a loan when it has a principal; the loan columns are set together or all empty.
        putNullable("loan_principal", a.loan?.principal)
        putNullable("loan_rate_bp", a.loan?.rateBp)
        putNullable("loan_tenure_months", a.loan?.tenureMonths)
        putNullable("loan_emi", a.loan?.emi)
        putNullable("loan_start", a.loan?.start?.atStartOfDay()?.toStorage())
        putNullable("loan_parent_account_id", a.loan?.parentAccountId)
        putNullable("loan_tax_bp", a.loan?.taxBp?.takeIf { it > 0 })
        putNullable("loan_category_id", a.loan?.categoryId)
    }

    fun bank(b: CustomBank) = ContentValues().apply {
        put("key", b.key)
        put("name", b.name)
        put("created_at", b.createdAt.toStorage())
    }

    fun toBank(c: Cursor) = CustomBank(
        key = c.string("key"),
        name = c.string("name"),
        createdAt = c.long("created_at").toLocalDateTime(),
    )

    fun toAccount(c: Cursor) = Account(
        id = c.long("id"),
        name = c.string("name"),
        kind = AccountKind.fromKey(c.string("kind")) ?: AccountKind.Other,
        openingBalance = c.long("opening_balance"),
        archived = c.int("archived") == 1,
        sortOrder = c.int("sort_order"),
        createdAt = c.long("created_at").toLocalDateTime(),
        updatedAt = c.long("updated_at").toLocalDateTime(),
        bankKey = c.stringOrNull("bank_key"),
        creditLimit = c.longOrNull("credit_limit"),
        statementDay = c.intOrNull("statement_day"),
        dueDay = c.intOrNull("due_day"),
        numberEnding = c.stringOrNull("number_ending"),
        numberStart = c.stringOrNull("number_start"),
        cardId = c.stringOrNull("card_id"),
        loan = loan(c),
    )

    /**
     * The loan an account row describes, or null for an account that is not one. A row with a principal but a missing term (nothing in
     * this app writes one) is read as no loan rather than failing every read of the ledger; its columns are left as they are.
     */
    private fun loan(c: Cursor): LoanTerms? {
        val principal = c.longOrNull("loan_principal") ?: return null
        val rateBp = c.intOrNull("loan_rate_bp") ?: return null
        val tenure = c.intOrNull("loan_tenure_months") ?: return null
        val start = c.longOrNull("loan_start")?.toLocalDateTime()?.toLocalDate() ?: return null
        // The EMI is worked out from the others where it was left empty (a loan made outside the app); nothing writes it so.
        val emi = c.longOrNull("loan_emi") ?: if (principal > 0 && tenure > 0 && rateBp in 0..MAX_LOAN_RATE_BP) emiFor(principal, rateBp, tenure) else return null
        val parentAccountId = c.longOrNull("loan_parent_account_id")
        val taxBp = c.intOrNull("loan_tax_bp") ?: 0
        val categoryId = c.longOrNull("loan_category_id")
        return LoanTerms(principal, rateBp, tenure, emi, start, parentAccountId = parentAccountId, taxBp = taxBp, categoryId = categoryId)
    }

    fun category(cat: Category) = ContentValues().apply {
        cat.id?.let { put("id", it) }
        put("name", cat.name)
        put("type", cat.type.key)
        put("icon", cat.icon)
        put("color", cat.color)
        put("archived", if (cat.archived) 1 else 0)
        put("sort_order", cat.sortOrder)
        put("created_at", cat.createdAt.toStorage())
        put("updated_at", cat.updatedAt.toStorage())
        putNullable("parent_id", cat.parentId)
    }

    fun toCategory(c: Cursor) = Category(
        id = c.long("id"),
        name = c.string("name"),
        type = CategoryType.fromKey(c.string("type")) ?: CategoryType.Expense,
        icon = c.string("icon"),
        color = c.int("color"),
        archived = c.int("archived") == 1,
        sortOrder = c.int("sort_order"),
        createdAt = c.long("created_at").toLocalDateTime(),
        updatedAt = c.long("updated_at").toLocalDateTime(),
        parentId = c.longOrNull("parent_id"),
    )

    fun transaction(t: FinanceTransaction) = ContentValues().apply {
        t.id?.let { put("id", it) }
        put("type", t.type.key)
        put("amount", t.amount)
        put("account_id", t.accountId)
        putNullable("to_account_id", t.toAccountId)
        putNullable("category_id", t.categoryId)
        put("occurred_at", t.occurredAt.toStorage())
        putNullable("payee", t.payee)
        putNullable("note", t.note)
        putNullable("recurring_id", t.recurringId)
        put("created_at", t.createdAt.toStorage())
        put("updated_at", t.updatedAt.toStorage())
        putNullable("person_id", t.personId)
        putNullable("picture", t.picture)
        putNullable("split_group", t.splitGroup)
        putNullable("financed_by_account_id", t.financedByAccountId)
    }

    fun person(p: Person) = ContentValues().apply {
        p.id?.let { put("id", it) }
        put("name", p.name)
        putNullable("emoji", p.emoji)
        put("color", p.color)
        put("archived", if (p.archived) 1 else 0)
        put("created_at", p.createdAt.toStorage())
        put("updated_at", p.updatedAt.toStorage())
    }

    fun toPerson(c: Cursor) = Person(
        id = c.long("id"),
        name = c.string("name"),
        emoji = c.stringOrNull("emoji"),
        color = c.int("color"),
        archived = c.int("archived") == 1,
        createdAt = c.long("created_at").toLocalDateTime(),
        updatedAt = c.long("updated_at").toLocalDateTime(),
    )

    fun toTransaction(c: Cursor) = FinanceTransaction(
        id = c.long("id"),
        type = checkNotNull(TransactionType.fromKey(c.string("type"))),
        amount = c.long("amount"),
        accountId = c.long("account_id"),
        toAccountId = c.longOrNull("to_account_id"),
        categoryId = c.longOrNull("category_id"),
        occurredAt = c.long("occurred_at").toLocalDateTime(),
        payee = c.stringOrNull("payee"),
        note = c.stringOrNull("note"),
        recurringId = c.longOrNull("recurring_id"),
        createdAt = c.long("created_at").toLocalDateTime(),
        updatedAt = c.long("updated_at").toLocalDateTime(),
        personId = c.longOrNull("person_id"),
        picture = c.stringOrNull("picture"),
        splitGroup = c.stringOrNull("split_group"),
        financedByAccountId = c.longOrNull("financed_by_account_id"),
    )

    fun tag(t: Tag) = ContentValues().apply {
        t.id?.let { put("id", it) }
        put("name", t.name)
        put("created_at", t.createdAt.toStorage())
    }

    fun toTag(c: Cursor) = Tag(
        id = c.long("id"),
        name = c.string("name"),
        createdAt = c.long("created_at").toLocalDateTime(),
    )

    /**
     * A goal's row. A goal linked to an account keeps no amount of its own - the account's balance is what is saved - so its `saved` is
     * written as zero whatever the goal carries: one whose account is deleted then falls back to "on its own" with nothing saved.
     */
    fun goal(g: SavingsGoal) = ContentValues().apply {
        g.id?.let { put("id", it) }
        put("name", g.name)
        put("target", g.target)
        putNullable("target_date", g.targetDate?.atStartOfDay()?.toStorage())
        putNullable("emoji", g.emoji)
        putNullable("account_id", g.accountId)
        put("saved", if (g.accountId != null) 0L else g.saved)
        put("sort_order", g.sortOrder)
        put("created_at", g.createdAt.toStorage())
        put("updated_at", g.updatedAt.toStorage())
    }

    fun toGoal(c: Cursor) = SavingsGoal(
        id = c.long("id"),
        name = c.string("name"),
        target = c.long("target"),
        targetDate = c.longOrNull("target_date")?.toLocalDateTime()?.toLocalDate(),
        emoji = c.stringOrNull("emoji"),
        accountId = c.longOrNull("account_id"),
        saved = c.long("saved"),
        sortOrder = c.int("sort_order"),
        createdAt = c.long("created_at").toLocalDateTime(),
        updatedAt = c.long("updated_at").toLocalDateTime(),
    )

    fun debt(d: DebtEntry) = ContentValues().apply {
        d.id?.let { put("id", it) }
        put("person_id", d.personId)
        put("kind", d.kind.key)
        put("amount", d.amount)
        put("occurred_at", d.occurredAt.toStorage())
        putNullable("note", d.note)
        putNullable("transaction_id", d.transactionId)
        put("created_at", d.createdAt.toStorage())
        put("updated_at", d.updatedAt.toStorage())
    }

    fun toDebt(c: Cursor) = DebtEntry(
        id = c.long("id"),
        personId = c.long("person_id"),
        // The table only takes the four kinds (a CHECK), so an unknown one is a database no build of this app wrote.
        kind = DebtKind.of(c.string("kind")) ?: error("Unknown debt kind ${c.string("kind")}"),
        amount = c.long("amount"),
        occurredAt = c.long("occurred_at").toLocalDateTime(),
        note = c.stringOrNull("note"),
        transactionId = c.longOrNull("transaction_id"),
        createdAt = c.long("created_at").toLocalDateTime(),
        updatedAt = c.long("updated_at").toLocalDateTime(),
    )

    fun toBudget(c: Cursor) = Budget(
        id = c.long("id"),
        categoryId = c.longOrNull("category_id"),
        amount = c.longOrNull("amount"),
        effectiveMonth = MonthKey.fromInt(c.int("effective_month")),
    )

    fun recurring(r: RecurringRule) = ContentValues().apply {
        r.id?.let { put("id", it) }
        put("type", r.type.key)
        put("amount", r.amount)
        put("account_id", r.accountId)
        putNullable("to_account_id", r.toAccountId)
        putNullable("category_id", r.categoryId)
        putNullable("payee", r.payee)
        putNullable("note", r.note)
        put("frequency", r.frequency.key)
        put("interval", r.interval)
        put("start_date", r.startDate.toStorage())
        putNullable("end_date", r.endDate?.toStorage())
        put("next_date", r.nextDate.toStorage())
        put("active", if (r.active) 1 else 0)
        put("created_at", r.createdAt.toStorage())
        put("updated_at", r.updatedAt.toStorage())
        putNullable("person_id", r.personId)
    }

    fun toRecurring(c: Cursor) = RecurringRule(
        id = c.long("id"),
        type = checkNotNull(TransactionType.fromKey(c.string("type"))),
        amount = c.long("amount"),
        accountId = c.long("account_id"),
        toAccountId = c.longOrNull("to_account_id"),
        categoryId = c.longOrNull("category_id"),
        payee = c.stringOrNull("payee"),
        note = c.stringOrNull("note"),
        frequency = checkNotNull(RecurrenceFrequency.fromKey(c.string("frequency"))),
        interval = c.int("interval"),
        startDate = c.long("start_date").toLocalDateTime(),
        endDate = c.longOrNull("end_date")?.toLocalDateTime(),
        nextDate = c.long("next_date").toLocalDateTime(),
        active = c.int("active") == 1,
        createdAt = c.long("created_at").toLocalDateTime(),
        updatedAt = c.long("updated_at").toLocalDateTime(),
        personId = c.longOrNull("person_id"),
    )
}
