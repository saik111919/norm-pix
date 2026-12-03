package com.example.normpix

import android.app.Application
import android.content.Intent
import android.view.WindowManager
import androidx.compose.ui.autofill.ContentDataType
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.normpix.finance.ui.AndroidReceiptSharer
import com.example.normpix.reminders.ReminderAlertActivity
import com.example.normpix.reminders.ReminderNotifications
import com.example.normpix.settings.ui.AutoBackupPasswordSheet
import com.example.normpix.settings.ui.BackupLockSheet
import com.example.normpix.settings.ui.BackupPasswordSheet
import com.example.normpix.settings.ui.CardsPasswordSheet
import com.example.normpix.testing.TestEnvironment
import com.example.normpix.wallet.CardScanner
import com.example.normpix.wallet.nfc.NfcShareInitiator
import com.example.normpix.wallet.nfc.NfcTagRead
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Regression checks for security and privacy hardening across lock, autofill, files, and logs. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h2400dp")
class SecurityHardeningTest {
    @get:Rule
    val compose = createComposeRule()

    private lateinit var env: TestEnvironment

    @Before
    fun setUp() {
        env = TestEnvironment("security_hardening_test")
    }

    @After
    fun tearDown() = env.close()

    @Test
    fun `card scanner sweep removes orphaned scan photos from cache`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val scanDir = File(app.cacheDir, "scan").apply { mkdirs() }
        val leftover = File(scanDir, "card-orphaned.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        assertTrue(leftover.exists())

        CardScanner.sweep(app)
        assertFalse(leftover.exists())
    }

    @Test
    fun `receipt sharer rejects path traversal filenames`() {
        assertEquals("NormPix-receipt-ABC123.png", AndroidReceiptSharer.safeFileName("NormPix-receipt-ABC123.png"))
        for (bad in listOf("../escape.png", "sub/file.png", "a\\b.png", "..", ".", "", "a\u0000b.png")) {
            assertNull(AndroidReceiptSharer.safeFileName(bad), bad)
        }
    }

    @Test
    fun `nfc payload carriers never print card json in toString`() {
        val secret = """{"cardNumber":"4111111111111111","cvv":"999"}"""
        assertFalse("4111111111111111" in NfcTagRead.NormPixPayload(secret).toString())
        assertFalse("999" in NfcTagRead.NormPixPayload(secret).toString())
        assertFalse("4111111111111111" in NfcShareInitiator.Result.Card(secret).toString())
        assertFalse("999" in NfcShareInitiator.Result.Card(secret).toString())
    }

    @Test
    fun `reminder alert activity matches build secure window flag`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val intent = Intent(app, ReminderAlertActivity::class.java).putExtra(ReminderNotifications.EXTRA_REMINDER_ID, 1L)
        val controller = Robolectric.buildActivity(ReminderAlertActivity::class.java, intent).create()
        val secure = (controller.get().window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
        assertEquals(BuildConfig.SECURE_WINDOW, secure)
        controller.destroy()
    }

    @Test
    fun `cards export password fields opt out of android autofill`() {
        compose.setContent { env.Content { CardsPasswordSheet(forExport = true, cardCount = 2, onDone = {}) } }
        compose.waitForIdle()
        assertNoAutofill("Password")
        assertNoAutofill("Password again")
    }

    @Test
    fun `backup lock password fields opt out of android autofill`() {
        compose.setContent { env.Content { BackupLockSheet(what = "Full backup", onDone = {}) } }
        compose.waitForIdle()
        assertNoAutofill("Password")
        assertNoAutofill("Password again")
    }

    @Test
    fun `backup unlock password field opts out of android autofill`() {
        compose.setContent { env.Content { BackupPasswordSheet(error = null, onDone = {}) } }
        compose.waitForIdle()
        assertNoAutofill("Password")
    }

    @Test
    fun `auto backup password fields opt out of android autofill`() {
        compose.setContent { env.Content { AutoBackupPasswordSheet(forChange = false, folderName = "Backups", onDone = {}) } }
        compose.waitForIdle()
        assertNoAutofill("Password")
        assertNoAutofill("Password again")
    }

    private fun assertNoAutofill(label: String) {
        val node = compose.onNode(hasSetTextAction() and hasText(label)).fetchSemanticsNode()
        assertEquals(ContentDataType.None, node.config.getOrNull(SemanticsProperties.ContentDataType), label)
    }
}
