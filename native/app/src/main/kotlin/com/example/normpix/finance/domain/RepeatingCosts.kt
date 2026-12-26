package com.example.normpix.finance.domain

import java.time.LocalDate

/*
 * What the payments that repeat cost (2026-11-14): every repeating expense as a cost per month and per year, so a subscription that
 * is "only 199" reads as what it adds up to. Pure and exact: integer minor units, no floating point.
 *
 * Only an expense is a cost. A transfer (a credit card's bill paid from the bank, a SIP into savings) moves money and is not spent
 * (the money rules), and an income is not a cost, so neither is counted - the same line the Recurring page's "Next 30 days"
 * draws. A payment that is paused is listed, so it can be resumed, but costs nothing while it is; one that has ended is gone.
 */

/** How many times a year a payment on [frequency] happens when it repeats every one [frequency] (every 2 months = half of 12). */
private fun timesAYear(frequency: RecurrenceFrequency): Long = when (frequency) {
    RecurrenceFrequency.Daily -> 365L
    RecurrenceFrequency.Weekly -> 52L
    RecurrenceFrequency.Monthly -> 12L
    RecurrenceFrequency.Yearly -> 1L
}

/** [numerator] over [denominator] rounded to the nearest whole unit, a half going up; both positive. */
private fun roundedDivide(numerator: Long, denominator: Long): Long = (2 * numerator + denominator) / (2 * denominator)

/**
 * What a payment of [amount] repeating every [interval] [frequency]s costs in a year: daily x 365, weekly x 52, monthly x 12,
 * yearly x 1, each divided by the interval, rounded to the nearest minor unit (a half up).
 */
fun costPerYear(amount: Long, frequency: RecurrenceFrequency, interval: Int): Long =
    roundedDivide(amount * timesAYear(frequency), interval.coerceAtLeast(1).toLong())

/** A year's cost spread over twelve months, rounded to the nearest minor unit (a half up). */
fun costPerMonth(perYear: Long): Long = roundedDivide(perYear, 12L)

/** One repeating expense and what it costs. */
data class RepeatingCost(val rule: RecurringRule, val perYear: Long, val perMonth: Long)

/**
 * The repeating expenses, costliest first. [active] are the ones being recorded and make up the totals; [paused] are listed after
 * them (so they can be resumed) and cost nothing while they are. [perYear] is the sum of the active ones' years and [perMonth] that
 * year over twelve - not the sum of each month, so a month times twelve is the year to the nearest minor unit.
 */
data class RepeatingCosts(
    val active: List<RepeatingCost>,
    val paused: List<RepeatingCost>,
    val perMonth: Long,
    val perYear: Long,
)

/** What each of [rules] costs, and the totals. Income and transfers are left out, and so are rules that have ended. */
fun repeatingCosts(rules: List<RecurringRule>): RepeatingCosts {
    val costs = rules
        .filter { it.type == TransactionType.Expense && !it.isFinished }
        .map { rule ->
            val year = costPerYear(rule.amount, rule.frequency, rule.interval)
            RepeatingCost(rule, perYear = year, perMonth = costPerMonth(year))
        }
        .sortedWith(compareByDescending<RepeatingCost> { it.perYear }.thenBy { it.rule.id ?: Long.MAX_VALUE })
    val active = costs.filter { it.rule.active }
    val year = active.sumOf { it.perYear }
    return RepeatingCosts(
        active = active,
        paused = costs.filter { !it.rule.active },
        perMonth = costPerMonth(year),
        perYear = year,
    )
}

/** One repeating loan or EMI repayment rule and what it commits each month and over the next 12 months. */
data class EmiCommitment(
    val rule: RecurringRule,
    val loan: Account,
    /** Next monthly outflow (base EMI plus estimated interest tax/GST when applicable). */
    val perMonth: Long,
    /** Total commitment over the next 12 months (capped at remaining instalments, including declining interest tax). */
    val perYear: Long,
    /** Estimated instalments remaining until payoff, or null when the EMI does not amortize the balance. */
    val remainingMonths: Int?,
    /** Estimated tax (e.g. GST on interest) included in [perMonth]; 0 when the loan carries no interest tax. */
    val estimatedTax: Long = 0L,
)

/**
 * Repeating loan and EMI commitments, kept separate from everyday repeating expenses ([RepeatingCosts]).
 * [perMonth] is the sum of active monthly EMI payments and [perYear] is the sum of active next-12-month commitments.
 */
data class EmiCommitments(
    val active: List<EmiCommitment>,
    val paused: List<EmiCommitment>,
    val perMonth: Long,
    val perYear: Long,
) {
    val isEmpty: Boolean get() = active.isEmpty() && paused.isEmpty()
}

/**
 * Repeating loan and EMI commitments from [rules] targeting active loans or child EMI sub-loans in [accounts].
 * Paid-off loans (outstanding <= 0) and finished rules are excluded. Each active EMI's next-12-month commitment sums up to
 * `minOf(remainingMonths, 12)` scheduled instalments (including estimated interest tax/GST when `taxBp > 0`).
 */
fun emiCommitments(
    rules: List<RecurringRule>,
    accounts: List<Account>,
    balances: Map<Long, Long>,
    today: LocalDate,
): EmiCommitments {
    val byId = accounts.associateBy { it.id }
    val items = rules.mapNotNull { rule ->
        if (rule.isFinished || rule.type != TransactionType.Transfer) return@mapNotNull null
        val loanId = rule.toAccountId ?: return@mapNotNull null
        val loan = byId[loanId] ?: return@mapNotNull null
        val terms = loan.loan ?: return@mapNotNull null
        if (loan.archived) return@mapNotNull null
        val rawBalance = balances[loanId] ?: loan.openingBalance
        val outstanding = (-rawBalance).coerceAtLeast(0L)
        if (outstanding <= 0L) return@mapNotNull null

        val nextDay = rule.nextDate.toLocalDate()
        val startDay = if (nextDay.isAfter(today)) nextDay else today
        val schedule = loanSchedule(outstanding, terms.rateBp, rule.amount, taxBp = terms.taxBp) { index ->
            startDay.plusMonths(index.toLong())
        }
        val perMonth: Long
        val perYear: Long
        val remainingMonths: Int?
        val estimatedTax: Long
        if (schedule != null && schedule.isNotEmpty()) {
            val next = schedule.first()
            perMonth = next.payment
            perYear = schedule.take(12).sumOf { it.payment }
            remainingMonths = schedule.size
            estimatedTax = next.tax
        } else {
            val split = emiSplit(outstanding, terms.rateBp, rule.amount, terms.taxBp)
            estimatedTax = if (terms.taxBp > 0) split?.tax ?: 0L else 0L
            perMonth = rule.amount + estimatedTax
            perYear = perMonth * 12L
            remainingMonths = null
        }
        EmiCommitment(
            rule = rule,
            loan = loan,
            perMonth = perMonth,
            perYear = perYear,
            remainingMonths = remainingMonths,
            estimatedTax = estimatedTax,
        )
    }.sortedWith(
        compareByDescending<EmiCommitment> { it.perMonth }
            .thenByDescending { it.perYear }
            .thenBy { it.rule.id ?: Long.MAX_VALUE },
    )
    val active = items.filter { it.rule.active }
    return EmiCommitments(
        active = active,
        paused = items.filter { !it.rule.active },
        perMonth = active.sumOf { it.perMonth },
        perYear = active.sumOf { it.perYear },
    )
}
