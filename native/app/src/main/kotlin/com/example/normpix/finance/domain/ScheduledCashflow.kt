package com.example.normpix.finance.domain

import java.time.LocalDate

/**
 * Pure shared helpers used by both [buildForecast] and [billsMonth] so spendable-account classification, billed credit cards,
 * active rule expansion, and card-bill netting stay aligned without erasing each screen's intentional differences.
 */
object ScheduledCashflow {
    private val SPENDABLE_KINDS = setOf(AccountKind.Cash, AccountKind.Bank, AccountKind.Wallet, AccountKind.Other)

    /** Active spendable accounts: cash, bank, wallet, or other — non-archived, non-owed opening balance, and not a loan. */
    fun spendableAccountIds(accounts: List<Account>): Set<Long> =
        accounts
            .filter { it.id != null && !it.archived && it.kind in SPENDABLE_KINDS && it.openingBalance >= 0L && !it.isLoan }
            .mapNotNull { it.id }
            .toSet()

    /** Active credit cards with a due day configured (spending and EMIs on them land on their statement bill). */
    fun billedCardIds(accounts: List<Account>): Set<Long> =
        accounts
            .filter { it.kind == AccountKind.Card && !it.archived && it.dueDay != null && it.id != null }
            .mapNotNull { it.id }
            .toSet()

    /** Active credit cards without a due day (charges hit cashflow directly on their date). */
    fun unbilledCardIds(accounts: List<Account>, billed: Set<Long>): Set<Long> =
        accounts
            .filter { it.kind == AccountKind.Card && !it.archived && it.id != null && it.id !in billed }
            .mapNotNull { it.id }
            .toSet()

    /** Expands active, unfinished [rules] through [last], optionally clamping past-due occurrences to [today]. */
    fun expandActiveRules(
        rules: List<RecurringRule>,
        today: LocalDate,
        last: LocalDate,
        clampPastToToday: Boolean,
    ): List<Pair<LocalDate, RecurringRule>> = buildList {
        for (rule in rules) {
            if (!rule.active || rule.isFinished) continue
            for (occurrence in occurrencesUntil(rule, last)) {
                val raw = occurrence.toLocalDate()
                val date = if (clampPastToToday && raw.isBefore(today)) today else raw
                add(date to rule)
            }
        }
    }

    /** Remaining unpaid portion of [billAmount] after applying [payments] dated on or before [by], minus already [applied] credit. */
    fun netCardBillAmount(billAmount: Long, by: LocalDate, payments: List<Pair<LocalDate, Long>>, applied: Long = 0L): Pair<Long, Long> {
        val available = (payments.filter { !it.first.isAfter(by) }.sumOf { it.second } - applied).coerceAtLeast(0L)
        val paid = minOf(billAmount, available)
        return (billAmount - paid).coerceAtLeast(0L) to (applied + paid)
    }
}
