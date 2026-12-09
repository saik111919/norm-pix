package com.example.normpix.reminders

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.example.normpix.NormPixApplication
import java.time.LocalDateTime
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.runBlocking
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/**
 * The reminders' alarm receiver with the app's real pieces: an alarm delivers the time it is for once - the same alarm handed over
 * twice (or after the boot receiver already did it) is not a second alert - while a repeating reminder left alone still alerts at
 * each of its next times.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReminderAlarmReceiverTest {
    private lateinit var app: NormPixApplication
    private lateinit var notifications: org.robolectric.shadows.ShadowNotificationManager

    @BeforeTest
    fun setUp() {
        app = ApplicationProvider.getApplicationContext<Application>() as NormPixApplication
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        notifications = shadowOf(app.getSystemService(NotificationManager::class.java))
        app.container.preferences.setNotificationsEnabled(true)
        app.container.preferences.setReminderOverlayEnabled(false)
    }

    @AfterTest
    fun tearDown() {
        ReminderOverlay.dismiss()
        ShadowLooper.idleMainLooper()
    }

    private fun save(dueAt: LocalDateTime, lastFiredAt: LocalDateTime? = null): Reminder = runBlocking {
        app.container.reminders.ensureLoaded()
        app.container.reminders.addReminder(
            Reminder(
                title = "Take the medicine",
                category = ReminderCategory.Personal,
                dueAt = dueAt,
                repeatRule = RepeatRule(RepeatKind.Daily),
                createdAt = dueAt.minusDays(2),
                updatedAt = dueAt.minusDays(2),
                lastFiredAt = lastFiredAt,
            ),
        )
    }

    private fun intentFor(reminder: Reminder) =
        Intent(ReminderNotifications.ACTION_ALARM).putExtra(ReminderNotifications.EXTRA_REMINDER_ID, reminder.id!!)

    /** The alarm rings; returns once the receiver's work is done (it runs on a thread of its own). */
    private fun ring(reminder: Reminder, until: (Reminder?) -> Boolean) {
        ReminderAlarmReceiver().onReceive(app, intentFor(reminder))
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            ShadowLooper.idleMainLooper()
            if (until(app.container.reminders.findById(reminder.id!!))) break
            Thread.sleep(20)
        }
        Thread.sleep(150)
        ShadowLooper.idleMainLooper()
    }

    @Test
    fun theSameAlarmHandedOverTwiceAlertsOnce() {
        val reminder = save(dueAt = LocalDateTime.now().minusSeconds(10))
        ring(reminder) { it?.lastFiredAt != null }
        assertNotNull(notifications.getNotification(reminder.id!!.toInt()), "the first time it alerts")
        val firstStamp = app.container.reminders.findById(reminder.id!!)!!.lastFiredAt

        // Taken down (seen), and the very same alarm comes again.
        ReminderNotifications.cancelPosted(app, reminder.id!!)
        ring(reminder) { false }
        assertNull(notifications.getNotification(reminder.id!!.toInt()), "not a second alert for the same time")
        assertEquals(firstStamp, app.container.reminders.findById(reminder.id!!)!!.lastFiredAt)
    }

    @Test
    fun aRepeatingReminderLeftAloneYesterdayAlertsAgainToday() {
        val now = LocalDateTime.now()
        val yesterday = now.minusDays(1).minusSeconds(10)
        // It rang yesterday and was left alone; today's alarm (armed when it rang) comes now.
        val reminder = save(dueAt = yesterday, lastFiredAt = yesterday)
        ring(reminder) { it?.lastFiredAt?.isAfter(yesterday) == true }
        assertNotNull(notifications.getNotification(reminder.id!!.toInt()), "today's time is a new alert")
    }
}
