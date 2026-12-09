package com.example.normpix.reminders

import android.app.Application
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.example.normpix.NormPixApplication
import java.time.Duration
import java.time.LocalDateTime
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.robolectric.Robolectric
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/**
 * The full-screen alert over a locked phone, with the app's real reminders: a second alarm while it is up shows the second
 * reminder, a reminder dealt with elsewhere (its notification, the floating card, the app) takes the screen away rather than
 * leaving it blank, and a double tap on its button does the work once.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReminderAlertActivityTest {
    // The activity composes its own screen: with the rule in place its recomposer runs on the test's clock, as in
    // QuickAddActivityTest. Without it the screen leaned on Compose's process-wide UI dispatcher, which an earlier test in the same
    // run can leave stuck (passed alone, failed in the full suite).
    @get:Rule
    val compose = createEmptyComposeRule()

    private lateinit var app: NormPixApplication
    private var screen: ActivityController<ReminderAlertActivity>? = null

    @BeforeTest
    fun setUp() {
        app = ApplicationProvider.getApplicationContext<Application>() as NormPixApplication
        app.container.preferences.setNotificationsEnabled(true)
        app.container.preferences.setReminderOverlayEnabled(false)
    }

    @AfterTest
    fun tearDown() {
        screen?.let { runCatching { it.pause().stop().destroy() } }
        ShadowLooper.idleMainLooper()
    }

    private fun save(title: String, dueAt: LocalDateTime = LocalDateTime.now().minusSeconds(10).withNano(0)): Reminder = runBlocking {
        app.container.reminders.ensureLoaded()
        app.container.reminders.addReminder(
            Reminder(
                title = title,
                category = ReminderCategory.Payments,
                dueAt = dueAt,
                repeatRule = RepeatRule(RepeatKind.Daily),
                createdAt = dueAt.minusDays(2),
                updatedAt = dueAt.minusDays(2),
            ),
        )
    }

    private fun intentFor(id: Long) =
        Intent(app, ReminderAlertActivity::class.java).putExtra(ReminderNotifications.EXTRA_REMINDER_ID, id)

    private fun open(id: Long): ReminderAlertActivity {
        val controller = Robolectric.buildActivity(ReminderAlertActivity::class.java, intentFor(id)).setup()
        screen = controller
        settle()
        return controller.get()
    }

    /** Lets the screen follow the list (written on its own thread). */
    private fun settle() {
        compose.waitForIdle()
        ShadowLooper.idleMainLooper()
    }

    private fun waitUntil(condition: () -> Boolean) = compose.waitUntil(timeoutMillis = 10_000) {
        compose.waitForIdle()
        condition()
    }

    @Test
    fun aReminderStillDueStaysOnScreen() {
        val reminder = save("Pay rent")
        val activity = open(reminder.id!!)
        assertFalse(activity.isFinishing, "it is due: the alert is the point")
        assertEquals(reminder.id, activity.shownReminderId)
    }

    @Test
    fun aSecondAlarmWhileTheScreenIsUpShowsTheSecondReminder() {
        val first = save("Pay rent")
        val second = save("Pay the phone bill")
        val activity = open(first.id!!)
        screen!!.newIntent(intentFor(second.id!!))
        settle()
        assertEquals(second.id, activity.shownReminderId, "the screen is singleTask: the new alarm arrives here, not in a new one")
        assertFalse(activity.isFinishing)
    }

    @Test
    fun aReminderMarkedDoneElsewhereTakesTheScreenAway() {
        val reminder = save("Pay rent")
        val activity = open(reminder.id!!)
        assertFalse(activity.isFinishing)
        runBlocking { app.container.reminders.completeReminder(reminder.id!!) } // from its notification, say
        waitUntil { activity.isFinishing }
        assertTrue(activity.isFinishing, "a repeating reminder marked paid waits for tomorrow: nothing to alert about now")
    }

    @Test
    fun aReminderSnoozedElsewhereTakesTheScreenAway() {
        val reminder = save("Pay rent")
        val activity = open(reminder.id!!)
        runBlocking { app.container.reminders.snoozeReminder(reminder.id!!, Duration.ofMinutes(30)) }
        waitUntil { activity.isFinishing }
        assertTrue(activity.isFinishing)
    }

    @Test
    fun aReminderThatIsGoneIsNoBlankScreen() {
        val reminder = save("Pay rent")
        runBlocking { app.container.reminders.deleteReminder(reminder.id!!) }
        val activity = open(reminder.id!!)
        waitUntil { activity.isFinishing }
        assertTrue(activity.isFinishing)
    }

    @Test
    fun aDoubleTapOnPaidMovesARepeatingReminderOnOnce() {
        val reminder = save("Pay rent")
        val activity = open(reminder.id!!)
        activity.pressForTest(ReminderCardAction.Done)
        activity.pressForTest(ReminderCardAction.Done)
        waitUntil { app.container.reminders.findById(reminder.id!!)?.dueAt != reminder.dueAt }
        Thread.sleep(200) // room for a second one, were it on its way
        settle()
        assertEquals(
            reminder.dueAt.plusDays(1),
            app.container.reminders.findById(reminder.id!!)!!.dueAt,
            "tomorrow, not the day after",
        )
    }
}
