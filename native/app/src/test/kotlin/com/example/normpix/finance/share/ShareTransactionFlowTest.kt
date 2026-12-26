package com.example.normpix.finance.share

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.example.normpix.finance.data.TransactionQuery
import com.example.normpix.finance.domain.Account
import com.example.normpix.finance.domain.AccountKind
import com.example.normpix.finance.domain.FinanceTransaction
import com.example.normpix.finance.domain.TransactionType
import com.example.normpix.finance.ui.CATEGORY_PICKER_TAG
import com.example.normpix.finance.ui.shortDate
import com.example.normpix.testing.OverlayHarness
import com.example.normpix.testing.TestEnvironment
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Text shared from another app, through the quick add overlay (the screen `QuickAddActivity` draws over the sharing app): it opens as
 * a new-transaction draft, can be edited, and is saved - through the same editor and repository as any entry - only when the user
 * saves it. The overlay ends once the sheet has closed.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class ShareTransactionFlowTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var env = TestEnvironment(prefsName = "share_flow_test")
    private var overlay = OverlayHarness(compose, env)
    private val requests get() = overlay.requests

    private val hdfc = "Sent Rs.250.00\nFrom HDFC Bank A/C *1234\nTo SWIGGY\nOn 10/10/26\nRef 428312345678\n" +
        "Not You?\nCall 18002586161/SMS BLOCK UPI to 7308080808"

    @After
    fun tearDown() = env.close()

    private fun share(text: String?) = overlay.share(text)

    /** A fresh environment whose recognizer is [pictures] (ML Kit doesn't run under Robolectric); before anything is shared. */
    private fun usePictures(pictures: SharedPictureReader) {
        env.close()
        env = TestEnvironment(prefsName = "share_flow_test", pictures = pictures)
        overlay = OverlayHarness(compose, env)
    }

    private fun waitFor(text: String) =
        compose.waitUntil(timeoutMillis = 10_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    private fun waitGone(text: String) =
        compose.waitUntil(timeoutMillis = 10_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty() }

    private fun shown(text: String, substring: Boolean = false) =
        compose.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()

    private fun stored(): List<FinanceTransaction> =
        runBlocking { env.container.finance.repository.transactions(TransactionQuery(), limit = 10).items }

    private fun click(text: String) {
        compose.onNodeWithText(text).performScrollTo().performClick()
        compose.waitForIdle()
    }

    private fun pickCategory(name: String) {
        click("Category")
        // The picker's rows are taller (a radio, a name, an avatar), so a category lower in the list is scrolled to first.
        compose.onNodeWithTag(CATEGORY_PICKER_TAG).performScrollToNode(hasText(name))
        compose.onNodeWithText(name).performClick()
        compose.waitForIdle()
    }

    private fun amountField() = compose.onNodeWithContentDescription("Amount in INR")

    private fun categoryId(name: String): Long? = env.container.finance.state.value.categories.first { it.name == name }.id

    @Test
    fun `a shared payment opens filled in and is saved only when the user saves it`() {
        share(hdfc)
        waitFor("Filled in from shared text")
        compose.onNodeWithText("New expense").assertIsDisplayed()
        amountField().assert(hasText("250"))
        compose.onNodeWithText("SWIGGY").assertExists()
        compose.onNodeWithText("Ref 428312345678").assertExists()
        // A merchant the app knows comes with its category: Swiggy has a sub-category of its own.
        compose.onNodeWithText("Food & dining › Swiggy").assertExists()
        // Opening a draft records nothing.
        assertTrue(stored().isEmpty())

        compose.onNodeWithText("Save expense").performClick()
        waitGone("New expense")

        val saved = stored().single()
        assertEquals(TransactionType.Expense, saved.type)
        assertEquals(25_000L, saved.amount)
        assertEquals("SWIGGY", saved.payee)
        assertEquals(categoryId("Swiggy"), saved.categoryId)
        assertEquals("Ref 428312345678", saved.note)
        assertEquals(LocalDate.of(2026, 10, 10), saved.occurredAt.toLocalDate())
        assertEquals(env.container.finance.state.value.defaultAccount?.id, saved.accountId)
        assertTrue(requests.waiting.value.isEmpty())
        // The overlay stays for the few seconds the snackbar that says it was saved is up, then goes.
        assertFalse(overlay.finished)
        compose.waitUntil(timeoutMillis = 15_000) { overlay.finished }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h840dp-xhdpi")
    fun redeemedCashbackIsInTheNoteAndOnlyTheDebitIsSaved() {
        share("Paid ₹500 to SWIGGY. Cashback used ₹50. ₹450 debited from HDFC Bank. Ref 428312345678")
        waitFor("Filled in from shared text")
        amountField().assert(hasText("450"))
        compose.onNodeWithText("Cashback used ₹50 · Ref 428312345678").assertExists()
        assertTrue(shown("Cashback used ₹50. Check the amount charged to your account."))
        assertTrue(stored().isEmpty())
        compose.onNodeWithText("Save expense").performClick()
        waitGone("New expense")
        val saved = stored().single()
        assertEquals(45_000L, saved.amount)
        assertEquals("Cashback used ₹50 · Ref 428312345678", saved.note)
    }

    @Test
    fun `every field can be changed before saving`() {
        share(hdfc)
        waitFor("Filled in from shared text")
        amountField().performTextClearance()
        amountField().performTextInput("300")
        compose.onNodeWithText("SWIGGY").performScrollTo().performTextClearance()
        compose.onNodeWithText("Paid to").performTextInput("Swiggy Instamart")
        compose.waitForIdle()
        // The message said money went out; the user says it came in.
        // Typing above left the form scrolled down, so the type row is scrolled back into view before it is pressed.
        compose.onNode(hasText("Income") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)).performScrollTo().performClick()
        compose.waitForIdle()
        pickCategory("Freelance")
        compose.onNodeWithText("Save income").performClick()
        waitGone("New income")

        val saved = stored().single()
        assertEquals(TransactionType.Income, saved.type)
        assertEquals(30_000L, saved.amount)
        assertEquals("Swiggy Instamart", saved.payee)
    }

    @Test
    fun `a share opens once, and not again after it is dropped, and the overlay goes at once`() {
        share(hdfc)
        waitFor("Filled in from shared text")
        assertEquals(1, compose.onAllNodesWithText("New expense").fetchSemanticsNodes().size)

        // A draft from shared text asks before it is thrown away, even untouched.
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).performSemanticsAction(SemanticsActions.Dismiss)
        waitFor("Discard this entry?")
        compose.onNodeWithText("Discard").performClick()
        waitGone("New expense")
        compose.waitForIdle()
        assertFalse(shown("Filled in from shared text"))
        assertTrue(stored().isEmpty())
        assertTrue(requests.waiting.value.isEmpty())
        // Nothing was said (no snackbar), so nothing is waited for: the overlay is over as the sheet is.
        compose.waitUntil(timeoutMillis = 3_000) { overlay.finished }
    }

    @Test
    fun `a missing amount has to be entered`() {
        share("UPI payment to Swiggy successful. Ref 428312345678")
        waitFor("No amount found in the message. Enter it.")
        pickCategory("Food & dining")
        compose.onNodeWithText("Save expense").performClick()
        waitFor("Enter an amount greater than zero")
        assertTrue(stored().isEmpty())

        amountField().performTextInput("120")
        compose.onNodeWithText("Save expense").performClick()
        waitGone("New expense")
        assertEquals(12_000L, stored().single().amount)
    }

    @Test
    fun `a direction the message doesn't give has to be chosen`() {
        share("Rs 500 on 10-10-26 Ref 428312345678")
        waitFor("New transaction")
        compose.onNodeWithText("Save transaction").performClick()
        waitFor("Choose expense or income")
        assertTrue(stored().isEmpty())

        compose.onNode(hasText("Income") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)).performClick()
        compose.waitForIdle()
        pickCategory("Salary")
        compose.onNodeWithText("Save income").performClick()
        waitGone("New income")
        val saved = stored().single()
        assertEquals(TransactionType.Income, saved.type)
        assertEquals(50_000L, saved.amount)
    }

    @Test
    fun `a date that couldn't be read has to be chosen`() {
        share("Rs 250 debited on 31-02-26 to Swiggy")
        waitFor("The message's date couldn't be read. Choose the date.")
        pickCategory("Food & dining")
        compose.onNodeWithText("Save expense").performClick()
        waitFor("Choose the date")
        assertTrue(stored().isEmpty())

        compose.onNodeWithContentDescription("Date, Choose").performScrollTo().performClick()
        // The date sheet opens on today; its button uses the day shown.
        val useToday = "Use ${shortDate(LocalDate.now().atStartOfDay())}"
        waitFor(useToday)
        compose.onNodeWithText(useToday).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Save expense").performClick()
        waitGone("New expense")
        assertEquals(LocalDate.now(), stored().single().occurredAt.toLocalDate())
    }

    @Test
    fun `a payment already recorded is pointed out, and saving it again is the user's choice`() {
        val finance = env.container.finance
        val food = finance.state.value.categories.first { it.name == "Food & dining" }
        val at = LocalDateTime.of(2026, 10, 10, 9, 0)
        runBlocking {
            finance.saveTransaction(
                FinanceTransaction(
                    type = TransactionType.Expense, amount = 25_000, accountId = finance.state.value.defaultAccount!!.id!!,
                    categoryId = food.id, occurredAt = at, payee = "SWIGGY", note = "Ref 428312345678", createdAt = at, updatedAt = at,
                ),
            )
        }
        share(hdfc)
        waitFor("You may have recorded this already: an expense of ₹250.00 to SWIGGY on 10 Oct at 9:00 AM.")
        // The payee was filed under Food & dining before, so the draft starts there.
        compose.onNodeWithText("Save expense").performClick()
        waitFor("Already recorded?")
        compose.onNodeWithText("Go back").performClick()
        waitGone("Already recorded?")
        assertEquals(1, stored().size)
        compose.onNodeWithText("New expense").assertExists()

        compose.onNodeWithText("Save expense").performClick()
        waitFor("Already recorded?")
        compose.onNodeWithText("Save anyway").performClick()
        waitGone("New expense")
        assertEquals(2, stored().size)
    }

    @Test
    fun `text that isn't a transaction says so and can still be entered by hand`() {
        share("See you at 7 tomorrow!")
        waitFor("No transaction found")
        compose.onNodeWithText("Cancel").performClick()
        waitGone("No transaction found")
        assertFalse(shown("Filled in from shared text"))

        share("Check out this link https://example.com/page")
        waitFor("No transaction found")
        compose.onNodeWithText("Enter it myself").performClick()
        waitFor("Nothing could be read from the shared text. Enter the details yourself.")
        compose.onNodeWithText("New transaction").assertExists()
    }

    @Test
    fun `a failed payment, a request and an empty share ask or explain first`() {
        share("Your payment of ₹250 to Swiggy failed. Any amount debited will be refunded within 3-5 working days.")
        waitFor("This payment failed")
        compose.onNodeWithText("Cancel").performClick()
        waitGone("This payment failed")
        assertFalse(shown("Filled in from shared text"))

        share("Rahul Sharma has requested ₹500 from you on Google Pay")
        waitFor("This is a payment request")
        compose.onNodeWithText("Add anyway").performClick()
        waitFor("This is a payment request: nothing has been paid yet.")
        compose.onNodeWithText("New transaction").assertExists()
        assertTrue(stored().isEmpty())
    }

    @Test
    fun `an empty share is explained`() {
        share(null)
        waitFor("Nothing to add")
        compose.onNodeWithText("OK").performClick()
        waitGone("Nothing to add")
        assertFalse(shown("New expense"))
    }

    // -------------------------------------------------------------- pictures

    /** Stands in for the on-device recognizer (ML Kit doesn't run under Robolectric): what it "reads", and what it was asked. */
    private class FakePictures(private val text: String?, private val headline: String? = null) : SharedPictureReader {
        val asked = mutableListOf<Uri>()

        override suspend fun read(picture: Uri): PictureText? {
            asked += picture
            return text?.let { PictureText(it, headline) }
        }
    }

    private val receipt = Uri.parse("content://com.example.payments.files/receipts/receipt.png")

    /** A picture shared with the overlay, read by [pictures]. */
    private fun sharePicture(pictures: SharedPictureReader, text: String? = null) {
        usePictures(pictures)
        overlay.share(text, receipt)
    }

    @Test
    fun phonePeBillSavesOnlyTheCardChargeAndKeepsTheBalanceNote() {
        usePictures(SharedPictureReader { PictureText.fromLines(broadbandBill, null) })
        val bank = account("Bill payments", "hdfc", "1234")
        overlay.share(null, receipt)
        waitFor("Filled in from a shared picture")
        amountField().assert(hasText("696.21"))
        compose.onNodeWithText("BSNL Broadband/Landline").assertExists()
        compose.onNodeWithText("Bills & utilities › Broadband").assertExists()
        val note = "Cashback/PhonePe Gift Card used ₹30 · Ref 012345678901"
        compose.onNodeWithText(note).assertExists()
        assertTrue(stored().isEmpty())
        click("Paid from")
        compose.onNodeWithText("Bill payments").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Save expense").performClick()
        waitGone("New expense")
        val saved = stored().single()
        assertEquals(69_621L, saved.amount)
        assertEquals(note, saved.note)
        assertEquals(bank.id, saved.accountId)
        assertEquals(categoryId("Broadband"), saved.categoryId)
    }

    @Test
    fun `a shared receipt picture is read on the phone and opens filled in`() {
        // Illustrative: how a payment app's receipt screenshot might come out of the recognizer, one line per text block.
        val pictures = FakePictures("₹250\nPaid to Swiggy\nCompleted\n10 Oct 2026, 12:34 pm\nUPI transaction ID\n428312345678")
        sharePicture(pictures)
        waitFor("Filled in from a shared picture")
        assertEquals(listOf(receipt), pictures.asked)
        amountField().assert(hasText("250"))
        compose.onNodeWithText("Swiggy").assertExists()
        compose.onNodeWithText("Food & dining › Swiggy").assertExists()
        assertTrue(stored().isEmpty())

        compose.onNodeWithText("Save expense").performClick()
        waitGone("New expense")
        val saved = stored().single()
        assertEquals(25_000L, saved.amount)
        assertEquals("Swiggy", saved.payee)
        assertEquals("Ref 428312345678", saved.note)
        assertEquals(LocalDateTime.of(2026, 10, 10, 12, 34), saved.occurredAt)
        assertEquals(categoryId("Swiggy"), saved.categoryId)
    }

    @Test
    fun `a receipt whose rupee sign was misread still gets its amount and direction`() {
        // Google Pay's paid screen says no payment word at all: "To <payee>" over the amount, which the recognizer often
        // reads without its rupee sign. The figure printed largest is the amount; the title says the money went out.
        sharePicture(
            FakePictures(
                "To ZOMATO\nZ1,499\nCompleted\n10 Oct 2026, 8:05 pm\nUPI transaction ID\n428312345678\nTo: ZOMATO\nFrom: SAI KUMAR (HDFC Bank)",
                headline = "Z1,499",
            ),
        )
        waitFor("Filled in from a shared picture")
        compose.onNodeWithText("New expense").assertExists()
        amountField().assert(hasText("1499"))
        compose.onNodeWithText("ZOMATO").assertExists()
        compose.onNodeWithText("Food & dining › Zomato").assertExists()
    }

    @Test
    fun `the text read from a picture can be opened to check it`() {
        val read = "₹250\nPaid to Swiggy\nUPI transaction ID\n428312345678"
        sharePicture(FakePictures(read))
        waitFor("Show the text it read")
        assertFalse(shown(read))
        click("Show the text it read")
        waitFor("Hide the text it read")
        compose.onNodeWithText(read).assertExists()
    }

    @Test
    fun `words shared with a picture are read with it`() {
        sharePicture(FakePictures("UPI transaction ID\n428312345678"), text = "Paid ₹250 to Swiggy")
        waitFor("Filled in from a shared picture")
        amountField().assert(hasText("250"))
        compose.onNodeWithText("Ref 428312345678").assertExists()
    }

    @Test
    fun `a picture with no readable text says so`() {
        sharePicture(FakePictures(null))
        waitFor("Couldn't read the picture")
        compose.onNodeWithText("Enter it myself").performClick()
        waitFor("Nothing could be read from the shared picture. Enter the details yourself.")
        compose.onNodeWithText("New transaction").assertExists()
        assertTrue(stored().isEmpty())
    }

    @Test
    fun `a share never goes into the sample data`() {
        env.preferences.setDummyDataEnabled(true)
        share(hdfc)
        waitFor("Sample data is on")
        assertFalse(shown("Filled in from shared text"))
        compose.onNodeWithText("Turn off sample data").performClick()
        // Sample data is off, and the overlay always works on the user's own data: the draft opens at once.
        waitFor("Filled in from shared text")
        assertFalse(env.preferences.state.value.dummyDataEnabled)
        assertTrue(requests.waiting.value.isEmpty())
    }

    @Test
    fun `declining to leave the sample data drops the share`() {
        env.preferences.setDummyDataEnabled(true)
        share(hdfc)
        waitFor("Sample data is on")
        compose.onNodeWithText("Cancel").performClick()
        waitGone("Sample data is on")
        assertTrue(env.preferences.state.value.dummyDataEnabled)
        assertTrue(requests.waiting.value.isEmpty())
        assertFalse(shown("Filled in from shared text"))
        // Said where it can be seen once the question has gone, and the overlay goes after it.
        waitFor("Shared transaction not added")
        compose.waitUntil(timeoutMillis = 15_000) { overlay.finished }
    }

    // ------------------------------------------------- the number a receipt shows

    private val phonePe = "Paid to\nTransaction Successful\n11:34 am on 05 Oct 2026\nSuman Sharma\nQ505076279 @ybl\nPayment Details\n" +
        "PhonePe Transaction ID\nT2610051134004403220212\nDebited from\nXXXXXXXXXX3588\nUTR: 225197484310\nPowered by\nUPI AXIS BANK\nZ10\n10"

    private fun account(name: String, bankKey: String, ending: String?): Account = runBlocking {
        val at = LocalDateTime.of(2026, 10, 12, 9, 0)
        env.container.finance.saveAccount(
            Account(name = name, kind = AccountKind.Bank, bankKey = bankKey, numberEnding = ending, createdAt = at, updatedAt = at),
        )
    }

    @Test
    fun `a receipt that shows an account number nothing matches leaves the account to choose`() {
        val salary = account("HDFC Salary", "hdfc", "1111")
        account("ICICI Savings", "icici", "2222")
        share(phonePe)
        waitFor("Filled in from shared text")

        // What the receipt says is read right: the amount is the figure alone on a line, the payee is below "Paid to".
        amountField().assert(hasText("10"))
        compose.onNodeWithText("Suman Sharma").assertExists()
        compose.onNodeWithText("Ref 225197484310").assertExists()
        assertTrue(shown("The message shows a number ending 3588, but none of your accounts has it.", substring = true))

        // No account was chosen for the user: saving asks for one.
        pickCategory("Food & dining")
        compose.onNodeWithText("Save expense").performClick()
        waitFor("Choose an account")
        assertTrue(stored().isEmpty())

        click("Paid from")
        compose.onNodeWithText("HDFC Salary").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Save expense").performClick()
        waitGone("New expense")
        assertEquals(salary.id, stored().single().accountId)
    }

    @Test
    fun `a receipt that shows an account number picks the account that has it`() {
        val salary = account("HDFC Salary", "hdfc", "3588")
        account("ICICI Savings", "icici", "2222")
        share(phonePe)
        waitFor("Filled in from shared text")

        assertTrue(shown("Account from the number in the message: HDFC Salary."))
        pickCategory("Food & dining")
        compose.onNodeWithText("Save expense").performClick()
        waitGone("New expense")
        assertEquals(salary.id, stored().single().accountId)
    }
}
