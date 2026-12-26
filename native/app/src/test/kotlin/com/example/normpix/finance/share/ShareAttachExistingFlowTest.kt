package com.example.normpix.finance.share

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.normpix.finance.data.TransactionQuery
import com.example.normpix.finance.domain.Account
import com.example.normpix.finance.domain.AccountKind
import com.example.normpix.finance.domain.FinanceTransaction
import com.example.normpix.finance.domain.RecurrenceFrequency
import com.example.normpix.finance.domain.RecurringRule
import com.example.normpix.finance.domain.SplitPart
import com.example.normpix.finance.domain.TransactionType
import com.example.normpix.finance.ui.PictureEdit
import com.example.normpix.testing.OverlayHarness
import com.example.normpix.testing.TestEnvironment
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDateTime
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * End-to-end flows for attaching a shared receipt to an already-recorded transaction (recurring bills,
 * cashback-adjusted bills, already-attached receipts, and split payments) right inside the share overlay.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShareAttachExistingFlowTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var env = TestEnvironment(prefsName = "share_attach_existing_test")
    private var overlay = OverlayHarness(compose, env)
    private val finance get() = env.container.finance
    private val keptDir get() = File(env.context.filesDir, "pictures")
    private var served = 0

    @After
    fun tearDown() {
        val kept = keptDir
        val drafts = File(env.context.cacheDir, "picture-drafts")
        env.close()
        kept.deleteRecursively()
        drafts.deleteRecursively()
    }

    private fun usePictures(reader: SharedPictureReader) {
        env.close()
        env = TestEnvironment(prefsName = "share_attach_existing_test", pictures = reader)
        overlay = OverlayHarness(compose, env)
    }

    private fun receiptPicture(): Uri {
        val bitmap = Bitmap.createBitmap(360, 640, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val bytes = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val uri = Uri.parse("content://com.example.payments/receipt-${served++}.png")
        shadowOf(env.context.contentResolver).registerInputStreamSupplier(uri) { ByteArrayInputStream(bytes) }
        return uri
    }

    private fun waitFor(text: String, substring: Boolean = false) {
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
    }

    private fun waitGone(text: String) {
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty()
        }
        compose.waitForIdle()
    }

    private fun stored(): List<FinanceTransaction> =
        runBlocking { finance.repository.transactions(TransactionQuery(), limit = 20).items }

    private fun categoryId(name: String): Long = finance.state.value.categories.first { it.name == name }.id!!

    private fun amountField() = compose.onNodeWithContentDescription("Amount in INR")

    private fun createRecurringEntry(
        amount: Long,
        payee: String,
        at: LocalDateTime,
        category: String = "Broadband",
        accountId: Long = finance.state.value.defaultAccount!!.id!!,
        note: String? = null,
    ): FinanceTransaction = runBlocking {
        val rule = finance.saveRecurringRule(
            RecurringRule(
                type = TransactionType.Expense,
                amount = amount,
                accountId = accountId,
                categoryId = categoryId(category),
                frequency = RecurrenceFrequency.Monthly,
                startDate = at,
                nextDate = at.plusMonths(1),
                payee = payee,
                note = note,
                createdAt = at,
                updatedAt = at,
            ),
        )
        finance.saveTransaction(
            FinanceTransaction(
                type = TransactionType.Expense,
                amount = amount,
                accountId = accountId,
                categoryId = categoryId(category),
                occurredAt = at,
                payee = payee,
                note = note,
                recurringId = rule.id,
                createdAt = at,
                updatedAt = at,
            ),
        )
    }

    @Test
    fun oneTapAttachAddsReceiptToRecurringEntryAndSupportsUndo() {
        val text = "Paid to\nTransaction Successful\n10:42 am on 21 Dec 2026\nBSNL Broadband\nPayment Details\n" +
            "Debited from\n₹726.21\nUTR: 012345678901"
        usePictures(SharedPictureReader { PictureText(text) })
        val midnight = LocalDateTime.of(2026, 12, 21, 0, 0)
        val existing = createRecurringEntry(amount = 72_621, payee = "BSNL Broadband", at = midnight)

        overlay.share(null, receiptPicture())
        waitFor("Recurring entry has no receipt")
        compose.onNodeWithText("Attach receipt").performScrollTo().assertIsDisplayed().performClick()
        waitGone("New expense")

        val afterAttach = stored().single()
        assertEquals(existing.id, afterAttach.id)
        assertEquals(existing.recurringId, afterAttach.recurringId)
        assertEquals(existing.categoryId, afterAttach.categoryId)
        assertEquals(72_621L, afterAttach.amount)
        assertEquals("Ref 012345678901", afterAttach.note)
        assertEquals(LocalDateTime.of(2026, 12, 21, 10, 42), afterAttach.occurredAt)
        val savedPic = assertNotNull(afterAttach.picture)
        assertTrue(finance.pictures!!.exists(savedPic))

        // Undo reverts the attachment and cleans up the newly kept picture file.
        waitFor("Undo")
        compose.onNodeWithText("Undo").performClick()
        waitFor("Undone")
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.waitForIdle()
            stored().single().picture == null && !finance.pictures!!.exists(savedPic)
        }
        val reverted = stored().single()
        assertNull(reverted.picture)
        assertNull(reverted.note)
        assertEquals(midnight, reverted.occurredAt)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h840dp-xhdpi")
    fun cashbackPhonePeBillUpdatesRecurringEntryAfterReviewAndCanSwitchBackToNew() {
        usePictures(SharedPictureReader { PictureText.fromLines(broadbandBill, null) })
        val card = runBlocking {
            finance.saveAccount(
                Account(
                    name = "HDFC Card",
                    kind = AccountKind.Card,
                    bankKey = "hdfc",
                    numberEnding = "1234",
                    createdAt = LocalDateTime.of(2026, 12, 1, 9, 0),
                    updatedAt = LocalDateTime.of(2026, 12, 1, 9, 0),
                ),
            )
        }
        val midnight = LocalDateTime.of(2026, 12, 21, 0, 0)
        val existing = createRecurringEntry(amount = 72_621, payee = "BSNL Broadband", at = midnight, accountId = card.id!!)

        overlay.share(null, receiptPicture())
        waitFor("Recurring entry has no receipt")
        compose.onNodeWithText("Amount: ₹726.21 → ₹696.21", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Update existing").performScrollTo().performClick()

        // Switches smoothly into editing the existing entry with cashback-adjusted debit and merged note.
        waitFor("Attaching receipt to existing entry")
        compose.onNodeWithText("Edit expense").performScrollTo().assertIsDisplayed()
        amountField().assert(hasText("696.21"))
        compose.onNodeWithText("Cashback/PhonePe Gift Card used ₹30 · Ref 012345678901").assertExists()

        // Switching back to new restores the new-entry sheet cleanly.
        compose.onNodeWithText("Save as new instead").performScrollTo().performClick()
        waitFor("New expense")
        waitFor("Recurring entry has no receipt")

        // Switch back to updating existing and save.
        compose.onNodeWithText("Update existing").performScrollTo().performClick()
        waitFor("Save changes")
        compose.onNodeWithText("Save changes").performClick()
        waitGone("Edit expense")

        val updated = stored().single()
        assertEquals(existing.id, updated.id)
        assertEquals(existing.recurringId, updated.recurringId)
        assertEquals(existing.categoryId, updated.categoryId)
        assertEquals("BSNL Broadband", updated.payee)
        assertEquals(69_621L, updated.amount)
        assertEquals("Cashback/PhonePe Gift Card used ₹30 · Ref 012345678901", updated.note)
        assertNotNull(updated.picture)
        assertTrue(finance.pictures!!.exists(updated.picture))
    }

    @Test
    fun attachPictureOnlyKeepsRecurringAmountUnchangedWhenCashbackDiffers() {
        usePictures(SharedPictureReader { PictureText.fromLines(broadbandBill, null) })
        val midnight = LocalDateTime.of(2026, 12, 21, 0, 0)
        val existing = createRecurringEntry(amount = 72_621, payee = "BSNL Broadband", at = midnight)

        overlay.share(null, receiptPicture())
        waitFor("Attach picture only")
        compose.onNodeWithText("Attach picture only").performScrollTo().performClick()
        waitGone("New expense")

        val updated = stored().single()
        assertEquals(existing.id, updated.id)
        assertEquals(72_621L, updated.amount)
        assertNull(updated.note)
        assertNotNull(updated.picture)
    }

    @Test
    fun existingEntryWithReceiptRequiresReviewBeforeReplacing() {
        val text = "₹250\nPaid to Swiggy\nCompleted\n10 Oct 2026, 12:34 pm\nUPI transaction ID\n428312345678"
        usePictures(SharedPictureReader { PictureText(text) })
        val at = LocalDateTime.of(2026, 10, 10, 12, 34)
        val initialDraft = runBlocking { finance.pictures!!.stage(receiptPicture())!! }
        val existing = runBlocking {
            finance.saveTransaction(
                FinanceTransaction(
                    type = TransactionType.Expense,
                    amount = 25_000,
                    accountId = finance.state.value.defaultAccount!!.id!!,
                    categoryId = categoryId("Swiggy"),
                    occurredAt = at,
                    payee = "Swiggy",
                    note = "Ref 428312345678",
                    createdAt = at,
                    updatedAt = at,
                ),
                PictureEdit.Attach(initialDraft),
            )
        }
        val oldPic = assertNotNull(existing.picture)

        overlay.share(null, receiptPicture())
        waitFor("Existing entry already has a receipt")
        compose.onNodeWithText("Replace receipt").performScrollTo().assertIsDisplayed().performClick()
        waitFor("Replacing receipt on existing entry")
        compose.onNodeWithText("This entry already has a receipt attached. Saving will replace it.").performScrollTo().assertIsDisplayed()

        compose.onNodeWithText("Save changes").performClick()
        waitGone("Edit expense")

        val replaced = stored().single()
        assertEquals(existing.id, replaced.id)
        val newPic = assertNotNull(replaced.picture)
        assertNotEquals(oldPic, newPic)
        assertTrue(finance.pictures!!.exists(newPic))
        assertFalse(finance.pictures!!.exists(oldPic))
    }

    @Test
    fun splitPaymentMatchAttachesPictureToAllPartsWithoutChangingAmounts() {
        val text = "₹250\nPaid to Swiggy\nCompleted\n10 Oct 2026, 12:34 pm\nUPI transaction ID\n428312345678"
        usePictures(SharedPictureReader { PictureText(text) })
        val at = LocalDateTime.of(2026, 10, 10, 12, 30)
        val parts = runBlocking {
            finance.saveSplit(
                payment = FinanceTransaction(
                    type = TransactionType.Expense,
                    amount = 40_000,
                    accountId = finance.state.value.defaultAccount!!.id!!,
                    occurredAt = at,
                    payee = "Swiggy",
                    createdAt = at,
                    updatedAt = at,
                ),
                parts = listOf(
                    SplitPart(categoryId("Swiggy"), 25_000, "Ref 428312345678"),
                    SplitPart(categoryId("Groceries"), 15_000, "Snacks"),
                ),
            )
        }
        assertEquals(2, parts.size)

        overlay.share(null, receiptPicture())
        waitFor("Attach to split")
        compose.onNodeWithText("Attach to split").performScrollTo().performClick()
        waitGone("New expense")

        val after = stored()
        assertEquals(2, after.size)
        val pic = assertNotNull(after.first().picture)
        assertTrue(after.all { it.picture == pic })
        assertEquals(listOf(15_000L, 25_000L), after.map { it.amount }.sorted())
    }
}
