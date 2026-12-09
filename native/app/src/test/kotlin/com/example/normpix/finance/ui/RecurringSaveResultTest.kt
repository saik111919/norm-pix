package com.example.normpix.finance.ui

import androidx.test.core.app.ApplicationProvider
import com.example.normpix.finance.data.FinanceDatabase
import com.example.normpix.finance.data.FinanceRepository
import com.example.normpix.finance.domain.Account
import com.example.normpix.finance.domain.AccountKind
import com.example.normpix.finance.domain.LoanTerms
import com.example.normpix.finance.domain.RecurrenceFrequency
import com.example.normpix.finance.domain.RecurringRule
import com.example.normpix.finance.domain.TransactionType
import com.example.normpix.finance.domain.emiFor
import com.example.normpix.reminders.RecurringReminders
import com.example.normpix.reminders.ReminderDrafts
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * What saving a repeating payment hands back is the payment as stored after its payments already due were recorded - the reminder
 * is made from it. A payment whose first is today is on to next month by then (its reminder must not ring tomorrow for the one
 * just recorded), and a single payment made today is over (it has no reminder to be given).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RecurringSaveResultTest {
    private val now = LocalDateTime.of(2026, 11, 16, 12, 0)
    private val today = now.toLocalDate().atStartOfDay()
    private lateinit var repo: FinanceRepository
    private lateinit var finance: FinanceController

    @BeforeTest
    fun setUp() {
        val database = FinanceDatabase(ApplicationProvider.getApplicationContext(), name = null, clock = { now })
        repo = FinanceRepository(database, clock = { now }, dispatcher = Dispatchers.Unconfined)
        finance = FinanceController(repo)
    }

    @AfterTest
    fun tearDown() = repo.close()

    private suspend fun bank(): Account = repo.saveAccount(
        Account(name = "HDFC Savings", kind = AccountKind.Bank, openingBalance = 50_000_000L, createdAt = now, updatedAt = now),
    )

    private suspend fun rent(accountId: Long, end: LocalDateTime? = null) = RecurringRule(
        type = TransactionType.Expense,
        amount = 15_000_00,
        accountId = accountId,
        categoryId = repo.categories().first { it.name == "Bills & utilities" && it.parentId == null }.id,
        payee = "Rent",
        frequency = RecurrenceFrequency.Monthly,
        startDate = today,
        endDate = end,
        nextDate = today,
        createdAt = now,
        updatedAt = now,
    )

    private val words = RecurringReminders.Words(title = "Rent", summary = "Every month · ₹15,000")

    @Test
    fun aPaymentWhoseFirstIsTodayComesBackOnToNextMonth_andItsReminderIsThen() = runBlocking {
        val saved = finance.saveRecurringRule(rent(bank().id!!))
        assertEquals(LocalDateTime.of(2026, 12, 16, 0, 0), saved.nextDate, "today's was recorded as it was saved")
        assertEquals(saved, repo.recurringRule(saved.id!!), "what is stored, not what was asked to be saved")

        val add = RecurringReminders.stepsAfterSave(saved, before = null, linked = emptyList(), words = words, now = now).single()
        val reminder = (add as RecurringReminders.Step.Add).reminder
        assertEquals(LocalDateTime.of(2026, 12, 16, 9, 0), reminder.dueAt, "next month's payment, not tomorrow morning")
        assertEquals(16, reminder.repeatRule.dayOfMonth)
    }

    @Test
    fun aSinglePaymentMadeTodayIsOverAndHasNoReminder() = runBlocking {
        val saved = finance.saveRecurringRule(rent(bank().id!!, end = today))
        assertTrue(saved.isFinished, "its one payment was recorded")
        assertTrue(
            RecurringReminders.stepsAfterSave(saved, before = null, linked = emptyList(), words = words, now = now).isEmpty(),
            "no reminder for a payment that is not coming",
        )
    }

    @Test
    fun aPaymentStartingLaterComesBackAsItWasAsked() = runBlocking {
        val later = LocalDateTime.of(2026, 12, 1, 0, 0)
        val saved = finance.saveRecurringRule(rent(bank().id!!).copy(startDate = later, nextDate = later))
        assertEquals(later, saved.nextDate)
        assertEquals(ReminderDrafts.morningIfDateOnly(later), ReminderDrafts.aboutRecurring(saved, "Rent", "", now).dueAt)
    }

    @Test
    fun aLoansEmisStartedOnTheDayOfAnEmiComeBackOnToTheNext() = runBlocking {
        val from = bank()
        val principal = 100_000_000L
        val terms = LoanTerms(principal, 900, 240, emiFor(principal, 900, 240), LocalDate.of(2026, 11, 16))
        val loan = repo.saveAccount(
            Account(name = "Home loan", kind = AccountKind.Loan, openingBalance = -principal, createdAt = now, updatedAt = now, loan = terms),
        )
        val rule = finance.startLoanEmis(loan.id!!, from.id!!)
        assertEquals(LocalDateTime.of(2026, 12, 16, 9, 0), rule.nextDate, "today's EMI, at nine, was recorded as it was started")
        assertEquals(rule, repo.recurringRule(rule.id!!))
        assertEquals(2, repo.snapshot().transactions.size, "today's EMI: the principal and the interest")
    }
}
