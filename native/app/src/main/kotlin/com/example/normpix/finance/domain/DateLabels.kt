package com.example.normpix.finance.domain

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/*
 * Pure finance text labels for dates, times, transaction types, and recurrence schedules.
 * Kept in `finance/domain` so non-UI layers (`finance/share`, `finance/statement`, notifications)
 * never need to import `finance/ui`.
 */

val TransactionType.label: String
    get() = when (this) {
        TransactionType.Expense -> "Expense"
        TransactionType.Income -> "Income"
        TransactionType.Transfer -> "Transfer"
    }

private fun fmt(pattern: String) = DateTimeFormatter.ofPattern(pattern, Locale.getDefault())

/** Group header for a day in the transaction timeline. */
fun dayHeading(day: LocalDateTime, now: LocalDateTime = LocalDateTime.now()): String {
    val today = startOfDay(now).toLocalDate()
    val target = startOfDay(day).toLocalDate()
    val diff = ChronoUnit.DAYS.between(target, today)
    return when {
        diff == 0L -> "Today"
        diff == 1L -> "Yesterday"
        diff == -1L -> "Tomorrow"
        diff in 2..6 -> fmt("EEEE").format(day)
        target.year == today.year -> fmt("EEE, d MMM").format(day)
        else -> fmt("EEE, d MMM yyyy").format(day)
    }
}

/** "12 Sep" (or "12 Sep 2025" outside the current year). */
fun shortDate(day: LocalDateTime, now: LocalDateTime = LocalDateTime.now()): String =
    if (day.year == now.year) fmt("d MMM").format(day) else fmt("d MMM yyyy").format(day)

/** "12 Sep, 6:30 PM" or "12 Sep, 18:30". */
fun dateTimeLabel(moment: LocalDateTime, is24Hour: Boolean): String =
    "${shortDate(moment)}, ${timeLabel(moment, is24Hour)}"

fun timeLabel(moment: LocalDateTime, is24Hour: Boolean): String =
    fmt(if (is24Hour) "HH:mm" else "h:mm a").format(moment)

/** "September" for the current year, "September 2025" otherwise. */
fun monthLabel(month: MonthKey, now: LocalDateTime = LocalDateTime.now()): String =
    if (month.year == now.year) fmt("MMMM").format(month.start) else fmt("MMMM yyyy").format(month.start)

fun monthLabelFull(month: MonthKey): String = fmt("MMMM yyyy").format(month.start)

fun monthShort(month: MonthKey): String = fmt("MMM").format(month.start)

val RecurrenceFrequency.label: String
    get() = when (this) {
        RecurrenceFrequency.Daily -> "Daily"
        RecurrenceFrequency.Weekly -> "Weekly"
        RecurrenceFrequency.Monthly -> "Monthly"
        RecurrenceFrequency.Yearly -> "Yearly"
    }

/** "day" / "days", etc. */
fun RecurrenceFrequency.unit(count: Int): String {
    val singular = when (this) {
        RecurrenceFrequency.Daily -> "day"
        RecurrenceFrequency.Weekly -> "week"
        RecurrenceFrequency.Monthly -> "month"
        RecurrenceFrequency.Yearly -> "year"
    }
    return if (count == 1) singular else "${singular}s"
}

/** "Monthly", or "Every 2 weeks". */
fun scheduleLabel(frequency: RecurrenceFrequency, interval: Int): String =
    if (interval <= 1) frequency.label else "Every $interval ${frequency.unit(interval)}"
