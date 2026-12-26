package com.example.normpix.finance.data

import android.content.ContentValues
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.normpix.finance.domain.Account
import com.example.normpix.finance.domain.AccountKind
import com.example.normpix.finance.domain.Category
import com.example.normpix.finance.domain.CategoryTotal
import com.example.normpix.finance.domain.CategoryType
import com.example.normpix.finance.domain.DailyTotal
import com.example.normpix.finance.domain.DateRange
import com.example.normpix.finance.domain.FinanceConflictException
import com.example.normpix.finance.domain.FinanceTransaction
import com.example.normpix.finance.domain.FinanceValidationException
import com.example.normpix.finance.domain.LoanTerms
import com.example.normpix.finance.domain.MonthKey
import com.example.normpix.finance.domain.PersonTotal
import com.example.normpix.finance.domain.RecurringRule
import com.example.normpix.finance.domain.TransactionType
import com.example.normpix.finance.domain.emiInterestCategoryOrFallback
import com.example.normpix.finance.domain.emiRule
import com.example.normpix.finance.domain.fault
import com.example.normpix.finance.domain.firstAutoEmiIndex
import com.example.normpix.finance.domain.loanOutlook
import com.example.normpix.storage.insertOrThrow
import com.example.normpix.storage.query
import com.example.normpix.storage.rawQuery
import com.example.normpix.storage.update
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Request to create a bulk-purchase or credit-card EMI under a funding account (DB v19).
 *
 * Modelled as a hidden child sub-loan (`kind = 'loan'`, `loan_parent_account_id = fundingAccountId`, `loan_tax_bp = taxBp`,
 * `loan_category_id = categoryId`) paired with the standard monthly `Transfer` [RecurringRule].
 */
data class PurchaseEmiRequest(
    val title: String,
    val fundingAccountId: Long,
    val categoryId: Long,
    val purchaseAmount: Long,
    val downPayment: Long = 0L,
    val downPaymentAccountId: Long? = null,
    val upfrontDiscount: Long = 0L,
    val rateBp: Int,
    val tenureMonths: Int,
    val emi: Long,
    val taxBp: Int = 0,
    val processingFee: Long = 0L,
    val processingFeeTax: Long = 0L,
    val occurredAt: LocalDateTime,
    val firstEmiDate: LocalDate,
    val payee: String? = null,
    val note: String? = null,
    val personId: Long? = null,
    val tagIds: Set<Long> = emptySet(),
    val picture: String? = null,
    val autoRecord: Boolean = true,
    /** When set, converts this existing expense (or its entire split group) to an EMI instead of inserting a new purchase. */
    val convertTransactionId: Long? = null,
    /**
     * For new purchases: when true (credit-card EMIs), records the swipe on the parent card and offsets it via a conversion transfer
     * from the child sub-loan; when false (bank-funded merchant EMIs with no Day-0 bank debit), records the purchase directly on the
     * child sub-loan so the bank balance stays untouched until EMI #1.
     */
    val recordInitialDebitOnParent: Boolean = true,
)

/** What [FinanceRepository.createPurchaseEmi] created inside its single SQL transaction. */
data class PurchaseEmiResult(
    val subLoan: Account,
    val purchaseTransaction: FinanceTransaction,
    val emiRule: RecurringRule?,
)

/**
 * Request to close a loan or bulk-purchase EMI early in one SQL transaction: stops any active auto-EMI rule and posts the closing
 * principal transfer plus optional accrued interest, tax (GST), and foreclosure fee expenses.
 */
data class ForecloseLoanRequest(
    val loanId: Long,
    val fromAccountId: Long,
    val at: LocalDateTime,
    val principal: Long,
    val accruedInterest: Long = 0L,
    val tax: Long = 0L,
    val foreclosureFee: Long = 0L,
    val interestCategoryId: Long? = null,
    val feeCategoryId: Long? = null,
)

// --------------------------------------------------------------- Cash-Basis spending SQL helpers

/** Fast presence check so ledgers without bulk-purchase EMIs pay near-zero overhead on spending queries. */
internal fun SupportSQLiteDatabase.hasFinancedEmis(): Boolean =
    (rawQuery("SELECT 1 FROM ${FinanceDatabase.ACCOUNTS} WHERE loan_parent_account_id IS NOT NULL LIMIT 1", null).use { it.moveToFirst() }) ||
        (rawQuery("SELECT 1 FROM ${FinanceDatabase.TRANSACTIONS} WHERE financed_by_account_id IS NOT NULL LIMIT 1", null).use { it.moveToFirst() })

internal fun SupportSQLiteDatabase.subLoanFallbackCategoryId(): Long? =
    emiInterestCategoryOrFallback(
        query(FinanceDatabase.CATEGORIES, null, null, null, null, null, "id ASC").map(FinanceRows::toCategory),
    )?.id

