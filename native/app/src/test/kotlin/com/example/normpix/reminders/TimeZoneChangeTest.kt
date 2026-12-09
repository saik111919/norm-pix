package com.example.normpix.reminders

import android.app.AlarmManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.normpix.wallet.CardKind
import com.example.normpix.wallet.StoredCard
import com.example.normpix.wallet.expiry.CardExpiryTracker
import com.example.normpix.wallet.expiry.ExpiryScheduler
import com.example.normpix.wallet.expiry.InMemoryCardExpiryStore
import com.example.normpix.wallet.expiry.NoExpiryNotifier
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.TimeZone
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlinx.coroutines.runBlocking
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

/**
 * A change of time zone while NormPix is running (the boot receiver re-arms every alarm then): a reminder at 9:00 rings at 9:00 where
 * the phone now is, and a card's expiry reminder too - the alarms are not set in the zone the app happened to start in, hours early
 * or late.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TimeZoneChangeTest {
    private lateinit var context: Context
    private lateinit var alarms: ShadowAlarmManager
    private val startZone: TimeZone = TimeZone.getDefault()
    private val kolkata = ZoneId.of("Asia/Kolkata")
    private val london = ZoneId.of("Europe/London")

    @BeforeTest
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        alarms = shadowOf(context.getSystemService(AlarmManager::class.java))
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        TimeZone.setDefault(TimeZone.getTimeZone(kolkata))
    }

    @AfterTest
    fun tearDown() {
        TimeZone.setDefault(startZone)
    }

    private fun reminderAt(dueAt: LocalDateTime) = Reminder(
        id = 41,
        title = "Pay rent",
        category = ReminderCategory.Payments,
        dueAt = dueAt,
        repeatRule = RepeatRule.Once,
        createdAt = dueAt.minusDays(1),
        updatedAt = dueAt.minusDays(1),
    )

    private fun alarmMillis(): Long = assertNotNull(alarms.peekNextScheduledAlarm()).triggerAtTime

    @Test
    fun aReminderIsArmedInTheZoneThePhoneIsInNow_notTheOneItStartedIn() = runBlocking {
        // Made once, as the app's container makes it at start.
        val scheduler = AlarmReminderScheduler(context)
        val nineTomorrow = LocalDateTime.of(LocalDate.now().plusDays(2), LocalTime.of(9, 0))
        scheduler.schedule(reminderAt(nineTomorrow))
        assertEquals(nineTomorrow.atZone(kolkata).toInstant().toEpochMilli(), alarmMillis())

        TimeZone.setDefault(TimeZone.getTimeZone(london))
        scheduler.schedule(reminderAt(nineTomorrow))
        assertEquals(nineTomorrow.atZone(london).toInstant().toEpochMilli(), alarmMillis(), "9:00 in London now")
    }

    @Test
    fun aTimeAlreadyGoneByIsNotArmed_judgedByTheClockOfTheZoneNow() = runBlocking {
        var zone = kolkata
        var clock = LocalDateTime.of(2026, 12, 9, 10, 0)
        val scheduler = AlarmReminderScheduler(context, zoneProvider = { zone }, clock = { clock })
        scheduler.schedule(reminderAt(LocalDateTime.of(2026, 12, 9, 9, 0)))
        kotlin.test.assertNull(alarms.peekNextScheduledAlarm(), "9:00 has gone by at 10:00")

        // Flown west: it is 4:30 where the phone is now, so 9:00 is still ahead.
        zone = london
        clock = LocalDateTime.of(2026, 12, 9, 4, 30)
        scheduler.schedule(reminderAt(LocalDateTime.of(2026, 12, 9, 9, 0)))
        assertEquals(LocalDateTime.of(2026, 12, 9, 9, 0).atZone(london).toInstant().toEpochMilli(), alarmMillis())
    }

    private class RecordingExpiryScheduler : ExpiryScheduler {
        val scheduled = mutableMapOf<String, Long>()

        override fun schedule(cardId: String, atMillis: Long) {
            scheduled[cardId] = atMillis
        }

        override fun cancel(cardId: String) {
            scheduled.remove(cardId)
        }
    }

    @Test
    fun aCardsExpiryReminderFollowsTheZoneChangeWithoutANewTracker() {
        val scheduler = RecordingExpiryScheduler()
        // As the app's container makes it: the phone's own clock, whatever zone it is in.
        val tracker = CardExpiryTracker(InMemoryCardExpiryStore(), scheduler, NoExpiryNotifier)
        val next = LocalDate.now().plusMonths(1)
        val card = StoredCard(
            "c1", "HDFC Bank", "Asha Rao", "4111111111114242", "%02d".format(next.monthValue), "%02d".format(next.year % 100), "737",
            CardKind.Debit, LocalDateTime.of(2026, 1, 1, 0, 0),
        )
        tracker.sync(listOf(card))
        val inKolkata = assertNotNull(scheduler.scheduled["c1"])
        assertEquals(LocalTime.of(9, 0), java.time.Instant.ofEpochMilli(inKolkata).atZone(kolkata).toLocalTime())

        TimeZone.setDefault(TimeZone.getTimeZone(london))
        tracker.rearmAll()
        val inLondon = assertNotNull(scheduler.scheduled["c1"])
        assertEquals(LocalTime.of(9, 0), java.time.Instant.ofEpochMilli(inLondon).atZone(london).toLocalTime(), "9:00 where the phone is now")
    }
}
