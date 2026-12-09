package com.example.normpix.reminders

import com.example.normpix.finance.domain.Account
import com.example.normpix.finance.domain.AccountKind
import com.example.normpix.finance.domain.FinanceTransaction
import com.example.normpix.finance.domain.RecurrenceFrequency
import com.example.normpix.finance.domain.RecurringRule
import com.example.normpix.finance.domain.TransactionType
import com.example.normpix.finance.domain.nextOnDay
import java.time.LocalDateTime
import java.time.LocalTime

/*
 * A reminder that starts out knowing what it is about. Asking to be reminded of an expense, a repeating payment or an account
 * opens the ordinary reminder form already filled in - a title, a category, a time and, for a repeating payment, the same
 * rhythm - with the attachment made. Nothing is saved until the form is: this only supplies the starting point.
 */
object ReminderDrafts {
    /** When nothing in the thing itself says when: the next morning, a time people notice a reminder at. */
    fun tomorrowMorning(now: LocalDateTime): LocalDateTime = LocalDateTime.of(now.toLocalDate().plusDays(1), LocalTime.of(9, 0))

    /**
     * About a recorded [transaction]. [name] is what to call it ("Netflix", "Groceries") and [summary] the line that says what
     * it was ("Expense of ₹649 on 12 Oct from HDFC Savings"). One dated in the future (a bill entered ahead of time) is due
     * that day; one already past is something to follow up, so it is due tomorrow morning.
     */
    fun aboutTransaction(transaction: FinanceTransaction, name: String, summary: String, now: LocalDateTime): Reminder = Reminder(
        title = name,
        notes = summary,
        category = when (transaction.type) {
            TransactionType.Expense -> ReminderCategory.Expenses
            TransactionType.Income -> ReminderCategory.Income
            TransactionType.Transfer -> ReminderCategory.Accounts
        },
        dueAt = morningIfDateOnly(transaction.occurredAt).takeIf { it.isAfter(now) } ?: tomorrowMorning(now),
        repeatRule = RepeatRule.Once,
        link = transaction.id?.let(ReminderLink::transaction),
        createdAt = now,
        updatedAt = now,
    )

    /**
     * About a repeating payment: due when its next occurrence is, and repeating the way it does when a reminder can say so
     * (every day, every week, every month, or every N days), so one reminder keeps pace with the payment - and stops where it
     * does, when the payment has an end date of its own (never earlier than the first reminder).
     */
    fun aboutRecurring(rule: RecurringRule, name: String, summary: String, now: LocalDateTime): Reminder {
        val dueAt = morningIfDateOnly(rule.nextDate).takeIf { it.isAfter(now) } ?: tomorrowMorning(now)
        return Reminder(
            title = name,
            notes = summary,
            category = categoryFor(rule.type),
            dueAt = dueAt,
            repeatRule = reminderRepeatFor(rule).endingWithPayment(rule, dueAt),
            link = rule.id?.let(ReminderLink::recurring),
            createdAt = now,
            updatedAt = now,
        )
    }

    /** The category a repeating payment of [type]'s reminder starts in: a payment to make, money coming in, or a move between accounts. */
    fun categoryFor(type: TransactionType): ReminderCategory = when (type) {
        TransactionType.Expense -> ReminderCategory.Payments
        TransactionType.Income -> ReminderCategory.Income
        TransactionType.Transfer -> ReminderCategory.Accounts
    }

    /**
     * A repeating payment falls on a day, stored as that day's midnight when no time was chosen; a reminder set for midnight would
     * ring while its owner sleeps (or be held back by a bedtime mode) and so go unseen. A date with no time of its own is
     * reminded at nine in the morning, as the other reminders that start from a day are; one with a time keeps it.
     */
    fun morningIfDateOnly(moment: LocalDateTime): LocalDateTime =
        if (moment.toLocalTime() == LocalTime.MIDNIGHT) LocalDateTime.of(moment.toLocalDate(), LocalTime.of(9, 0)) else moment

