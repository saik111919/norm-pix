package com.example.normpix.reminders

import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The time a reminder last came due (`ReminderActions.latestDueAt`) - what "has it alerted?" is asked about once a repeating reminder
 * is left alone for a day or more - and the edit form's rules for what an edited reminder keeps.
 */
class ReminderCatchUpTest {
    private val day1 = LocalDateTime.of(2026, 12, 1, 9, 0)

    private fun reminder(
        due: LocalDateTime = day1,
        repeat: RepeatRule = RepeatRule(RepeatKind.Daily),
        status: ReminderStatus = ReminderStatus.Active,
        snoozedUntil: LocalDateTime? = null,
        lastFiredAt: LocalDateTime? = null,
    ) = Reminder(
        id = 1,
        title = "Water the plants",
        category = ReminderCategory.Personal,
        dueAt = due,
        repeatRule = repeat,
        status = status,
        snoozedUntil = snoozedUntil,
        createdAt = day1.minusDays(1),
        updatedAt = day1.minusDays(1),
        lastFiredAt = lastFiredAt,
    )

    @Test
    fun aRepeatingReminderLeftAloneCameDueAtEachOfItsTimesSince() {
        val daily = reminder()
        assertNull(ReminderActions.latestDueAt(daily, day1.minusMinutes(1)), "not due yet")
        assertEquals(day1, ReminderActions.latestDueAt(daily, day1), "its own time counts")
        assertEquals(day1, ReminderActions.latestDueAt(daily, day1.plusHours(5)))
        assertEquals(day1.plusDays(1), ReminderActions.latestDueAt(daily, day1.plusDays(1).plusHours(5)), "the next morning's")
        assertEquals(day1.plusDays(9), ReminderActions.latestDueAt(daily, day1.plusDays(9).plusMinutes(1)))
    }

    @Test
    fun aRepeatThatEndedStopsAtItsLastTime() {
        val ending = reminder(repeat = RepeatRule(RepeatKind.Daily, endDate = day1.toLocalDate().plusDays(2)))
        assertEquals(day1.plusDays(2), ReminderActions.latestDueAt(ending, day1.plusDays(20)))
    }

    @Test
    fun aOneTimeReminderHasOneTime_andAFinishedOneNone() {
        val once = reminder(repeat = RepeatRule.Once)
        assertEquals(day1, ReminderActions.latestDueAt(once, day1.plusDays(3)))
        assertNull(ReminderActions.latestDueAt(once.copy(status = ReminderStatus.Completed), day1.plusDays(3)))
    }

    @Test
    fun aSnoozedReminderCameDueWhenItsSnoozeRanOut_orAtALaterTimeOfItsRepeat() {
        val snoozed = reminder(status = ReminderStatus.Snoozed, snoozedUntil = day1.plusHours(1))
        assertNull(ReminderActions.latestDueAt(snoozed, day1.plusMinutes(30)), "the snooze is still waiting")
        assertEquals(day1.plusHours(1), ReminderActions.latestDueAt(snoozed, day1.plusHours(3)))
        assertEquals(day1.plusDays(1), ReminderActions.latestDueAt(snoozed, day1.plusDays(1).plusHours(3)), "the next day's time is newer")
    }

    @Test
    fun alertedIsAboutTheLatestTime_notYesterdays() {
        val rangYesterday = reminder(lastFiredAt = day1)
        assertTrue(rangYesterday.wasAlertedAt(day1.plusHours(5)))
        assertFalse(rangYesterday.wasAlertedAt(day1.plusDays(1).plusHours(5)), "today's time came while it was not heard")
        // The old check only looked at the time it is waiting on, which a reminder left alone never moves past.
        assertTrue(rangYesterday.wasAlerted())
        assertFalse(reminder().wasAlertedAt(day1.minusHours(1)), "nothing due: nothing to have alerted for")
    }

    // ------------------------------------------------------------------------------------------------- the edit form

    @Test
    fun aSnoozedFinishedOrRungReminderMovedToANewTimeIsActiveAgain() {
        val snoozed = reminder(status = ReminderStatus.Snoozed, snoozedUntil = day1.plusHours(1), lastFiredAt = day1)
        val moved = snoozed.copy(dueAt = day1.plusDays(1)).withStateFrom(snoozed)
        assertEquals(ReminderStatus.Active, moved.status)
        assertNull(moved.snoozedUntil)
        assertNull(moved.lastFiredAt, "it has not rung for its new time")
        assertEquals(day1.plusDays(1), moved.effectiveDueAt, "and it is waiting on the new time, not the old snooze")

        val finished = reminder(repeat = RepeatRule.Once, status = ReminderStatus.Completed).copy(completedAt = day1)
        val again = finished.copy(dueAt = day1.plusDays(2)).withStateFrom(finished)
        assertEquals(ReminderStatus.Active, again.status, "a finished reminder given a new day rings on it")
        assertNull(again.completedAt)
    }

    @Test
    fun editingOnlyItsWordsKeepsItAsItWas() {
        val snoozed = reminder(status = ReminderStatus.Snoozed, snoozedUntil = day1.plusHours(1), lastFiredAt = day1)
        val retitled = snoozed.copy(title = "Water the plants (balcony)").withStateFrom(snoozed)
        assertEquals(ReminderStatus.Snoozed, retitled.status)
        assertEquals(day1.plusHours(1), retitled.snoozedUntil)
        assertEquals(day1, retitled.lastFiredAt)
    }

    @Test
    fun aNewReminderStartsActive() {
        val fresh = reminder(status = ReminderStatus.Snoozed, snoozedUntil = day1).withStateFrom(null)
        assertEquals(ReminderStatus.Active, fresh.status)
        assertNull(fresh.snoozedUntil)
    }

    @Test
    fun aRepeatThatWasJustTheReminderDayMovesWithTheDate() {
        val from = LocalDate.of(2026, 12, 5) // a Saturday
        val to = LocalDate.of(2026, 12, 12)
        assertEquals(12, RepeatRule(RepeatKind.Monthly, dayOfMonth = 5).followingTheDay(from, to).dayOfMonth)
        assertEquals(12, RepeatRule(RepeatKind.Months, dayOfMonth = 5, intervalMonths = 2).followingTheDay(from, to).dayOfMonth)
        val toMonday = LocalDate.of(2026, 12, 7)
        assertEquals(setOf(1), RepeatRule(RepeatKind.Weekly, weekdays = setOf(6)).followingTheDay(from, toMonday).weekdays)
    }

    @Test
    fun daysPickedOnPurposeStay() {
        val from = LocalDate.of(2026, 12, 5)
        val to = LocalDate.of(2026, 12, 12)
        val onThe20th = RepeatRule(RepeatKind.Monthly, dayOfMonth = 20)
        assertEquals(onThe20th, onThe20th.followingTheDay(from, to))
        val twoDays = RepeatRule(RepeatKind.Weekly, weekdays = setOf(1, 6))
        assertEquals(twoDays, twoDays.followingTheDay(from, to))
        assertEquals(RepeatRule(RepeatKind.Daily), RepeatRule(RepeatKind.Daily).followingTheDay(from, to))
    }
}
