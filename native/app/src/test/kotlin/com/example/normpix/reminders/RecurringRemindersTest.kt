package com.example.normpix.reminders

import com.example.normpix.finance.domain.RecurrenceFrequency
import com.example.normpix.finance.domain.RecurringRule
import com.example.normpix.finance.domain.TransactionType
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** A repeating payment and its reminder are kept in step: made with it, edited with it, paused with it, deleted with it. */
class RecurringRemindersTest {
    private val now = LocalDateTime.of(2026, 11, 5, 10, 0)
    private val words = RecurringReminders.Words(
        title = "Rent",
        summary = "Every month · ₹15,000",
        beforeTitle = "Rent",
        beforeSummary = "Every month · ₹12,000",
    )

    private fun rule(
        id: Long = 7,
        frequency: RecurrenceFrequency = RecurrenceFrequency.Monthly,
        interval: Int = 1,
        next: LocalDateTime = LocalDateTime.of(2026, 12, 1, 0, 0),
        end: LocalDateTime? = null,
        active: Boolean = true,
    ) = RecurringRule(
        id = id,
        type = TransactionType.Expense,
        amount = 15_000_00,
        accountId = 1,
        payee = "Rent",
        frequency = frequency,
        interval = interval,
        startDate = LocalDateTime.of(2026, 10, 1, 0, 0),
        endDate = end,
        nextDate = next,
        active = active,
        createdAt = now,
        updatedAt = now,
    )

    /** The reminder a payment is given, as it is first made. */
    private fun reminderOf(rule: RecurringRule, id: Long = 70, title: String = "Rent", notes: String? = "Every month · ₹12,000") =
        ReminderDrafts.aboutRecurring(rule, title, notes.orEmpty(), now).copy(id = id, notes = notes)

    @Test
    fun aNewPaymentIsGivenItsReminder() {
        val steps = RecurringReminders.stepsAfterSave(rule(), before = null, linked = emptyList(), words = words, now = now)
        val add = assertIs<RecurringReminders.Step.Add>(steps.single())
        assertEquals(ReminderLink.recurring(7), add.reminder.link)
        assertEquals(LocalDateTime.of(2026, 12, 1, 9, 0), add.reminder.dueAt, "on its day, in the morning")
        assertEquals(RepeatKind.Monthly, add.reminder.repeatRule.kind)
    }

    @Test
    fun aPaymentThatAlreadyHasOneIsNotGivenAnother() {
        val r = rule()
        assertTrue(RecurringReminders.stepsAfterSave(r, before = null, linked = listOf(reminderOf(r)), words = words, now = now).isEmpty())
    }

    @Test
    fun editingTheAmountRewritesTheLineUnderTheReminder_andNothingElse() {
        val before = rule()
        val reminder = reminderOf(before)
        val steps = RecurringReminders.stepsAfterSave(before.copy(amount = 15_000_00), before, listOf(reminder), words, now)
        val changed = assertIs<RecurringReminders.Step.Change>(steps.single()).reminder
        assertEquals("Every month · ₹15,000", changed.notes)
        assertEquals(reminder.dueAt, changed.dueAt, "the day is the same: the schedule did not change")
        assertEquals(reminder.repeatRule, changed.repeatRule)
    }

    @Test
    fun theirOwnWordsOnAReminderStay() {
        val before = rule()
        val mine = reminderOf(before, title = "Pay the landlord!", notes = "Cash, ask for the receipt")
        val steps = RecurringReminders.stepsAfterSave(before, before, listOf(mine), words, now)
        assertTrue(steps.isEmpty(), "nothing NormPix wrote was there to rewrite, so nothing changes")
    }

    @Test
    fun changingTheScheduleMovesTheReminderToTheNewDay_atTheTimeItAlreadyRangAt() {
        val before = rule()
        val reminder = reminderOf(before).copy(dueAt = LocalDateTime.of(2026, 12, 1, 18, 30))
        val after = before.copy(frequency = RecurrenceFrequency.Weekly, interval = 2, nextDate = LocalDateTime.of(2026, 11, 12, 0, 0))
        val changed = assertIs<RecurringReminders.Step.Change>(
            RecurringReminders.stepsAfterSave(after, before, listOf(reminder), words, now).single(),
        ).reminder
        assertEquals(LocalDateTime.of(2026, 11, 12, 18, 30), changed.dueAt, "the new day, at its own hour")
        assertEquals(RepeatKind.Custom, changed.repeatRule.kind)
        assertEquals(14, changed.repeatRule.intervalDays)
        assertEquals(ReminderStatus.Active, changed.status)
    }

    @Test
    fun aPausedOrEndedPaymentHasNoReminder() {
        val going = rule()
        val reminder = reminderOf(going)
        val paused = RecurringReminders.stepsAfterSave(going.copy(active = false), going, listOf(reminder), words, now)
        assertEquals(listOf<RecurringReminders.Step>(RecurringReminders.Step.Delete(70)), paused)

        val over = going.copy(endDate = LocalDateTime.of(2026, 11, 20, 0, 0), nextDate = LocalDateTime.of(2026, 12, 1, 0, 0))
        assertTrue(over.isFinished)
        assertEquals(
            listOf<RecurringReminders.Step>(RecurringReminders.Step.Delete(70)),
            RecurringReminders.stepsAfterSave(over, going, listOf(reminder), words, now),
        )
    }

    @Test
    fun aPaymentComingBackFromAPauseGetsItsReminderAgain() {
        val paused = rule(active = false)
        val resumed = paused.copy(active = true)
        val add = RecurringReminders.stepsAfterSave(resumed, paused, emptyList(), words, now).single()
        assertIs<RecurringReminders.Step.Add>(add)
    }