    /** This rhythm, ending on the last day of [rule]'s payments if it has one; a rhythm that does not repeat has no end. */
    private fun RepeatRule.endingWithPayment(rule: RecurringRule, first: LocalDateTime): RepeatRule {
        val last = rule.endDate?.toLocalDate() ?: return this
        if (!repeats) return this
        return copy(endDate = if (last.isBefore(first.toLocalDate())) first.toLocalDate() else last)
    }

    /**
     * About an account: a card with something owed - or one with a due day - is a bill to pay; any other is just remembered by
     * name. A card with a due day is reminded on it every month, from the next one at nine in the morning; the rest start
     * tomorrow morning and do not repeat.
     */
    fun aboutAccount(account: Account, owed: Long, summary: String?, now: LocalDateTime): Reminder {
        val dueDay = account.dueDay?.takeIf { account.kind == AccountKind.Card }
        val isBill = account.kind == AccountKind.Card && (owed > 0 || dueDay != null)
        return Reminder(
            title = if (isBill) "Pay ${account.name} bill" else account.name,
            notes = summary,
            category = if (account.kind == AccountKind.Card) ReminderCategory.Payments else ReminderCategory.Accounts,
            dueAt = if (dueDay != null) nextMorningOnDay(dueDay, now) else tomorrowMorning(now),
            repeatRule = if (dueDay != null) RepeatRule(RepeatKind.Monthly, dayOfMonth = dueDay) else RepeatRule.Once,
            link = account.id?.let(ReminderLink::account),
            createdAt = now,
            updatedAt = now,
        )
    }

    /** Nine in the morning on the next [day] of the month that is still ahead of [now] (today's, if it has not yet struck). */
    fun nextMorningOnDay(day: Int, now: LocalDateTime): LocalDateTime {
        val today = LocalDateTime.of(nextOnDay(day, now.toLocalDate()), LocalTime.of(9, 0))
        return if (today.isAfter(now)) today else LocalDateTime.of(nextOnDay(day, now.toLocalDate().plusDays(1)), LocalTime.of(9, 0))
    }

    /**
     * The reminder rhythm that matches [rule]'s: a reminder repeats daily, weekly on a day, monthly on a day, every N days or
     * every N months ("every 2 months", "every year") - so one reminder keeps pace with any repeating payment.
     */
    fun reminderRepeatFor(rule: RecurringRule): RepeatRule {
        val anchor = rule.nextDate
        // A payment on the 31st (or the 30th, or 29 February) falls on the last day of a shorter month: its next date then says the
        // 28th, but the payment is on the 31st again the month after (it keeps to its first day). The reminder keeps that day too,
        // or it would stay on the 28th for good, apart from the payment.
        val dayOfMonth = if (
            anchor.dayOfMonth == anchor.toLocalDate().lengthOfMonth() && rule.startDate.dayOfMonth > anchor.dayOfMonth
        ) {
            rule.startDate.dayOfMonth
        } else {
            anchor.dayOfMonth
        }
        return when (rule.frequency) {
            RecurrenceFrequency.Daily -> if (rule.interval == 1) RepeatRule(RepeatKind.Daily) else RepeatRule(RepeatKind.Custom, intervalDays = rule.interval)
            RecurrenceFrequency.Weekly -> if (rule.interval == 1) {
                RepeatRule(RepeatKind.Weekly, weekdays = setOf(anchor.dayOfWeek.value))
            } else {
                RepeatRule(RepeatKind.Custom, intervalDays = rule.interval * 7)
            }
            RecurrenceFrequency.Monthly -> if (rule.interval == 1) {
                RepeatRule(RepeatKind.Monthly, dayOfMonth = dayOfMonth)
            } else {
                RepeatRule(RepeatKind.Months, dayOfMonth = dayOfMonth, intervalMonths = rule.interval)
            }
            // A yearly payment (an insurance premium) is a reminder every 12 months, not one that is never repeated.
            RecurrenceFrequency.Yearly -> RepeatRule(RepeatKind.Months, dayOfMonth = dayOfMonth, intervalMonths = 12 * rule.interval)
        }
    }
}
