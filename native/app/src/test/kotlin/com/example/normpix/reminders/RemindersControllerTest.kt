package com.example.normpix.reminders

import androidx.test.core.app.ApplicationProvider
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Records what the controller asked the alarm backend to do. */
private class RecordingScheduler : ReminderScheduler {
    val scheduled = mutableListOf<Long>()
    val cancelled = mutableListOf<Long>()
    val followUps = mutableListOf<Pair<Long, LocalDateTime>>()

    override suspend fun schedule(reminder: Reminder) {
        scheduled += reminder.id!!
    }

    override suspend fun scheduleAt(reminder: Reminder, at: LocalDateTime) {
        followUps += reminder.id!! to at
    }

    override suspend fun cancel(id: Long) {
        cancelled += id
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RemindersControllerTest {
    private var now = LocalDateTime.of(2026, 10, 3, 9, 0)
    private lateinit var database: RemindersDatabase
    private lateinit var dao: ReminderDao
    private lateinit var scheduler: RecordingScheduler
    private lateinit var scope: CoroutineScope
    private lateinit var controller: RemindersController

    @BeforeTest
    fun setUp() {
        database = RemindersDatabase(ApplicationProvider.getApplicationContext(), name = null)
        dao = ReminderDao(database, zone = ZoneId.of("Asia/Kolkata"), dispatcher = Dispatchers.Unconfined)
        scheduler = RecordingScheduler()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        controller = RemindersController(dao, scheduler, clock = { now }, scope = scope)
    }

    @AfterTest
    fun tearDown() {
        controller.close()
        scope.cancel()
        database.close()
    }

    private fun draft(title: String = "Electricity bill", dueAt: LocalDateTime = now.plusDays(1), rule: RepeatRule = RepeatRule.Once) =
        Reminder(
            title = title,
            notes = "Account 1234",
            category = ReminderCategory.Payments,
            dueAt = dueAt,
            repeatRule = rule,
            link = ReminderLink.card("card-1"),
            createdAt = now,
            updatedAt = now,
        )

    @Test
    fun daoRoundTripsEveryField() = runBlocking {
        val original = draft(rule = RepeatRule(RepeatKind.Weekly, weekdays = setOf(1, 5))).copy(
            status = ReminderStatus.Snoozed,
            snoozedUntil = now.plusMinutes(10),
            customCategoryLabel = "Home",
            lastFiredAt = now.minusMinutes(1),
        )
        val id = dao.insert(original)
        assertEquals(original.copy(id = id), dao.getById(id))
    }

    @Test
    fun addingSchedulesAndPersists() = runBlocking {
        controller.load()
        val saved = controller.addReminder(draft())
        assertNotNull(saved.id)
        assertEquals(listOf(saved.id), scheduler.scheduled)
        assertEquals(listOf(saved), dao.getAll())
        assertEquals(listOf(saved), controller.state.value.upcoming(now))
    }

    @Test
    fun completingARepeatingReminderReschedulesTheNextOne() = runBlocking {
        controller.load()
        val saved = controller.addReminder(draft(dueAt = now, rule = RepeatRule(RepeatKind.Monthly, dayOfMonth = 3)))
        now = now.plusMinutes(5)
        controller.completeReminder(saved.id!!)
        val next = controller.findById(saved.id)!!
        assertEquals(ReminderStatus.Active, next.status)
        assertEquals(LocalDateTime.of(2026, 11, 3, 9, 0), next.dueAt)
        assertEquals(next, dao.getById(saved.id))
        assertTrue(saved.id in scheduler.cancelled)
        assertEquals(2, scheduler.scheduled.count { it == saved.id })
    }

    @Test
    fun completingAOneTimeReminderStopsItsAlarm() = runBlocking {
        controller.load()
        val saved = controller.addReminder(draft())
        scheduler.scheduled.clear()
        controller.completeReminder(saved.id!!)
        assertEquals(ReminderStatus.Completed, controller.findById(saved.id)!!.status)
        assertEquals(listOf(saved.id), scheduler.cancelled)
        assertTrue(scheduler.scheduled.isEmpty(), "a completed reminder must not be scheduled again")
    }

    @Test
    fun snoozeAndDelete() = runBlocking {
        controller.load()
        val saved = controller.addReminder(draft(dueAt = now.minusMinutes(1)))
        controller.snoozeReminder(saved.id!!, Duration.ofMinutes(30))
        assertEquals(now.plusMinutes(30), controller.findById(saved.id)!!.effectiveDueAt)
        controller.deleteReminder(saved.id)
        assertNull(dao.getById(saved.id))
        assertTrue(controller.state.value.reminders.isEmpty())
    }

    @Test
    fun receiversCanActBeforeTheUiLoaded() = runBlocking {
        val id = dao.insert(draft())
        // A notification action arrives first: the controller loads on demand.
        controller.snoozeReminder(id, Duration.ofMinutes(10))
        assertEquals(ReminderStatus.Snoozed, dao.getById(id)!!.status)
        assertEquals(false, controller.state.value.loading)
    }

    @Test
    fun aReminderMissedWhileThePhoneWasOffIsHandedBackOnceAfterABoot() = runBlocking {
        val missed = dao.insert(draft(title = "Missed", dueAt = now.minusHours(3)))
        val fine = dao.insert(draft(title = "Later", dueAt = now.plusHours(1)))
        val done = dao.insert(draft(title = "Done", dueAt = now.minusHours(2)).copy(status = ReminderStatus.Completed, completedAt = now))
        // A plain re-arm (the app coming to the front) does not deliver anything.
        assertTrue(controller.rearmAll().isEmpty())
        // After a restart the reminder that came due unseen is handed back, and the future one is armed.
        val handedBack = controller.rearmAll(deliverMissed = true)
        assertEquals(listOf(missed), handedBack.map { it.id })
        assertTrue(fine in scheduler.scheduled)
        assertTrue(done !in handedBack.map { it.id })
        // Once it has alerted it is not handed back again, however many times the phone restarts.
        controller.alerted(missed)
        assertTrue(controller.rearmAll(deliverMissed = true).isEmpty())
        assertEquals(now, controller.findById(missed)!!.lastFiredAt)
    }

    @Test
    fun aRepeatingReminderLeftAloneStillAlertsAtItsNextTime() = runBlocking {
        val due = now.minusMinutes(1)
        val saved = controller.addReminder(draft(dueAt = due, rule = RepeatRule(RepeatKind.Daily)))
        controller.alerted(saved.id!!)
        assertEquals(listOf(saved.id!! to due.plusDays(1)), scheduler.followUps)
        // A reminder that does not repeat has no next time to set.
        scheduler.followUps.clear()
        val once = controller.addReminder(draft(dueAt = due))
        controller.alerted(once.id!!)
        assertTrue(scheduler.followUps.isEmpty())
    }

    @Test
    fun finishingAReminderLeftOverdueForWeeksArmsItsNextTimeAhead() = runBlocking {
        val saved = controller.addReminder(draft(dueAt = now.minusDays(20), rule = RepeatRule(RepeatKind.Daily)))
        scheduler.scheduled.clear()
        controller.completeReminder(saved.id!!)
        val next = controller.findById(saved.id)!!
        assertTrue(next.dueAt.isAfter(now), "not a time that has already gone by")
        assertEquals(listOf(saved.id), scheduler.scheduled, "and an alarm is set for it")
    }

    @Test
    fun rearmSchedulesOnlyPendingReminders() = runBlocking {
        val pending = dao.insert(draft(dueAt = now.plusHours(1)))
        dao.insert(draft(dueAt = now.minusHours(1))) // already overdue: nothing to ring
        dao.insert(draft(dueAt = now.plusHours(2)).copy(status = ReminderStatus.Completed, completedAt = now))
        controller.rearmAll()
        assertEquals(listOf(pending), scheduler.scheduled)
    }

    // ---------------------------------------------------------------- a repeating reminder left alone, and what re-arms it

    /** A daily 9:00 reminder that rang on the 3rd and was left alone: what a reboot, an update or the app opening finds. */
    private fun rangAndLeftAlone(): Long = runBlocking {
        dao.insert(draft(dueAt = now, rule = RepeatRule(RepeatKind.Daily)).copy(lastFiredAt = now))
    }

    @Test
    fun reArmingGivesARepeatingReminderLeftAloneItsNextTime_notSilenceForGood() = runBlocking {
        val id = rangAndLeftAlone()
        now = now.plusHours(3)
        assertTrue(controller.rearmAll().isEmpty(), "the app coming to the front delivers nothing")
        assertEquals(listOf(id to LocalDateTime.of(2026, 10, 4, 9, 0)), scheduler.followUps, "tomorrow's alarm is set again")
    }

    @Test
    fun aTimeMissedWhileThePhoneWasOffIsHandedBack_evenWhenTheTimeBeforeRang() = runBlocking {
        val id = rangAndLeftAlone()
        // Off from the evening of the 3rd to the afternoon of the 4th: the 4th's 9:00 never rang.
        now = LocalDateTime.of(2026, 10, 4, 14, 0)
        val handedBack = controller.rearmAll(deliverMissed = true)
        assertEquals(listOf(id), handedBack.map { it.id })
        controller.alerted(id)
        assertEquals(listOf(id to LocalDateTime.of(2026, 10, 5, 9, 0)), scheduler.followUps, "and the 5th is armed once it has rung")
        assertTrue(controller.rearmAll(deliverMissed = true).isEmpty(), "handed back once")
    }

    @Test
    fun anAlarmThatCameDueAMomentAgoIsLeftToRing() = runBlocking {
        // Never rang yet, due five minutes ago: Android may still be holding its alarm back, and one for tomorrow would replace it.
        val id = dao.insert(draft(dueAt = now, rule = RepeatRule(RepeatKind.Daily)))
        now = now.plusMinutes(5)
        controller.rearmAll()
        assertTrue(scheduler.followUps.isEmpty())
        // Long past and still not rung: it was lost (a force stop), and tomorrow's is armed.
        now = now.plusHours(2)
        controller.rearmAll()
        assertEquals(listOf(id to LocalDateTime.of(2026, 10, 4, 9, 0)), scheduler.followUps)
    }

    @Test
    fun editingAnOverdueRepeatingReminderKeepsItsNextAlarm() = runBlocking {
        val id = rangAndLeftAlone()
        controller.load()
        now = now.plusHours(1)
        controller.updateReminder(controller.findById(id)!!.copy(title = "Electricity bill (new meter)"))
        assertTrue(id in scheduler.cancelled, "the edit takes the old alarm down")
        assertEquals(listOf(id to LocalDateTime.of(2026, 10, 4, 9, 0)), scheduler.followUps, "and tomorrow's is set again")
    }

    @Test
    fun aRestoreOrADeleteTakenBackRearmsAnOverdueRepeatingReminder() = runBlocking {
        val id = rangAndLeftAlone()
        controller.load()
        val left = controller.findById(id)!!
        now = now.plusHours(1)

        controller.replaceAll(listOf(left))
        assertEquals(listOf(id to LocalDateTime.of(2026, 10, 4, 9, 0)), scheduler.followUps, "restored from a backup")

        scheduler.followUps.clear()
        controller.deleteReminder(id)
        controller.addReminder(left) // Undo
        assertEquals(listOf(id to LocalDateTime.of(2026, 10, 4, 9, 0)), scheduler.followUps, "taken back with Undo")
    }

    @Test
    fun reArmingMovesWhatCameDueMeanwhileToOverdue() = runBlocking {
        controller.load()
        val before = controller.state.value.tick
        controller.rearmAll()
        assertTrue(controller.state.value.tick > before, "lists worked out from 'now' look again")
    }

    @Test
    fun anAlarmRingingEarlyCountsForItsOwnTime_andTheNextOneIsTheTimeAfter() = runBlocking {
        val id = rangAndLeftAlone()
        controller.load()
        // The 4th's alarm, ten seconds before 9:00.
        now = LocalDateTime.of(2026, 10, 4, 8, 59, 50)
        controller.alerted(id)
        assertEquals(LocalDateTime.of(2026, 10, 4, 9, 0), controller.findById(id)!!.lastFiredAt, "stamped with the time it was for")
        assertEquals(
            listOf(id to LocalDateTime.of(2026, 10, 5, 9, 0)),
            scheduler.followUps,
            "the 5th - not the 4th's 9:00 again, ten seconds later",
        )
    }

    @Test
    fun aOneTimeReminderRingingEarlyIsStillAlerted() = runBlocking {
        val saved = controller.addReminder(draft(dueAt = now.plusSeconds(30)))
        controller.alerted(saved.id!!)
        val after = controller.findById(saved.id)!!
        assertEquals(saved.dueAt, after.lastFiredAt)
        assertTrue(after.wasAlerted(), "so a restart does not hand it back again")
    }

    @Test
    fun actingBeforeTheListLoadedDoesNotListAReminderTwice() = runBlocking {
        dao.insert(draft(title = "Already there"))
        val added = controller.addReminder(draft(title = "New"))
        assertEquals(2, controller.state.value.reminders.size)
        assertEquals(1, controller.state.value.reminders.count { it.id == added.id })
    }

    @Test
    fun remindersDueTogetherAreAllTold_once_andNotBeforeTheClockGetsThere() {
        val told = java.util.Collections.synchronizedList(mutableListOf<Long>())
        runBlocking { controller.load() }
        val listening = scope.launch { controller.onDue.collect { told += it.id!! } }
        val due = now.plusNanos(300_000_000) // 0.3 s ahead
        val first = runBlocking { controller.addReminder(draft(title = "Rent", dueAt = due)) }
        val second = runBlocking { controller.addReminder(draft(title = "Internet", dueAt = due)) }

        // The clock here stands still: however long the timer waits, it is not their time yet, and nothing is told over and over.
        Thread.sleep(700)
        assertTrue(told.isEmpty(), "nothing before the clock reaches their time (told: $told)")

        now = due
        val deadline = System.currentTimeMillis() + 5_000
        while (told.size < 2 && System.currentTimeMillis() < deadline) Thread.sleep(20)
        Thread.sleep(200)
        assertEquals(setOf(first.id!!, second.id!!), told.toSet(), "both, not only one of the two due together")
        assertEquals(2, told.size, "each once")
        listening.cancel()
    }
}