    @Test
    fun aReminderThePersonTookAwayIsNotBroughtBackBehindTheirBack() {
        val going = rule()
        assertTrue(RecurringReminders.stepsAfterSave(going.copy(amount = 1), going, emptyList(), words, now).isEmpty())
    }

    @Test
    fun aDeletedPaymentTakesItsRemindersWithIt() {
        val r = rule()
        val steps = RecurringReminders.stepsAfterDelete(listOf(reminderOf(r, id = 70), reminderOf(r, id = 71)))
        assertEquals(listOf(70L, 71L), steps.map { (it as RecurringReminders.Step.Delete).id })
    }

    @Test
    fun onlyTheRemindersAboutThatPaymentAreFound() {
        val a = rule(id = 7)
        val b = rule(id = 8)
        val all = listOf(reminderOf(a, id = 70), reminderOf(b, id = 71))
        assertEquals(listOf(70L), RecurringReminders.about(all, 7).map { it.id })
    }

    // ---------------------------------------------------------------- a change of type, of the next day; the end of a month

    @Test
    fun anExpenseThatBecomesIncomeHasItsReminderSayReceived() {
        val before = rule()
        val reminder = reminderOf(before)
        assertEquals(ReminderCategory.Payments, reminder.category)
        val after = before.copy(type = TransactionType.Income)
        val changed = assertIs<RecurringReminders.Step.Change>(
            RecurringReminders.stepsAfterSave(after, before, listOf(reminder), words, now).single(),
        ).reminder
        assertEquals(ReminderCategory.Income, changed.category, "\"Mark as received\", not \"paid\", for money coming in")
        assertEquals(reminder.dueAt, changed.dueAt, "the schedule is the same")
    }

    @Test
    fun aCategoryThePersonChoseStaysWhenTheTypeChanges() {
        val before = rule()
        val mine = reminderOf(before).copy(category = ReminderCategory.Personal)
        val steps = RecurringReminders.stepsAfterSave(before.copy(type = TransactionType.Income), before, listOf(mine), words, now)
        // The line under it was NormPix's, so it is rewritten; the category was theirs, so it stays.
        val changed = assertIs<RecurringReminders.Step.Change>(steps.single()).reminder
        assertEquals(ReminderCategory.Personal, changed.category)
    }

    @Test
    fun movingOnlyTheNextDayMovesTheReminder() {
        // "Skip this one": the schedule is the same, but the next payment is a month later; the reminder must not ring for the
        // one skipped.
        val before = rule()
        val reminder = reminderOf(before)
        assertEquals(LocalDateTime.of(2026, 12, 1, 9, 0), reminder.dueAt)
        val after = before.copy(nextDate = LocalDateTime.of(2027, 1, 1, 0, 0))
        val changed = assertIs<RecurringReminders.Step.Change>(
            RecurringReminders.stepsAfterSave(after, before, listOf(reminder), words, now).single(),
        ).reminder
        assertEquals(LocalDateTime.of(2027, 1, 1, 9, 0), changed.dueAt)
    }

    private fun repeatOf(start: LocalDateTime, next: LocalDateTime, frequency: RecurrenceFrequency = RecurrenceFrequency.Monthly) =
        ReminderDrafts.reminderRepeatFor(rule(frequency = frequency, next = next).copy(startDate = start))

    @Test
    fun aPaymentOnThe31stKeepsItsReminderOnThe31st_afterAShortMonth() {
        // Its next date says 28 Feb, the last day there is; the payment is on 31 March again, and so must the reminder be.
        assertEquals(31, repeatOf(LocalDateTime.of(2027, 1, 31, 0, 0), LocalDateTime.of(2027, 2, 28, 0, 0)).dayOfMonth)
        assertEquals(31, repeatOf(LocalDateTime.of(2026, 12, 31, 0, 0), LocalDateTime.of(2027, 4, 30, 0, 0)).dayOfMonth)
        assertEquals(29, repeatOf(LocalDateTime.of(2027, 1, 29, 0, 0), LocalDateTime.of(2027, 2, 28, 0, 0)).dayOfMonth)
    }

    @Test
    fun aYearlyPaymentOn29FebruaryKeepsItsDay() {
        val repeat = repeatOf(LocalDateTime.of(2028, 2, 29, 0, 0), LocalDateTime.of(2029, 2, 28, 0, 0), RecurrenceFrequency.Yearly)
        assertEquals(RepeatKind.Months, repeat.kind)
        assertEquals(12, repeat.intervalMonths)
        assertEquals(29, repeat.dayOfMonth)
        // Which, in a year with no 29 February, falls on the 28th as the payment does.
        assertEquals(
            LocalDateTime.of(2030, 2, 28, 9, 0),
            repeat.nextOccurrence(LocalDateTime.of(2029, 2, 28, 9, 0)),
        )
    }

    @Test
    fun aDayInTheMiddleOfTheMonthIsTheNextDatesDay() {
        // Started on the 11th, its next date moved to the 5th by an edit: the 5th it is (not the 11th, nor the last day).
        assertEquals(5, repeatOf(LocalDateTime.of(2026, 8, 11, 0, 0), LocalDateTime.of(2026, 11, 5, 0, 0)).dayOfMonth)
        // And a payment that falls on the 30th of a 31-day month is on the 30th.
        assertEquals(30, repeatOf(LocalDateTime.of(2026, 1, 31, 0, 0), LocalDateTime.of(2026, 10, 30, 0, 0)).dayOfMonth)
    }
}
