package com.example.normpix.finance.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.normpix.finance.domain.Account
import com.example.normpix.finance.domain.AccountKind
import com.example.normpix.finance.domain.FinanceTransaction
import com.example.normpix.finance.domain.RecurrenceFrequency
import com.example.normpix.finance.domain.RecurringRule
import com.example.normpix.finance.domain.TransactionType
import com.example.normpix.testing.TestEnvironment
import java.time.LocalDateTime
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * "Edit schedule" on a transaction that is part of a repeating payment opens the payment's editor in a sheet - drawn above where the
 * reminder launcher is provided. The launcher is handed on to it, so the payment's reminder follows an edit made there, and "Remind me
 * about this payment" is offered there as it is in Plans.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class RepeatFieldScheduleSheetTest {
    @get:Rule
    val compose = createComposeRule()

    private val env = TestEnvironment("repeat_field_schedule_sheet")

    @After
    fun tearDown() = env.close()

    private class RecordingLauncher : ReminderLauncher {
        val asked = mutableListOf<RecurringRule>()
        val followed = mutableListOf<RecurringRule>()

        override fun about(transaction: FinanceTransaction) = Unit

        override fun about(rule: RecurringRule) {
            asked += rule
        }

        override fun about(account: Account) = Unit

        override fun linkAutomatically(rule: RecurringRule) = Unit

        override val remindedRules: StateFlow<Set<Long>> = MutableStateFlow(emptySet())

        override fun follow(rule: RecurringRule, before: RecurringRule?) {
            followed += rule
        }

        override fun forget(ruleId: Long) = Unit
    }

    private fun aPayment(): RecurringRule = runBlocking {
        val now = LocalDateTime.now()
        val account = env.container.finance.saveAccount(Account(name = "HDFC Savings", kind = AccountKind.Bank, createdAt = now, updatedAt = now))
        val category = env.container.finance.state.value.categories.first { it.name == "Bills & utilities" }
        env.container.finance.saveRecurringRule(
            RecurringRule(
                type = TransactionType.Expense,
                amount = 64_900,
                accountId = account.id!!,
                categoryId = category.id,
                payee = "Netflix",
                frequency = RecurrenceFrequency.Monthly,
                startDate = LocalDateTime.of(2035, 1, 5, 0, 0),
                nextDate = LocalDateTime.of(2035, 1, 5, 0, 0),
                createdAt = now,
                updatedAt = now,
            ),
        )
    }

    private fun openTheSchedule(launcher: RecordingLauncher, rule: RecurringRule) {
        compose.setContent {
            env.Content {
                CompositionLocalProvider(LocalReminderLauncher provides launcher) {
                    RepeatField(repeat = null, onChange = {}, from = rule.nextDate, ruleId = rule.id)
                }
            }
        }
        compose.onNodeWithText("Edit schedule").performClick()
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodes(hasContentDescription("Remind me about this payment")).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun theSheetOffersAReminderAboutThePayment() {
        val launcher = RecordingLauncher()
        val rule = aPayment()
        openTheSchedule(launcher, rule)
        compose.onNode(hasContentDescription("Remind me about this payment")).performClick()
        compose.waitForIdle()
        assertEquals(listOf(rule.id), launcher.asked.map { it.id })
    }

    @Test
    fun savingThePaymentThereTakesItsReminderAlong() {
        val launcher = RecordingLauncher()
        val rule = aPayment()
        openTheSchedule(launcher, rule)
        compose.onNodeWithText("Save changes").performClick()
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.waitForIdle()
            launcher.followed.isNotEmpty()
        }
        assertEquals(listOf(rule.id), launcher.followed.map { it.id })
    }
}
