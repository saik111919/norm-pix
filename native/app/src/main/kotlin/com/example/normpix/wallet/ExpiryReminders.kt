package com.example.normpix.wallet

import com.example.normpix.reminders.Reminder
import com.example.normpix.reminders.ReminderCategory
import com.example.normpix.reminders.RepeatRule
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val EXPIRY_REMINDER_TIME: LocalTime = LocalTime.of(9, 0)
private val EXPIRY_DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

/**
 * Builds a one-time reminder to renew a card, pass or document expiring on [expiry], scheduled at 09:00 [leadDays]
 * before [expiry]. When that target date is today or earlier, it clamps to `minOf(expiry, today + 1 day)` at 09:00 —
 * or `now + 1 hour` if [expiry] is today or already in the past. Never includes sensitive card or ID numbers.
 */
fun expiryReminderFor(
    title: String,
    kindLabel: String,
    expiry: LocalDate,
    leadDays: Long,
    now: LocalDateTime = LocalDateTime.now(),
): Reminder {
    val today = now.toLocalDate()
    val safeLead = leadDays.coerceAtLeast(0L)
    val targetDate = expiry.minusDays(safeLead)
    val dueAt = when {
        targetDate.isAfter(today) -> LocalDateTime.of(targetDate, EXPIRY_REMINDER_TIME)
        expiry.isAfter(today) -> LocalDateTime.of(minOf(expiry, today.plusDays(1)), EXPIRY_REMINDER_TIME)
        else -> now.plusHours(1)
    }
    val cleanTitle = title.trim().ifEmpty { kindLabel.trim().ifEmpty { "Card" } }
    val cleanKind = kindLabel.trim().ifEmpty { "Card" }
    return Reminder(
        title = "Renew $cleanTitle",
        notes = "$cleanKind expires on ${expiry.format(EXPIRY_DATE_FORMAT)}",
        category = ReminderCategory.Cards,
        dueAt = dueAt,
        repeatRule = RepeatRule.Once,
        createdAt = now,
        updatedAt = now,
    )
}
