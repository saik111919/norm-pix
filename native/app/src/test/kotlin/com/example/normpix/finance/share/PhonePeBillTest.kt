package com.example.normpix.finance.share

import com.example.normpix.finance.domain.CurrencySpec
import com.example.normpix.finance.domain.TransactionType
import com.example.normpix.finance.share.PhoneReceipts.line
import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/** The layout of a PhonePe broadband bill, transcribed with stand-in customer, card and transaction details. */
internal val broadbandBill = listOf(
    line("Bill Payment Successful", 79, 19, 261, 32),
    line("08:58 pm on 18 Dec 2026", 79, 37, 229, 48),
    line("Broadband/Landline Success", 30, 84, 245, 98),
    line("BSNL Broadband/Landline -", 86, 118, 300, 132),
    line("₹726.21", 336, 118, 397, 132),
    line("Individual", 86, 138, 166, 151),
    line("Home - 0000000000", 86, 161, 226, 173),
    line("Bill Details", 70, 215, 143, 228),
    line("Customer Name : Sample Customer", 30, 250, 397, 262),
    line("Bill Number : TEST0000001", 30, 285, 397, 295),
    line("Bill Date : 04-Dec-2026", 30, 304, 397, 315),
    line("Payment Details", 70, 361, 184, 373),
    line("Bill Amount", 30, 397, 110, 409),
    line("+ ₹707", 357, 397, 397, 408),
    line("Service fee(inclusive of GST)", 30, 421, 230, 434),
    line("+ ₹5", 369, 421, 397, 433),
    line("Convenience fee(inclusive of GST)", 30, 447, 263, 459),
    line("+ ₹14.21", 350, 447, 397, 458),
    line("Total Amount", 30, 491, 131, 504),
    line("₹726.21", 336, 491, 397, 504),
    line("PhonePe Transaction ID", 30, 547, 180, 558),
    line("NB2612182058000000000000", 30, 568, 231, 581),
    line("Bharat Connect Transaction ID", 30, 602, 224, 613),
    line("PP00000000000001", 30, 623, 206, 636),
    line("Debited from", 30, 664, 107, 675),
    line("Cashback/PhonePe Gift Card", 86, 692, 310, 706),
    line("₹30", 367, 692, 397, 706),
    line("356188XXXXXXXX56", 86, 755, 260, 769),
    line("₹696.21", 336, 755, 397, 769),
    line("UPI Ref No : 012345678901", 86, 789, 285, 802),
    line("Powered by", 175, 847, 245, 858),
    line("UPI YES BANK", 177, 867, 246, 883),
)

class PhonePeBillTest {
    private val today = LocalDate.of(2026, 12, 20)
    private val note = "Cashback/PhonePe Gift Card used ₹30 · Ref 012345678901"
    private fun read(picture: PictureText) =
        assertIs<SharedTextReading.Draft>(PaymentAppReceipts.read("", picture, CurrencySpec.INR, today)).draft
    private fun read(lines: List<PictureLine>) = read(PictureText.fromLines(lines.reversed(), null))

    @Test
    fun theCardChargeIsTheExpenseAndTheCombinedBalanceStaysInTheNote() {
        val d = read(broadbandBill)
        assertEquals("PhonePe", d.app)
        assertEquals(69_621L, d.amount)
        assertEquals(emptyList(), d.ambiguousAmounts)
        assertEquals(note, d.note)
        assertEquals(SharedStatus.Completed, d.status)
        assertEquals(TransactionType.Expense, d.type)
        assertEquals("BSNL Broadband/Landline", d.counterparty)
        assertEquals("356188XXXXXXXX56", d.accountText)
        assertEquals(listOf(MaskedNumber("356188", "56")), d.maskedNumbers)
        assertEquals(SharedInstrument.Card, d.instrument)
        assertEquals(LocalDate.of(2026, 12, 18), d.date)
        assertEquals(LocalTime.of(20, 58), d.time)
    }

