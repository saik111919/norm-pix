package com.example.normpix.reminders

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.normpix.testing.TestEnvironment
import java.time.Duration
import java.time.LocalDateTime
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The in-app alert a notification opens: it follows the live reminder, so one dealt with elsewhere (its notification's Paid or
 * Snooze, the floating card) says what happened - "All set for now" and when it comes next - instead of a stale "Due now" whose
 * "Mark as paid" would finish the next time too.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class ReminderAlertScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val env = TestEnvironment("reminder_alert_screen_test")

    @AfterTest
    fun tearDown() = env.close()

    private fun save(dueAt: LocalDateTime, repeat: RepeatRule = RepeatRule(RepeatKind.Daily)): Reminder = runBlocking {
        env.container.reminders.addReminder(
            Reminder(
                title = "Pay rent",
                category = ReminderCategory.Payments,
                dueAt = dueAt,
                repeatRule = repeat,
                createdAt = dueAt.minusDays(2),
                updatedAt = dueAt.minusDays(2),
            ),
        )
    }

    private fun show(id: Long) {
        compose.setContent { env.Content { ReminderAlertScreen(id) } }
        compose.waitForIdle()
    }

    @Test
    fun aReminderDueNowSaysSo() {
        // Its alarm rang a few seconds early (Android may): that is "Due now", not "All set for now".
        val reminder = save(LocalDateTime.now().plusSeconds(30))
        show(reminder.id!!)
        compose.onNodeWithText("Pay rent").assertIsDisplayed()
        compose.onNodeWithText("Due now").assertIsDisplayed()
    }

    @Test
    fun aRepeatingReminderMarkedPaidElsewhereIsAllSetForItsNextTime() {
        val reminder = save(LocalDateTime.now().minusMinutes(2).withSecond(0).withNano(0))
        show(reminder.id!!)
        compose.onNodeWithText("Overdue").assertIsDisplayed()

        // Paid from the notification while this screen is open.
        runBlocking { env.container.reminders.completeReminder(reminder.id!!) }
        compose.waitForIdle()
        compose.onNodeWithText("All set for now").assertIsDisplayed()
        compose.onNodeWithText("Next reminder is set for", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Mark as paid").assertDoesNotExist()
        compose.onNodeWithText("Overdue").assertDoesNotExist()

        compose.onNodeWithText("Close").performClick()
        assertEquals(1, env.navigator.backs)
    }

    @Test
    fun aReminderSnoozedElsewhereSaysUntilWhen() {
        val reminder = save(LocalDateTime.now().minusSeconds(5))
        show(reminder.id!!)
        runBlocking { env.container.reminders.snoozeReminder(reminder.id!!, Duration.ofHours(1)) }
        compose.waitForIdle()
        compose.onNodeWithText("All set for now").assertIsDisplayed()
        compose.onNodeWithText("Snoozed until", substring = true).assertIsDisplayed()
    }

    @Test
    fun aOneTimeReminderMarkedDoneElsewhereIsNotFound() {
        val reminder = save(LocalDateTime.now().minusSeconds(5), RepeatRule.Once)
        show(reminder.id!!)
        runBlocking { env.container.reminders.completeReminder(reminder.id!!) }
        compose.waitForIdle()
        compose.onNodeWithText("Reminder not found").assertIsDisplayed()
    }
}