internal fun SupportSQLiteDatabase.feesCategoryOrFallback(fallback: Long?): Long? {
    val all = query(FinanceDatabase.CATEGORIES, null, null, null, null, null, "id ASC").map(FinanceRows::toCategory)
    return all.firstOrNull {
        it.type == CategoryType.Expense && !it.archived && it.name.trim().equals("Fees & charges", ignoreCase = true)
    }?.id ?: emiInterestCategoryOrFallback(all)?.id ?: fallback
}

/**
 * Principal transfers onto child EMI sub-loans matching [query], used by Cash-Basis [FinanceRepository.summaryFor].
 * Returns `(totalAmount, rowCount)`.
 */
internal fun SupportSQLiteDatabase.readSubLoanPrincipalSummary(query: TransactionQuery): Pair<Long, Int> {
    if (query.types.isNotEmpty() && TransactionType.Expense !in query.types) return 0L to 0
    val clauses = mutableListOf(
        "t.type = 'transfer'",
        "sub.loan_parent_account_id IS NOT NULL",
    )
    val args = mutableListOf<String>()
    query.range?.let { range ->
        clauses += "t.occurred_at >= ${range.start.toStorage()} AND t.occurred_at < ${range.end.toStorage()}"
    }
    query.before?.let { clauses += "t.occurred_at < ${it.toStorage()}" }
    query.notBefore?.let { clauses += "t.occurred_at >= ${it.toStorage()}" }
    if (query.accountIds.isNotEmpty()) {
        val ids = query.accountIds.joinToString(",")
        clauses += "(t.account_id IN ($ids) OR t.to_account_id IN ($ids))"
    }
    if (query.categoryIds.isNotEmpty()) {
        val ids = query.categoryIds.joinToString(",")
        clauses += "(sub.loan_category_id IN ($ids) OR sc.parent_id IN ($ids))"
    }
    if (query.personIds.isNotEmpty()) {
        val ids = query.personIds.joinToString(",")
        clauses += "EXISTS (SELECT 1 FROM ${FinanceDatabase.TRANSACTIONS} f " +
            "WHERE f.financed_by_account_id = sub.id AND f.person_id IN ($ids))"
    }
    if (query.tagIds.isNotEmpty()) {
        val ids = query.tagIds.joinToString(",")
        clauses += "EXISTS (SELECT 1 FROM ${FinanceDatabase.TRANSACTIONS} f " +
            "JOIN ${FinanceDatabase.TRANSACTION_TAGS} tt ON tt.transaction_id = f.id " +
            "WHERE f.financed_by_account_id = sub.id AND tt.tag_id IN ($ids))"
    }
    query.minAmount?.let { clauses += "t.amount >= $it" }
    query.maxAmount?.let { clauses += "t.amount <= $it" }
    val text = query.text?.trim()
    if (!text.isNullOrEmpty()) {
        val pattern = "%" + text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
        clauses += "(t.payee LIKE ? ESCAPE '\\' OR t.note LIKE ? ESCAPE '\\' " +
            "OR sub.name LIKE ? ESCAPE '\\' OR sc.name LIKE ? ESCAPE '\\' OR a.name LIKE ? ESCAPE '\\')"
        repeat(5) { args += pattern }
    }
    val sql =
        "SELECT COALESCE(SUM(t.amount), 0) AS total, COUNT(*) AS n " +
            "FROM ${FinanceDatabase.TRANSACTIONS} t " +
            "JOIN ${FinanceDatabase.ACCOUNTS} sub ON sub.id = t.to_account_id " +
            "JOIN ${FinanceDatabase.ACCOUNTS} a ON a.id = t.account_id " +
            "LEFT JOIN ${FinanceDatabase.CATEGORIES} sc ON sc.id = sub.loan_category_id " +
            "WHERE ${clauses.joinToString(" AND ")}"
    return rawQuery(sql, args.toTypedArray()).use {
        if (it.moveToFirst()) it.getLong(0) to it.getInt(1) else 0L to 0
    }
}

/** Principal transfers onto child EMI sub-loans grouped by each sub-loan's purchase category. */
internal fun SupportSQLiteDatabase.readSubLoanPrincipalByCategory(range: DateRange): List<CategoryTotal> {
    val fallback = subLoanFallbackCategoryId()
    val categoryExpr = if (fallback != null) "COALESCE(sub.loan_category_id, $fallback)" else "sub.loan_category_id"
    val nonNullGuard = if (fallback != null) "" else " AND sub.loan_category_id IS NOT NULL"
    return rawQuery(
        "SELECT $categoryExpr AS category_id, SUM(t.amount) AS total, COUNT(*) AS n " +
            "FROM ${FinanceDatabase.TRANSACTIONS} t " +
            "JOIN ${FinanceDatabase.ACCOUNTS} sub ON sub.id = t.to_account_id " +
            "WHERE t.type = 'transfer' AND sub.loan_parent_account_id IS NOT NULL$nonNullGuard " +
            "AND t.occurred_at >= ${range.start.toStorage()} AND t.occurred_at < ${range.end.toStorage()} " +
            "GROUP BY $categoryExpr",
        null,
    ).map { CategoryTotal(categoryId = it.long("category_id"), amount = it.long("total"), count = it.int("n")) }
}