    @Test
    fun labelsAndNumbersOnSeparateLinesAlsoWorkForPastedText() {
        val raw = broadbandBill.joinToString("\n") { it.text }
        val pasted = assertIs<SharedTextReading.Draft>(SharedTransactionParser.read(raw, today = today)).draft
        for (d in listOf(read(PictureText(raw)), pasted)) {
            assertEquals(69_621L, d.amount)
            assertEquals(note, d.note)
        }
    }

    @Test
    fun theDebitCanAppearFirstAndRupeeMarksCanBeMisread() {
        val swapped = broadbandBill.map {
            val shift = when (it.top) { 692 -> 63; 755 -> -63; else -> 0 }
            it.copy(top = it.top + shift, bottom = it.bottom + shift)
        }
        for (lines in listOf(swapped, broadbandBill)) {
            for ((reward, debit) in listOf("₹30" to "₹696.21", "Z30" to "696.21", "730" to "7696.21", "30" to "Z696.21")) {
                val d = read(PhoneReceipts.raw(PhoneReceipts.raw(lines, "₹30", reward), "₹696.21", debit))
                assertEquals(69_621L, d.amount, debit)
                assertEquals(note, d.note, reward)
            }
        }
    }

    @Test
    fun noChargeIsInventedForACompleteRedemptionOrMissingDebit() {
        val noCard = broadbandBill.filterNot { it.top == 755 }
        assertNull(read(noCard).amount)
        val covered = read(PhoneReceipts.raw(noCard, "₹30", "₹726.21"))
        assertNull(covered.amount)
        assertEquals("Cashback/PhonePe Gift Card used ₹726.21 · Ref 012345678901", covered.note)
        val pending = read(PhoneReceipts.raw(broadbandBill, "Bill Payment Successful", "Bill Payment Pending"))
        assertEquals(SharedStatus.Pending, pending.status)
        assertNull(pending.rewardUsage)
    }

    @Test
    fun aDroppedRewardFigureCanBeRecoveredFromTheFinalTotalAndTheOnlyCard() {
        val missed = broadbandBill.filterNot { it.text == "₹30" }
            .map { it.copy(text = it.text.replace('₹', '?')) }
        val d = read(missed)
        assertEquals(69_621L, d.amount)
        assertEquals(note, d.note)
        assertNull(read(missed.filterNot { it.top == 491 }).rewardUsage)
        assertNull(read(missed + line("Wallet ₹20", 87, 720, 262, 735)).rewardUsage)
        val extra = read(missed + line("Rewards used ₹10", 87, 720, 262, 735))
        assertEquals(RewardUsage(rewards = 1_000), extra.rewardUsage)
        assertEquals(69_621L, extra.amount)
    }

    @Test
    fun theFinalTotalCanAlsoLoseItsRupeeMark() {
        val bare = broadbandBill.map { it.copy(text = it.text.removePrefix("₹")) }
        for ((gift, bank) in listOf("30" to "696.21", "730" to "7696.21")) {
            val d = read(PhoneReceipts.raw(PhoneReceipts.raw(bare, "30", gift), "696.21", bank))
            assertEquals(69_621L, d.amount)
            assertEquals(note, d.note)
        }
    }

    @Test
    fun anUnusedBalanceDoesNotCreateARewardNote() {
        val lines = PhoneReceipts.raw(broadbandBill, "₹696.21", "₹726.21")
        val d = read(PhoneReceipts.raw(lines, "₹30", "₹0"))
        assertEquals(72_621L, d.amount)
        assertNull(d.rewardUsage)
        assertEquals("Ref 012345678901", d.note)
    }

    @Test
    fun aRegularBillWithoutRedemptionKeepsItsFullDebitAndThePaymentDateOnly() {
        val lines = broadbandBill.filterNot { it.top == 692 || it.top == 37 }
        val d = read(PhoneReceipts.raw(lines, "₹696.21", "₹726.21"))
        assertEquals(72_621L, d.amount)
        assertNull(d.rewardUsage)
        assertNull(d.date)
    }
}
