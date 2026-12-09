package com.example.normpix.screens

import com.example.normpix.finance.domain.RecurrenceFrequency
import com.example.normpix.finance.domain.RecurringRule
import com.example.normpix.finance.domain.TransactionType
import com.example.normpix.reminders.Reminder
import com.example.normpix.reminders.ReminderCategory
import com.example.normpix.reminders.ReminderLink
import com.example.normpix.reminders.ReminderStatus
import com.example.normpix.reminders.RepeatKind
import com.example.normpix.reminders.RepeatRule
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Home's "Next 7 days": a repeating payment and the reminder made about it are one thing, so they are one row ("Rent · Recurring ·
 * With reminder"), not the same payment twice. A reminder of its own, or one about another day, keeps its row.
 */
class HomeComingUpTest {
    private val now = LocalDateTime.of(2026, 12, 9, 10, 0)

    private fun rule(id: Long, next: LocalDateTime) = RecurringRule(
        id = id,
        type = TransactionType.Expense,
        amount = 15_000_00,
        accountId = 1,
        payee = "Rent",
        frequency = RecurrenceFrequency.Monthly,
        startDate = next,
        nextDate = next,
        createdAt = now,
        updatedAt = now,
    )

    private fun reminder(
        id: Long,
        due: LocalDateTime,
        link: ReminderLink? = null,
        snoozedUntil: LocalDateTime? = null,
    ) = Reminder(
        id = id,
        title = "Rent",
        category = ReminderCategory.Payments,
        dueAt = due,
        repeatRule = RepeatRule(RepeatKind.Monthly, dayOfMonth = due.dayOfMonth),
        status = if (snoozedUntil != null) ReminderStatus.Snoozed else ReminderStatus.Active,
        snoozedUntil = snoozedUntil,
        link = link,
        createdAt = now,
        updatedAt = now,
    )

    private val rentDay = LocalDateTime.of(2026, 12, 12, 0, 0)
    private val rent = rule(7, rentDay)

    @Test
    fun aPaymentAndItsOwnReminderOnTheSameDayAreOneRow() {
        val about = reminder(70, LocalDateTime.of(2026, 12, 12, 9, 0), ReminderLink.recurring(7))
        val rows = comingUpRows(listOf(rentDay to rent), listOf(about))
        assertEquals(emptyList(), rows.reminders, "folded into the payment's row")
        assertEquals(setOf(7L to LocalDate.of(2026, 12, 12)), rows.reminded, "which says it has a reminder")
    }

    @Test
    fun aReminderOfItsOwnKeepsItsRow() {
        val own = reminder(71, LocalDateTime.of(2026, 12, 12, 9, 0))
        val rows = comingUpRows(listOf(rentDay to rent), listOf(own))
        assertEquals(listOf(own), rows.reminders)
        assertEquals(emptySet(), rows.reminded)
    }

    @Test
    fun aLinkedReminderOnAnotherDayKeepsItsRow() {
        // Snoozed to the day after: it is not the payment's day any more, so it is a thing of its own to see.
        val snoozed = reminder(
            70,
            LocalDateTime.of(2026, 12, 12, 9, 0),
            ReminderLink.recurring(7),
            snoozedUntil = LocalDateTime.of(2026, 12, 13, 9, 0),
        )
        val rows = comingUpRows(listOf(rentDay to rent), listOf(snoozed))
        assertEquals(listOf(snoozed), rows.reminders)
        assertEquals(emptySet(), rows.reminded)
    }

    @Test
    fun aReminderAboutAnotherPaymentIsNotFoldedIntoThisOne() {
        val other = reminder(72, LocalDateTime.of(2026, 12, 12, 9, 0), ReminderLink.recurring(8))
        val rows = comingUpRows(listOf(rentDay to rent), listOf(other))
        assertEquals(listOf(other), rows.reminders)
    }

    @Test
    fun aPaymentDueTwiceInTheWeekFoldsEachDaysReminder() {
        // A weekly payment shows on each of its days; its one reminder is folded into the day it is due on, and only that one.
        val first = LocalDateTime.of(2026, 12, 10, 0, 0)
        val second = LocalDateTime.of(2026, 12, 17, 0, 0)
        val weekly = rule(9, first)
        val about = reminder(90, LocalDateTime.of(2026, 12, 10, 9, 0), ReminderLink.recurring(9))
        val rows = comingUpRows(listOf(first to weekly, second to weekly), listOf(about))
        assertEquals(emptyList(), rows.reminders)
        assertEquals(setOf(9L to LocalDate.of(2026, 12, 10)), rows.reminded)
    }
}
