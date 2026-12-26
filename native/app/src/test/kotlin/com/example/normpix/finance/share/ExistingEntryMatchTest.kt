package com.example.normpix.finance.share

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import com.example.normpix.finance.domain.Account
import com.example.normpix.finance.domain.AccountKind
import com.example.normpix.finance.domain.CurrencySpec
import com.example.normpix.finance.domain.FinanceTransaction
import com.example.normpix.finance.domain.MoneyFormatter
import com.example.normpix.finance.domain.RecurrenceFrequency
import com.example.normpix.finance.domain.RecurringRule
import com.example.normpix.finance.domain.TransactionType
import com.example.normpix.finance.ui.PictureEdit
import com.example.normpix.testing.TestEnvironment
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDateTime
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Matching shared receipts to existing entries — including auto-recorded recurring bills whose
 * timestamp is midnight or whose net debit changed with cashback — plus note merging, update
 * planning, and undoable picture attachment.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExistingEntryMatchTest {
    private val env = TestEnvironment(prefsName = "existing_entry_match_test")
    private val finance = env.container.finance
    private val repository = finance.repository
    private val money = MoneyFormatter(CurrencySpec.INR)
    private val now = LocalDateTime.of(2026, 12, 21, 11, 0)
    private val keptDir = File(env.context.filesDir, "pictures")

    @After
    fun tearDown() {
        env.close()
        keptDir.deleteRecursively()
        File(env.context.cacheDir, "picture-drafts").deleteRecursively()
    }

    private fun categoryId(name: String): Long = finance.state.value.categories.first { it.name == name }.id!!

    private fun account(name: String, kind: AccountKind = AccountKind.Bank, bankKey: String? = null, ending: String? = null): Account =
        runBlocking {
            finance.saveAccount(
                Account(name = name, kind = kind, bankKey = bankKey, numberEnding = ending, createdAt = now, updatedAt = now),
            )
        }

    private fun recurringRule(
        amount: Long,
        payee: String?,
        at: LocalDateTime,
        frequency: RecurrenceFrequency = RecurrenceFrequency.Monthly,
        categoryId: Long = categoryId("Broadband"),
        accountId: Long = finance.state.value.defaultAccount!!.id!!,
        note: String? = null,
    ): RecurringRule = runBlocking {
        finance.saveRecurringRule(
            RecurringRule(
                type = TransactionType.Expense,
                amount = amount,
                accountId = accountId,
                categoryId = categoryId,
                frequency = frequency,
                startDate = at,
                nextDate = at.plusMonths(1),
                payee = payee,
                note = note,
                createdAt = at,
                updatedAt = at,
            ),
        )
    }

    private fun saveTx(
        amount: Long,
        at: LocalDateTime,
        payee: String?,
        note: String? = null,
        recurringId: Long? = null,
        categoryId: Long = categoryId("Broadband"),
        accountId: Long = finance.state.value.defaultAccount!!.id!!,
        picture: String? = null,
        splitGroup: String? = null,
        type: TransactionType = TransactionType.Expense,
        toAccountId: Long? = null,
    ): FinanceTransaction = runBlocking {
        finance.saveTransaction(
            FinanceTransaction(
                type = type,
                amount = amount,
                accountId = accountId,
                toAccountId = toAccountId,
                categoryId = if (type == TransactionType.Transfer) null else categoryId,
                occurredAt = at,
                payee = if (type == TransactionType.Transfer) null else payee,
                note = note,
                recurringId = recurringId,
                createdAt = at,
                updatedAt = at,
                picture = picture,
                splitGroup = splitGroup,
            ),
        )
    }

    private fun stagedDraft(tag: String): File = runBlocking {
        val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val bytes = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val uri = Uri.parse("content://com.example.test/$tag.png")
        shadowOf(env.context.contentResolver).registerInputStreamSupplier(uri) { ByteArrayInputStream(bytes) }
        assertNotNull(finance.pictures!!.stage(uri))
    }

    // --------------------------------------------------------- payee matching

    @Test
    fun `payee matching accepts whole-word biller names and rejects generic or short fragments`() {
        assertTrue(ExistingEntryMatch.payeesMatch("BSNL Broadband", "BSNL Broadband/Landline"))
        assertTrue(ExistingEntryMatch.payeesMatch("bsnl", "BSNL Broadband/Landline"))
        assertTrue(ExistingEntryMatch.payeesMatch("Airtel", "Airtel Postpaid"))
        assertTrue(ExistingEntryMatch.payeesMatch("Netflix", "NETFLIX INDIA"))
        assertFalse(ExistingEntryMatch.payeesMatch("Swiggy", "Zomato"))
        assertFalse(ExistingEntryMatch.payeesMatch("Air", "Airtel"))
        assertFalse(ExistingEntryMatch.payeesMatch("A", "Amazon"))
        assertFalse(ExistingEntryMatch.payeesMatch("Pay", "Paytm"))
        assertFalse(ExistingEntryMatch.payeesMatch("Bill", "BSNL Bill"))
        assertFalse(ExistingEntryMatch.payeesMatch("Payment", "Electricity Payment"))
    }

    // ---------------------------------------------------------- note merging

    @Test
    fun `note merging appends missing segments without repeating text or references`() {
        assertEquals(
            "Cashback/PhonePe Gift Card used ₹30 · Ref 012345678901",
            ExistingEntryMatch.mergeNotes(null, "Cashback/PhonePe Gift Card used ₹30 · Ref 012345678901"),
        )
        assertEquals(
            "Home fiber · Cashback used ₹30 · Ref 012345678901",
            ExistingEntryMatch.mergeNotes("Home fiber", "Cashback used ₹30 · Ref 012345678901"),
        )
        assertEquals(
            "Home fiber · Ref 012345678901",
            ExistingEntryMatch.mergeNotes("Home fiber · Ref 012345678901", "ref 012345678901"),
        )
        assertEquals(
            "Home fiber · Ref 012345678901 · Cashback used ₹30",
            ExistingEntryMatch.mergeNotes("Home fiber · Ref 012345678901", "Cashback used ₹30 · Ref 012345678901"),
        )
    }

    // ------------------------------------------------------ recurring matching

    @Test
    fun `midnight recurring bill matches same-day PhonePe receipt with cashback debit`() {
        val midnight = LocalDateTime.of(2026, 12, 21, 0, 0)
        val rule = recurringRule(amount = 72_621, payee = "BSNL Broadband", at = midnight)
        val recurringTx = saveTx(amount = 72_621, at = midnight, payee = "BSNL Broadband", recurringId = rule.id)

        val draft = ParsedTransactionDraft(
            amount = 69_621,
            type = TransactionType.Expense,
            kind = SharedKind.Payment,
            counterparty = "BSNL Broadband/Landline",
            date = midnight.toLocalDate(),
            time = java.time.LocalTime.of(10, 42),
            reference = "012345678901",
            rewardUsage = RewardUsage(cashbackOrGiftCard = 3_000),
        )
        val prefill = runBlocking { SharedTransactionImport.prefill(draft, "BSNL Broadband", finance.state.value.toImportContext(), repository, now) }

        assertEquals(recurringTx.id, prefill.existingMatch?.id)
        assertTrue(prefill.existingMatchIsRecurring)
        assertEquals(72_621L, prefill.grossAmount)
        assertTrue(prefill.notices.any { it.attention && "recurring entry" in it.text })
    }

    @Test
    fun `monthly recurring bill matches within 3 days while daily recurring matches only same day`() {
        val day18 = LocalDateTime.of(2026, 12, 18, 0, 0)
        val monthly = recurringRule(amount = 50_000, payee = "Airtel", at = day18, frequency = RecurrenceFrequency.Monthly)
        val monthlyTx = saveTx(amount = 50_000, at = day18, payee = "Airtel", recurringId = monthly.id)

        val day20 = LocalDateTime.of(2026, 12, 20, 8, 0)
        val daily = recurringRule(amount = 6_000, payee = "Milk", at = day20, frequency = RecurrenceFrequency.Daily)
        saveTx(amount = 6_000, at = day20, payee = "Milk", recurringId = daily.id)

        runBlocking {
            // Paid 3 days after the monthly rule ran: matches.
            val hit = ExistingEntryMatch.findMatch(
                repository, TransactionType.Expense, 50_000, null, LocalDateTime.of(2026, 12, 21, 15, 0),
                "Airtel Postpaid", "999888777666", categoryId("Broadband"), null, timeKnown = true,
            )
            assertEquals(monthlyTx.id, hit?.transaction?.id)

            // Paid 4 days later: outside the 3-day window.
            val tooFar = ExistingEntryMatch.findMatch(
                repository, TransactionType.Expense, 50_000, null, LocalDateTime.of(2026, 12, 22, 15, 0),
                "Airtel Postpaid", "999888777666", categoryId("Broadband"), null, timeKnown = true,
            )
            assertNull(tooFar)

            // Yesterday's daily rule must not match today's milk payment.
            val wrongDay = ExistingEntryMatch.findMatch(
                repository, TransactionType.Expense, 6_000, null, LocalDateTime.of(2026, 12, 21, 8, 15),
                "Milk", "111222333444", categoryId("Broadband"), null, timeKnown = true,
            )
            assertNull(wrongDay)
        }
    }

    @Test
    fun `existing recurring entry with a different reference or EMI split note does not match`() {
        val midnight = LocalDateTime.of(2026, 12, 21, 0, 0)
        val rule = recurringRule(amount = 72_621, payee = "BSNL Broadband", at = midnight)
        saveTx(amount = 72_621, at = midnight, payee = "BSNL Broadband", note = "Ref 111111111111", recurringId = rule.id)

        val emiRule = recurringRule(amount = 64_972, payee = "HDFC Home Loan", at = midnight)
        saveTx(amount = 64_972, at = midnight, payee = "HDFC Home Loan", note = "EMI Dec 2026 - interest", recurringId = emiRule.id)

        runBlocking {
            // Different reference proves it is a separate payment.
            val diffRef = ExistingEntryMatch.findMatch(
                repository, TransactionType.Expense, 72_621, null, LocalDateTime.of(2026, 12, 21, 14, 0),
                "BSNL Broadband", "222222222222", categoryId("Broadband"), null, timeKnown = true,
            )
            assertNull(diffRef)

            // Fuzzy amount matching must never collide with an EMI interest half-entry.
            val emiHit = ExistingEntryMatch.findMatch(
                repository, TransactionType.Expense, 89_972, null, LocalDateTime.of(2026, 12, 21, 14, 0),
                "HDFC Home Loan", "333333333333", categoryId("Broadband"), null, timeKnown = true,
            )
            assertNull(emiHit)
        }
    }

    // -------------------------------------------------------- update planning

    @Test
    fun `planUpdate enables one-tap attach when amount and account match, and requires review on cashback or existing photo`() {
        val defaultAcc = finance.state.value.defaultAccount!!
        val card = account("HDFC Card", AccountKind.Card, "hdfc", "1234")
        val midnight = LocalDateTime.of(2026, 12, 21, 0, 0)
        val existing = FinanceTransaction(
            id = 42,
            type = TransactionType.Expense,
            amount = 72_621,
            accountId = defaultAcc.id!!,
            categoryId = categoryId("Broadband"),
            occurredAt = midnight,
            payee = "BSNL Broadband",
            note = "Home fiber",
            recurringId = 7,
            createdAt = midnight,
            updatedAt = midnight,
        )

        // Exact same amount & no conflicting account -> quick attach.
        val sameAmountPrefill = SharedTransactionPrefill(
            type = TransactionType.Expense,
            amount = 72_621,
            payee = "BSNL Broadband/Landline",
            note = "Ref 012345678901",
            occurredAt = LocalDateTime.of(2026, 12, 21, 10, 42),
            timeRead = true,
            accountId = defaultAcc.id,
        )
        val quickPlan = ExistingEntryMatch.planUpdate(existing, sameAmountPrefill, hasPicture = true, listOf(defaultAcc, card), money, now)
        assertTrue(quickPlan.canQuickAttach)
        assertFalse(quickPlan.needsReview)
        assertEquals("BSNL Broadband", quickPlan.updated.payee)
        assertEquals("Home fiber · Ref 012345678901", quickPlan.updated.note)
        assertEquals(LocalDateTime.of(2026, 12, 21, 10, 42), quickPlan.updated.occurredAt)
        assertEquals(7L, quickPlan.updated.recurringId)

        // Cashback lowered the debit & receipt matched another account -> needs review.
        val cashbackPrefill = sameAmountPrefill.copy(
            amount = 69_621,
            accountId = card.id,
            note = "Cashback/PhonePe Gift Card used ₹30 · Ref 012345678901",
        )
        val reviewPlan = ExistingEntryMatch.planUpdate(existing, cashbackPrefill, hasPicture = true, listOf(defaultAcc, card), money, now)
        assertFalse(reviewPlan.canQuickAttach)
        assertTrue(reviewPlan.needsReview)
        assertEquals(69_621L, reviewPlan.updated.amount)
        assertEquals(card.id, reviewPlan.updated.accountId)
        assertTrue(reviewPlan.changes.any { "₹726.21 → ₹696.21" in it })
        assertTrue(reviewPlan.changes.any { "HDFC Card" in it })

        // Already has a receipt picture -> never blind-overwrites.
        val withPic = existing.copy(picture = "pic-00000000-0000-0000-0000-000000000001.jpg")
        val replacePlan = ExistingEntryMatch.planUpdate(withPic, sameAmountPrefill, hasPicture = true, listOf(defaultAcc, card), money, now)
        assertTrue(replacePlan.replacesPicture)
        assertTrue(replacePlan.needsReview)
        assertFalse(replacePlan.canQuickAttach)

        // Split payment -> picture only, never touches amount or note.
        val split = existing.copy(splitGroup = "group-1")
        val splitPlan = ExistingEntryMatch.planUpdate(split, cashbackPrefill, hasPicture = true, listOf(defaultAcc, card), money, now)
        assertTrue(splitPlan.isSplit)
        assertTrue(splitPlan.canQuickAttach)
        assertEquals(existing.amount, splitPlan.updated.amount)
        assertEquals(existing.note, splitPlan.updated.note)

        // Text-only share with no changes -> no redundant action card.
        val noOpPrefill = SharedTransactionPrefill(
            type = TransactionType.Expense,
            amount = 72_621,
            payee = "BSNL Broadband",
            note = "Home fiber",
            occurredAt = midnight,
            timeRead = true,
            accountId = defaultAcc.id,
        )
        val noOpPlan = ExistingEntryMatch.planUpdate(existing.copy(recurringId = null), noOpPrefill, hasPicture = false, listOf(defaultAcc, card), money, now)
        assertFalse(noOpPlan.hasAction)
    }

    // --------------------------------------------------- undoable attach save

    @Test
    fun `saveTransactionUndoably attaches a picture, restores on undo, and cleans up abandoned files on settle`() {
        val tx = saveTx(amount = 72_621, at = now, payee = "BSNL Broadband")
        val draft = stagedDraft("attach1")

        runBlocking {
            val undo = finance.saveTransactionUndoably(tx.copy(note = "Ref 012345678901"), PictureEdit.Attach(draft))
            val attached = assertNotNull(repository.transactionById(tx.id!!))
            val picName = assertNotNull(attached.picture)
            assertEquals("Ref 012345678901", attached.note)
            assertTrue(finance.pictures!!.exists(picName))

            // Undo restores the transaction without a picture, and settle removes the newly kept file.
            assertTrue(finance.undo(undo))
            finance.settle(undo)
            val restored = assertNotNull(repository.transactionById(tx.id))
            assertNull(restored.picture)
            assertNull(restored.note)
            assertFalse(finance.pictures.exists(picName))
        }
    }
}