/** Principal transfers onto child EMI sub-loans grouped by calendar day. */
internal fun SupportSQLiteDatabase.readSubLoanPrincipalByDay(range: DateRange): List<DailyTotal> =
    rawQuery(
        "SELECT strftime('%Y-%m-%d', t.occurred_at / 1000, 'unixepoch') AS day, SUM(t.amount) AS total " +
            "FROM ${FinanceDatabase.TRANSACTIONS} t " +
            "JOIN ${FinanceDatabase.ACCOUNTS} sub ON sub.id = t.to_account_id " +
            "WHERE t.type = 'transfer' AND sub.loan_parent_account_id IS NOT NULL " +
            "AND t.occurred_at >= ${range.start.toStorage()} AND t.occurred_at < ${range.end.toStorage()} " +
            "GROUP BY day ORDER BY day",
        null,
    ).map { DailyTotal(day = LocalDate.parse(it.string("day")), amount = it.long("total")) }

/** Principal transfers onto child EMI sub-loans grouped by month integer (`YYYYMM`). */
internal fun SupportSQLiteDatabase.readSubLoanPrincipalByMonth(from: MonthKey, end: LocalDateTime): Map<Int, Long> =
    rawQuery(
        "SELECT CAST(strftime('%Y%m', t.occurred_at / 1000, 'unixepoch') AS INTEGER) AS month, SUM(t.amount) AS total " +
            "FROM ${FinanceDatabase.TRANSACTIONS} t " +
            "JOIN ${FinanceDatabase.ACCOUNTS} sub ON sub.id = t.to_account_id " +
            "WHERE t.type = 'transfer' AND sub.loan_parent_account_id IS NOT NULL " +
            "AND t.occurred_at >= ${from.start.toStorage()} AND t.occurred_at < ${end.toStorage()} " +
            "GROUP BY month",
        null,
    ).map { it.int("month") to it.long("total") }.toMap()

/** Principal transfers onto child EMI sub-loans grouped by `(month, categoryId)` for [FinanceRepository.budgetHistory]. */
internal fun SupportSQLiteDatabase.readSubLoanPrincipalByMonthAndCategory(
    start: MonthKey,
    end: LocalDateTime,
): List<Triple<Int, Long, Long>> {
    val fallback = subLoanFallbackCategoryId()
    val categoryExpr = if (fallback != null) "COALESCE(sub.loan_category_id, $fallback)" else "sub.loan_category_id"
    val nonNullGuard = if (fallback != null) "" else " AND sub.loan_category_id IS NOT NULL"
    return rawQuery(
        "SELECT CAST(strftime('%Y%m', t.occurred_at / 1000, 'unixepoch') AS INTEGER) AS month, " +
            "$categoryExpr AS category_id, SUM(t.amount) AS total " +
            "FROM ${FinanceDatabase.TRANSACTIONS} t " +
            "JOIN ${FinanceDatabase.ACCOUNTS} sub ON sub.id = t.to_account_id " +
            "WHERE t.type = 'transfer' AND sub.loan_parent_account_id IS NOT NULL$nonNullGuard " +
            "AND t.occurred_at >= ${start.start.toStorage()} AND t.occurred_at < ${end.toStorage()} " +
            "GROUP BY month, $categoryExpr",
        null,
    ).map { Triple(it.int("month"), it.long("category_id"), it.long("total")) }
}

/**
 * Principal transfers onto child EMI sub-loans in [windowClause] (an `AND ...` SQL fragment on `t.occurred_at`), both overall
 * and attributed to the financed purchase's person when the sub-loan's financed purchase(s) name a single person.
 */
