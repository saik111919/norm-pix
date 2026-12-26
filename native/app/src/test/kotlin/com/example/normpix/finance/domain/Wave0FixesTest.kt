package com.example.normpix.finance.domain

import com.example.normpix.finance.data.FinanceDatabase
import com.example.normpix.finance.data.FinanceRepository
import com.example.normpix.wallet.CardsTransfer
import com.example.normpix.wallet.passes.PassCodeFormat
import com.example.normpix.wallet.passes.PassKind
import com.example.normpix.wallet.passes.StoredPass
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Wave0FixesTest {
    private val now = LocalDateTime.of(2026, 12, 10, 12, 0)

    @Test
    fun `cardBillTarget does not flag Credit card EMI as a credit card bill payment`() {
        val card = Account(
            id = 2L,
            name = "HDFC Regalia",
            kind = AccountKind.Card,
            openingBalance = 0L,
            createdAt = now,
            updatedAt = now,
            bankKey = "hdfc",
        )
        assertNull(cardBillTarget("Credit card EMI", listOf(card), paidFrom = 1L) { null })
        assertNull(cardBillTarget("HDFC Credit Card EMI instalment", listOf(card), paidFrom = 1L) { "hdfc" })
        assertNotNull(cardBillTarget("HDFC Credit Card bill payment", listOf(card), paidFrom = 1L) { "hdfc" })
    }

    @Test
    fun `forecast routes credit-card-funded EMI transfers into the card bill and billsCalendar avoids double-counting`() {
        val bank = Account(id = 1L, name = "SBI", kind = AccountKind.Bank, openingBalance = 100_000_00L, createdAt = now, updatedAt = now)
        val card = Account(
            id = 2L,
            name = "HDFC Card",
            kind = AccountKind.Card,
            openingBalance = 0L,
            createdAt = now,
            updatedAt = now,
            statementDay = 15,
            dueDay = 25,
        )
        val loan = Account(
            id = 3L,
            name = "Laptop EMI",
            kind = AccountKind.Loan,
            openingBalance = -60_000_00L,
            createdAt = now,
            updatedAt = now,
            loan = LoanTerms(60_000_00L, 0, 6, 10_000_00L, LocalDate.of(2026, 12, 12)),
        )
        val rule = emiRule(loan, fromAccountId = card.id!!, firstIndex = 0, lastDay = LocalDate.of(2027, 5, 12), now = now).copy(id = 10L)
        val today = LocalDate.of(2026, 12, 10)
        val facts = ForecastFacts(
            today = today,
            accounts = listOf(bank, card, loan),
            balances = mapOf(1L to 100_000_00L, 2L to 0L, 3L to -60_000_00L),
            rules = listOf(rule),
            upcoming = emptyList(),
            cards = listOf(CardFacts(card, bill = null, owedNow = 0L)),
            everydayTotal = 0L,
        )
        val forecast = buildForecast(facts, end = LocalDate.of(2027, 1, 5), everyday = false)
        // EMI hits card on Dec 12 (before statement Dec 15) -> lands on card bill due Dec 25!
        val billItem = forecast.items.firstOrNull { it.source == ForecastSource.CardBill && it.date == LocalDate.of(2026, 12, 25) }
        assertNotNull(billItem, "CC-funded EMI transfer must appear on the card's bill due date in Forecast")
        assertEquals(-10_000_00L, billItem.effect)

        // In BillsCalendar, the same CC-funded EMI transfer must not add to due directly (it lands on the card bill).
        val cal = billsMonth(
            CalendarFacts(
                today = today,
                accounts = listOf(bank, card, loan),
                rules = listOf(rule),
                upcoming = emptyList(),
                bills = emptyList(),
                reminders = emptyList(),
            ),
            java.time.YearMonth.of(2026, 12),
        )
        assertEquals(0L, cal.due)
    }

    @Test
    fun `turning off loan on an account deletes its orphaned auto-EMI rule`() = runBlocking<Unit> {
        val db = FinanceDatabase(RuntimeEnvironment.getApplication(), name = null, clock = { now })
        val repo = FinanceRepository(db, dispatcher = Dispatchers.Unconfined, clock = { now })
        try {
            val bank = repo.saveAccount(Account(name = "SBI", kind = AccountKind.Bank, openingBalance = 50_000_00L, createdAt = now, updatedAt = now))
            val loan = repo.saveAccount(
                Account(
                    name = "Gadget",
                    kind = AccountKind.Other,
                    openingBalance = -12_000_00L,
                    createdAt = now,
                    updatedAt = now,
                    loan = LoanTerms(12_000_00L, 0, 6, 2_000_00L, LocalDate.of(2026, 12, 15)),
                ),
            )
            repo.startLoanEmis(loan.id!!, bank.id!!)
            assertNotNull(repo.emiRuleOf(loan.id))

            // Turning off "This is a loan" must also remove the active auto-EMI rule.
            repo.saveAccount(loan.copy(loan = null, updatedAt = now))
            assertTrue(repo.recurringRules().isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun `CardsTransfer fileVersion distinguishes v1 cards-only from v2 passes files without decrypting`() {
        val pass = StoredPass(
            id = "p1",
            kind = PassKind.Loyalty,
            name = "Metro",
            number = "12345678",
            format = PassCodeFormat.Code128,
            colorIndex = 1,
            createdAt = now,
            updatedAt = now,
        )
        val v1 = CardsTransfer.encode(emptyList(), "password123".toCharArray(), now, iterations = 10_000)
        val v2 = CardsTransfer.encode(emptyList(), "password123".toCharArray(), now, iterations = 10_000, passes = listOf(pass))
        assertEquals(1, CardsTransfer.fileVersion(v1))
        assertEquals(2, CardsTransfer.fileVersion(v2))
        assertNull(CardsTransfer.fileVersion("""{"format":"other","version":2}"""))
    }
}
