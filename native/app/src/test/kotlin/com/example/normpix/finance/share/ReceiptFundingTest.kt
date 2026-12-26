package com.example.normpix.finance.share

import com.example.normpix.finance.domain.CurrencySpec
import com.example.normpix.finance.domain.TransactionType
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class ReceiptFundingTest {
    private val today = LocalDate.of(2026, 12, 20)
    private fun text(raw: String) = assertIs<SharedTextReading.Draft>(SharedTransactionParser.read(raw, today = today)).draft
    private fun picture(picture: PictureText, caption: String = "") =
        assertIs<SharedTextReading.Draft>(PaymentAppReceipts.read(caption, picture, CurrencySpec.INR, today)).draft

    @Test
    fun bankDebitTakesPrecedenceOverMerchantTotal() {
        val d = text("Paid ₹500 to Swiggy. Cashback used ₹50. ₹450 debited from HDFC Bank A/c XX1234. UTR 123456789012")
        assertEquals(45_000L, d.amount)
        assertEquals(emptyList(), d.ambiguousAmounts)
        assertEquals(TransactionType.Expense, d.type)
        assertEquals("Swiggy", d.counterparty)
        assertEquals(listOf(MaskedNumber("", "1234")), d.maskedNumbers)
        assertEquals("Cashback used ₹50 · Ref 123456789012", d.note)
    }

    @Test
    fun grossMinusDistinctRedemptionsInPaise() {
        val d = text("Payment successful\nOrder total ₹1,250.50\nCashback applied -₹40.25\nRewards redeemed\nRs. 10\nCashback applied -₹40.25")
        assertEquals(120_025L, d.amount)
        assertEquals("Cashback used ₹40.25 · Rewards used ₹10", d.note)
        assertEquals(9_500L, text("Paid ₹100 including ₹5 cashback").amount)
        assertEquals(9_500L, text("Paid ₹100 to Cafe including ₹5 cashback").amount)
        assertEquals(9_500L, text("Total ₹100. Used ₹5 in rewards.").amount)
        assertEquals(9_500L, text("Total 100 INR\nCashback used 5 INR").amount)
        assertEquals(9_500L, text("Total ₹100 Cashback used ₹5").amount)
        assertEquals(9_500L, text("Total ₹100\nPaid via cashback ₹5\nFrom bank ₹95").amount)
    }

    @Test
    fun labelsAndValuesCanWrapInsideAMultiFieldLine() {
        for (separator in listOf("\n", "; ", ". ", " | ", ", ")) {
            val fields = listOf("Total ₹100.00", "Rewards redeemed\nINR 5.25", "Debited from bank\n₹94.75")
            for (first in fields.indices) for (second in fields.indices) {
                if (first == second) continue
                val order = listOf(fields[first], fields[second], fields[3 - first - second])
                val draft = text("Paid to Cafe\n" + order.joinToString(separator))
                assertEquals(9475L, draft.amount, order.toString())
                assertEquals(RewardUsage(rewards = 525), draft.rewardUsage)
            }
        }
    }

    @Test
    fun neverSubtractAgainFromNetPayment() {
        for (label in listOf("You paid", "Amount paid", "Paid from bank", "Debited", "Net amount", "Total paid")) {
            val d = text("Payment successful\n$label ₹95\n₹5 cashback used")
            assertEquals(9_500L, d.amount, label)
            assertEquals(RewardUsage(cashback = 500), d.rewardUsage, label)
        }
    }

    @Test
    fun anUnqualifiedBenefitRequiresAReconcilingDebit() {
        assertEquals(RewardUsage(cashback = 500), text("Paid ₹100 to Cafe\nHDFC Bank XX1234 ₹95\nCashback ₹5").rewardUsage)
        assertNull(text("Paid ₹100 to Cafe\nCashback ₹5").rewardUsage)
        assertNull(text("Paid ₹100 to Cafe\nHDFC Bank XX1234 ₹95\nCashback earned ₹5").rewardUsage)
    }

    @Test
    fun aPendingRewardDoesNotChangeThePaymentStatus() {
        val d = text("Paid ₹100 to Cafe. ₹5 cashback will be credited in 3 days. Ref 123456789012")
        assertEquals(SharedStatus.Completed, d.status)
        assertEquals("Cafe", d.counterparty)
        assertEquals("Ref 123456789012", d.note)
        val separate = text("Total ₹500\nCashback used: 10.00\nBank payment ₹490\nRewards refunded ₹50")
        assertEquals(49_000L, separate.amount)
        assertEquals("Cashback used ₹10", separate.note)
        assertEquals(TransactionType.Expense, separate.type)
    }

    @Test
    fun noArithmeticWhenOtherAdjustmentsMayChangeTheTotal() {
        for (extra in listOf("Convenience fee ₹2", "Discount ₹5", "Gift card ₹20", "₹20 from gift card",
            "Paid via wallet ₹20", "GST ₹2", "Convenience fee\n₹2")) {
            val raw = "Payment successful\nTotal ₹100\nRewards used ₹10\n$extra"
            assertNull(text(raw).amount, extra)
            assertEquals(9_200L, text("$raw\nDebited ₹92").amount, extra)
        }
    }

    @Test
    fun anOutstandingBalanceCannotOverrideTheCurrentCharge() {
        val raw = "Payment successful\nTotal ₹500\nCashback used ₹50\nCredit Card outstanding ₹5000"
        assertEquals(45_000L, text(raw).amount)
        assertEquals(45_200L, text("$raw\nConvenience fee ₹2\nDebited by 452.00").amount)
        assertNull(text("$raw\nDebited by 0.00").amount)
    }

    @Test
    fun pointsAreNeverConvertedToMoney() {
        val d = text("Paid to Cafe\nTotal ₹100\n250 reward points redeemed\nBank account ₹95")
        assertEquals(9_500L, d.amount)
        assertEquals("Reward points used 250", d.note)
        assertNull(text("Payment successful\nTotal ₹100\n250 reward points redeemed").amount)
    }

    @Test
    fun noPositiveDebitWhenFullyCoveredOrUncertain() {
        for (split in listOf("Cashback used ₹100", "Rewards used ₹150", "Cashback used ₹5\nBank debit ₹0.00",
            "Cashback used ₹5\nDebited ₹95\nDebited ₹96", "Rewards used ₹5\nRewards used ₹9")) {
            assertNull(text("Payment successful\nTotal ₹100\n$split").amount, split)
        }
    }

    @Test
    fun noDiscountForOffersFutureEarningsOrNegation() {
        for (line in listOf("You won ₹5 cashback", "Cashback earned ₹5", "Earn 3% cashback", "Use ₹5 cashback next time",
            "Rewards available ₹5", "Cashback not used ₹5", "Reward points earned 200", "Rewards used 5%")) {
            val d = text("Paid ₹100 to Cafe\n$line")
            assertEquals(10_000L, d.amount, line)
            assertNull(d.rewardUsage, line)
        }
    }

    @Test
    fun refundsIncomeAndIncompleteOrForeignPaymentsAreNotAdjusted() {
        for (first in listOf("₹100 received from Cafe", "Refund of ₹100", "Payment failed ₹100", "Pending payment ₹100",
            "Payment request ₹100", "Paid USD 100")) {
            val d = text("$first\nCashback used ₹5")
            assertNull(d.rewardUsage, first)
            if ("USD" in first) assertEquals("USD", d.foreignCurrency) else assertEquals(10_000L, d.amount, first)
        }
    }

    @Test
    fun adsAndOtherBalancesCannotTurnIntoPayments() {
        val ad = "Paid ₹99 to Cafe\nCashback earned\n₹10\nCashback will be credited tomorrow"
        val d = text(ad)
        assertEquals(9_900L, d.amount)
        assertEquals(SharedStatus.Completed, d.status)
        assertEquals(TransactionType.Expense, d.type)
        assertNull(d.rewardUsage)
        assertNull(text("Paid ₹100 to Cafe\nNot you? Call 9999999999\nCashback used ₹5").rewardUsage)
        assertEquals(25_000L, text("Savings account debited ₹250").amount)
        assertEquals(SharedStatus.Failed, text("Payment cancelled ₹250").status)
        assertEquals(SharedStatus.Failed, picture(PictureText("PhonePe\nPayment cancelled\nPaid to\nCafe ₹250")).status)
    }

    @Test
    fun rewardsInColumnsAndBadgesStayOutOfTheMessage() {
        val d = picture(PictureText("Paytm\nPaid Successfully\n₹100\nRupees One Hundred Only\nLunch\nRewards used\n₹10\nTo: Cafe\nFrom: HDFC Bank - 1234\nDebited ₹90"))
        assertEquals("Lunch", d.message)
        assertEquals("Lunch · Rewards used ₹10", d.note)
        assertEquals(9000L, d.amount)
    }

    @Test
    fun phonePeUsesBankRowAndPreservesAccountAndReference() {
        val lines = PhoneReceipts.raw(PhoneReceipts.phonePeTen, "10", "₹8") + listOf(
            PhoneReceipts.line("Cashback used", 212, 865, 590, 890),
            PhoneReceipts.line("₹2", 952, 864, 1014, 890),
        )
        val d = picture(PictureText.fromLines(lines.reversed(), null), "Paid ₹10 to Asha Verma")
        assertEquals("PhonePe", d.app)
        assertEquals(800L, d.amount)
        assertEquals("Asha Verma", d.counterparty)
        assertEquals("Cashback used ₹2 · Ref 223456789012", d.note)
        assertEquals(listOf(MaskedNumber("", "1234")), d.maskedNumbers)
    }

    @Test
    fun allReadersApplyTheBreakdownAfterReadingTheirOwnLayout() {
        for (brand in listOf("Google Pay", "BHIM", "Amazon Pay", "Navi", "Kredit.Pe", "Paid via CRED", "PayZapp", "Paytm", "Other")) {
            val d = picture(PictureText("$brand\nPaid Successfully\n₹500\nRupees Five Hundred Only\nTo: Cafe\nRewards used ₹50\nPaid via UPI ₹450", "₹500"))
            assertEquals(45_000L, d.amount, brand)
            assertEquals(RewardUsage(rewards = 5_000), d.rewardUsage, brand)
        }
    }
}