internal fun SupportSQLiteDatabase.readSubLoanPrincipalForPeople(windowClause: String): Pair<Pair<Long, Int>, List<PersonTotal>> {
    val overall = rawQuery(
        "SELECT COALESCE(SUM(t.amount), 0), COUNT(*) " +
            "FROM ${FinanceDatabase.TRANSACTIONS} t " +
            "JOIN ${FinanceDatabase.ACCOUNTS} sub ON sub.id = t.to_account_id " +
            "WHERE t.type = 'transfer' AND sub.loan_parent_account_id IS NOT NULL$windowClause",
        null,
    ).use { if (it.moveToFirst()) it.getLong(0) to it.getInt(1) else 0L to 0 }

    val byPerson = rawQuery(
        "SELECT fp.person_id AS person_id, SUM(t.amount) AS total, COUNT(*) AS n, MAX(t.occurred_at) AS latest " +
            "FROM ${FinanceDatabase.TRANSACTIONS} t " +
            "JOIN ${FinanceDatabase.ACCOUNTS} sub ON sub.id = t.to_account_id " +
            "JOIN (SELECT financed_by_account_id AS sub_id, MIN(person_id) AS person_id " +
            "      FROM ${FinanceDatabase.TRANSACTIONS} " +
            "      WHERE financed_by_account_id IS NOT NULL AND person_id IS NOT NULL " +
            "      GROUP BY financed_by_account_id HAVING COUNT(DISTINCT person_id) = 1) fp ON fp.sub_id = sub.id " +
            "WHERE t.type = 'transfer' AND sub.loan_parent_account_id IS NOT NULL$windowClause " +
            "GROUP BY fp.person_id",
        null,
    ).map {
        PersonTotal(
            personId = it.long("person_id"),
            amount = it.long("total"),
            count = it.int("n"),
            lastAt = it.long("latest").toLocalDateTime(),
        )
    }
    return overall to byPerson
}

/**
 * Credits transferred onto [cardId] from a child EMI sub-loan during `[from, to)` whose financed purchase(s) also occurred
 * on or after [from] (i.e. inside the current unbilled cycle). These must NOT reduce last statement's `paidSince`.
 * Conversely, if a purchase from *before* [from] was converted to EMI after statement close, its conversion credit DOES reduce
 * last statement's due and is intentionally NOT returned here.
 */
internal fun SupportSQLiteDatabase.readUnbilledEmiConversionCredits(
    cardId: Long,
    from: LocalDateTime,
    to: LocalDateTime,
): Long = rawQuery(
    "SELECT COALESCE(SUM(t.amount), 0) " +
        "FROM ${FinanceDatabase.TRANSACTIONS} t " +
        "JOIN ${FinanceDatabase.ACCOUNTS} sub ON sub.id = t.account_id " +
        "WHERE t.type = 'transfer' " +
        "AND t.to_account_id = $cardId " +
        "AND sub.loan_parent_account_id IS NOT NULL " +
        "AND t.occurred_at >= ${from.toStorage()} " +
        "AND t.occurred_at < ${to.toStorage()} " +
        "AND COALESCE(" +
        "  (SELECT MIN(f.occurred_at) FROM ${FinanceDatabase.TRANSACTIONS} f WHERE f.financed_by_account_id = sub.id)," +
        "  t.occurred_at" +
        ") >= ${from.toStorage()}",
    null,
).use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else 0L }

internal fun mergeCategoryTotals(primary: List<CategoryTotal>, extra: List<CategoryTotal>): List<CategoryTotal> {
    if (extra.isEmpty()) return primary
    val merged = LinkedHashMap<Long, CategoryTotal>(primary.size + extra.size)
    for (item in primary) merged[item.categoryId] = item
    for (item in extra) {
        val cur = merged[item.categoryId]
        merged[item.categoryId] = if (cur == null) item else cur.copy(amount = cur.amount + item.amount, count = cur.count + item.count)
    }
    return merged.values.sortedByDescending { it.amount }
}

internal fun mergeDailyTotals(primary: List<DailyTotal>, extra: List<DailyTotal>): List<DailyTotal> {
    if (extra.isEmpty()) return primary
    val merged = HashMap<LocalDate, Long>(primary.size + extra.size)
    for (item in primary) merged[item.day] = (merged[item.day] ?: 0L) + item.amount
    for (item in extra) merged[item.day] = (merged[item.day] ?: 0L) + item.amount
    return merged.entries.sortedBy { it.key }.map { DailyTotal(it.key, it.value) }
}

internal fun mergePersonTotals(primary: List<PersonTotal>, extra: List<PersonTotal>): List<PersonTotal> {
    if (extra.isEmpty()) return primary
    val merged = HashMap<Long, PersonTotal>(primary.size + extra.size)
    for (item in primary) merged[item.personId] = item
    for (item in extra) {
        val cur = merged[item.personId]
        merged[item.personId] = if (cur == null) {
            item
        } else {
            cur.copy(
                amount = cur.amount + item.amount,
                count = cur.count + item.count,
                lastAt = when {
                    item.lastAt == null -> cur.lastAt
                    cur.lastAt == null -> item.lastAt
                    item.lastAt.isAfter(cur.lastAt) -> item.lastAt
                    else -> cur.lastAt
                },
            )
        }
    }
    return merged.values.sortedByDescending { it.amount }
}

internal fun joinEmiNotes(vararg parts: String?): String? =
    parts.mapNotNull { it?.trim()?.takeIf { s -> s.isNotEmpty() } }.joinToString(" · ").takeIf { it.isNotEmpty() }
