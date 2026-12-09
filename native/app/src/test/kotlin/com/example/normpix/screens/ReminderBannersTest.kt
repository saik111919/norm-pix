package com.example.normpix.screens

import androidx.compose.ui.test.junit4.v2.createComposeRule
import com.example.normpix.reminders.Reminder
import com.example.normpix.reminders.ReminderCategory
import com.example.normpix.reminders.RepeatKind
import com.example.normpix.reminders.RepeatRule
import com.example.normpix.testing.TestEnvironment
import com.example.normpix.ui.components.Banner
import java.time.LocalDateTime
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * An overdue reminder as a banner (Home's Needs attention, the notification centre): one per time it came due, so the next time a
 * repeating reminder is late is news again; and in the words the person gave its category.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class ReminderBannersTest {
    @get:Rule
    val compose = createComposeRule()

    private val env = TestEnvironment("reminder_banners_test")

    @AfterTest
    fun tearDown() = env.close()

    private var banners: List<Banner> = emptyList()

    private fun show() {
        compose.setContent { env.Content { banners = reminderBanners() } }
        compose.waitForIdle()
    }

    private fun add(reminder: Reminder): Reminder = runBlocking { env.container.reminders.addReminder(reminder) }

    private fun reminder(dueAt: LocalDateTime, category: ReminderCategory = ReminderCategory.Payments, label: String? = null): Reminder {
        val now = LocalDateTime.now()
        return Reminder(
            title = "Gym fees",
            category = category,
            customCategoryLabel = label,
            dueAt = dueAt,
            repeatRule = RepeatRule(RepeatKind.Daily),
            createdAt = now,
            updatedAt = now,
        )
    }

    @Test
    fun eachTimeItCameDueIsItsOwnBanner() {
        val saved = add(reminder(LocalDateTime.now().minusDays(1).withSecond(0).withNano(0)))
        show()
        val first = banners.single().key
        assertTrue(first.startsWith("reminder-${saved.id}-"), first)

        // The same reminder, late for another time: a new banner, not one "already seen".
        runBlocking { env.container.reminders.updateReminder(saved.copy(dueAt = saved.dueAt.plusHours(20))) }
        compose.waitForIdle()
        val second = banners.single().key
        assertTrue(second.startsWith("reminder-${saved.id}-"), second)
        assertNotEquals(first, second)
    }

    @Test
    fun aCustomCategoryIsCalledWhatThePersonCalledIt() {
        add(reminder(LocalDateTime.now().minusHours(3), ReminderCategory.Custom, label = "Fitness"))
        show()
        assertEquals("Fitness", banners.single().message, "not \"Custom\"")
    }

    @Test
    fun aBuiltInCategoryIsItsOwnName() {
        add(reminder(LocalDateTime.now().minusHours(3), ReminderCategory.Payments))
        show()
        assertEquals("Payments", banners.single().message)
    }
}
