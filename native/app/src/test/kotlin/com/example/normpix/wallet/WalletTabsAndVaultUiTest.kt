package com.example.normpix.wallet

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.autofill.ContentDataType
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.example.normpix.navigation.AppDestination
import com.example.normpix.navigation.AppSearchPage
import com.example.normpix.navigation.WalletTab
import com.example.normpix.screens.WalletScreen
import com.example.normpix.testing.TestEnvironment
import com.example.normpix.ui.theme.LocalReducedMotionOverride
import com.example.normpix.wallet.passes.PassCodeFormat
import com.example.normpix.wallet.passes.PassKind
import com.example.normpix.wallet.passes.StoredPass
import com.example.normpix.wallet.vault.IDENTITY_CARD_TAG
import com.example.normpix.wallet.vault.IDENTITY_NUMBER_TAG
import com.example.normpix.wallet.vault.IdentityFormSheet
import com.example.normpix.wallet.vault.IdentityKind
import com.example.normpix.wallet.vault.StoredIdentity
import com.example.normpix.wallet.vault.rememberIdentityFlows
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * UI verification for Wallet's 2-segment IA (`Money | Passes & IDs`), encrypted ID card & document
 * sheets/forms, dynamic search, privacy-safe app-wide search, Wallet Lock gating, and compact
 * large-font layout stability.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h2400dp")
class WalletTabsAndVaultUiTest {
    @get:Rule
    val compose = createComposeRule()

    private lateinit var env: TestEnvironment
    private val now = LocalDateTime.of(2026, 12, 26, 10, 0)

    @Before
    fun setUp() {
        Locale.setDefault(Locale.US)
        env = TestEnvironment("wallet_tabs_vault_ui_test")
    }

    @After
    fun tearDown() = env.close()

    private fun field(label: String) = compose.onNode(hasSetTextAction() and hasText(label))

    private fun tile(title: String) = compose.onNodeWithContentDescription(title, substring = true)

    private fun samplePass(id: String, name: String, number: String = "5901234123457") = StoredPass(
        id = id,
        kind = PassKind.Loyalty,
        name = name,
        number = number,
        format = PassCodeFormat.Code128,
        createdAt = now,
        updatedAt = now,
    )

    private fun sampleIdentity(
        id: String = "id-1",
        kind: IdentityKind = IdentityKind.Pan,
        title: String = "PAN Card",
        holderName: String = "Asha Rao",
        number: String = "ABCDE1234F",
        issuer: String = "Income Tax Dept",
        expiry: LocalDate? = null,
    ) = StoredIdentity(
        id = id,
        kind = kind,
        title = title,
        holderName = holderName,
        number = number,
        issuer = issuer,
        expiry = expiry,
        createdAt = now,
        updatedAt = now,
    )

    @Test
    fun `wallet shows Money and Passes & IDs tabs and switching shows passes, IDs, and documents`() {
        runBlocking {
            env.container.passes.add(samplePass("p1", "DMart Club"))
            env.container.identities.add(sampleIdentity(id = "i1", kind = IdentityKind.Pan, title = "Personal PAN"))
            env.container.identities.add(
                sampleIdentity(
                    id = "d1",
                    kind = IdentityKind.Document,
                    title = "Health Insurance Policy",
                    number = "",
                    issuer = "Star Health",
                ),
            )
        }
        compose.setContent {
            CompositionLocalProvider(LocalReducedMotionOverride provides true) {
                env.Content { WalletScreen() }
            }
        }
        compose.waitForIdle()

        compose.onNodeWithText("Money").assertIsDisplayed()
        compose.onNodeWithText("Passes & IDs").assertIsDisplayed()

        compose.onNodeWithText("Passes & IDs").performClick()
        compose.waitForIdle()

        compose.onNodeWithText("Loyalty & gift cards").assertIsDisplayed()
        tile("DMart Club").assertIsDisplayed()
        compose.onNodeWithText("Identity cards").assertIsDisplayed()
        tile("Personal PAN").assertIsDisplayed()
        compose.onNodeWithText("Scanned documents").assertIsDisplayed()
        tile("Health Insurance Policy").assertIsDisplayed()
        // Tiles never expose the full ID number in visible text or accessibility descriptions.
        compose.onAllNodesWithText("ABCDE1234F", substring = true, useUnmergedTree = true).assertCountEquals(0)
        compose.onAllNodesWithContentDescription("ABCDE1234F", substring = true).assertCountEquals(0)
    }

    @Test
    fun `with Store cards off Passes & IDs tab remains reachable and shows saved passes and IDs`() {
        env.preferences.setWalletCardsEnabled(false)
        runBlocking {
            env.container.passes.add(samplePass("p1", "Cult.fit"))
            env.container.identities.add(sampleIdentity(id = "i1", kind = IdentityKind.DrivingLicense, title = "KA Driving License"))
        }
        compose.setContent {
            CompositionLocalProvider(LocalReducedMotionOverride provides true) {
                env.Content { WalletScreen() }
            }
        }
        compose.waitForIdle()

        // Money tab has no Add card action when Store cards is off.
        compose.onAllNodesWithText("Add card").assertCountEquals(0)

        // Passes & IDs is still reachable and displays saved passes and ID cards.
        compose.onNodeWithText("Passes & IDs").performClick()
        compose.waitForIdle()
        tile("Cult.fit").assertIsDisplayed()
        tile("KA Driving License").assertIsDisplayed()
    }

    @Test
    fun `IdentityFormSheet creates a PAN card with autofill opted out on number field`() {
        var saved: StoredIdentity? = null
        compose.setContent {
            env.Content {
                IdentityFormSheet(
                    existing = null,
                    initialKind = IdentityKind.Pan,
                    media = env.container.identities.media,
                    photoTarget = null,
                    onDone = { saved = it },
                )
            }
        }
        compose.waitForIdle()

        val numberNode = field("Number").fetchSemanticsNode()
        assertEquals(ContentDataType.None, numberNode.config.getOrNull(SemanticsProperties.ContentDataType))

        field("Title").performTextInput("Personal PAN")
        field("Holder name").performTextInput("Asha Rao")
        field("Number").performTextInput("ABCDE1234F")
        field("Issuer").performTextInput("Income Tax Dept")
        compose.onNodeWithText("Save").performClick()
        compose.waitForIdle()

        val created = assertNotNull(saved)
        assertEquals(IdentityKind.Pan, created.kind)
        assertEquals("Personal PAN", created.title)
        assertEquals("Asha Rao", created.holderName)
        assertEquals("ABCDE1234F", created.number)
        assertEquals("Income Tax Dept", created.issuer)
    }

    @Test
    fun `IdentitySheet masks number by default, reveals on toggle, opens CopyFieldsSheet, and sets expiry reminder`() {
        val passport = sampleIdentity(
            id = "pass-1",
            kind = IdentityKind.Passport,
            title = "Indian Passport",
            holderName = "Asha Rao",
            number = "Z99887766",
            issuer = "MEA India",
            expiry = LocalDate.of(2029, 6, 15),
        )
        runBlocking { env.container.identities.add(passport) }

        var openIdentity: (() -> Unit)? = null
        compose.setContent {
            CompositionLocalProvider(LocalReducedMotionOverride provides true) {
                env.Content {
                    val flows = rememberIdentityFlows()
                    openIdentity = { flows.open(passport) }
                }
            }
        }
        compose.runOnIdle { openIdentity!!.invoke() }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Show").fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()

        // Masked by default; full number must not be visible.
        compose.onNodeWithTag(IDENTITY_CARD_TAG).assertIsDisplayed()
        compose.onNodeWithTag(IDENTITY_NUMBER_TAG, useUnmergedTree = true).assertIsDisplayed()
        compose.onAllNodesWithText("Z99887766", substring = true, useUnmergedTree = true).assertCountEquals(0)
        compose.onNodeWithText("•••• •••• 7766", useUnmergedTree = true).assertIsDisplayed()

        // Reveal toggle shows full number and switches label to Hide.
        compose.onNodeWithText("Show").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Z99887766", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Hide").assertIsDisplayed()

        // Copy details opens CopyFieldsSheet and copies via SecureClipboard.
        compose.onNodeWithText("Copy details").performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("ID number").fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
        compose.onNodeWithText("ID number").performClick()
        compose.waitForIdle()
        assertTrue(env.clipboard.copies.any { it.label == "ID number" && it.value == "Z99887766" })
        compose.onNodeWithText("Done").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("ID number").fetchSemanticsNodes().isEmpty() }
        compose.waitForIdle()

        // Re-open and trigger 1-tap Remind before expiry.
        compose.runOnIdle { openIdentity!!.invoke() }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Remind before expiry").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Remind before expiry").performScrollTo().performClick()
        compose.waitUntil(5_000) { env.container.reminders.state.value.reminders.isNotEmpty() }

        val createdReminder = env.container.reminders.state.value.reminders.single()
        assertEquals("Renew Indian Passport", createdReminder.title)
        assertTrue("15 Jun 2029" in createdReminder.notes.orEmpty())
        assertFalse("Z99887766" in createdReminder.title || "Z99887766" in createdReminder.notes.orEmpty())
    }

    @Test
    fun `dynamic search bar appears on Passes & IDs when total items exceed 6 and filters by title`() {
        runBlocking {
            for (i in 1..4) env.container.passes.add(samplePass("p$i", "Shop Pass $i"))
            env.container.identities.add(sampleIdentity(id = "i1", title = "Work Badge", number = "EMP1001"))
            env.container.identities.add(sampleIdentity(id = "i2", title = "Voter Card", number = "VOT2002"))
            env.container.identities.add(sampleIdentity(id = "i3", kind = IdentityKind.Passport, title = "Blue Passport", number = "Z99887766"))
        }
        env.shell.walletTab = WalletTab.PassesAndIds.ordinal
        compose.setContent {
            CompositionLocalProvider(LocalReducedMotionOverride provides true) {
                env.Content { WalletScreen() }
            }
        }
        compose.waitForIdle()

        compose.onNodeWithText("Search passes, IDs & docs").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextInput("Blue")
        compose.waitForIdle()

        tile("Blue Passport").assertIsDisplayed()
        compose.onAllNodesWithContentDescription("Shop Pass 1", substring = true).assertCountEquals(0)
        compose.onAllNodesWithContentDescription("Work Badge", substring = true).assertCountEquals(0)
    }

    @Test
    fun `AppSearchPage matches ID card by title but never matches or displays its ID number`() {
        runBlocking {
            env.container.identities.add(
                sampleIdentity(
                    id = "passport-1",
                    kind = IdentityKind.Passport,
                    title = "Passport",
                    number = "Z99887766",
                    issuer = "MEA India",
                ),
            )
        }
        compose.setContent {
            CompositionLocalProvider(LocalReducedMotionOverride provides true) {
                env.Content { AppSearchPage() }
            }
        }
        compose.waitForIdle()

        // Searching by the secret ID number must yield zero matches.
        compose.onNode(hasSetTextAction()).performTextInput("Z99887766")
        compose.mainClock.advanceTimeBy(300)
        compose.waitForIdle()
        compose.onNodeWithText("No results for \"Z99887766\"").assertIsDisplayed()
        compose.onAllNodes(hasText("Passport") and !hasSetTextAction()).assertCountEquals(0)

        // Searching by title matches and displays title + kind only, never the ID number.
        compose.onNodeWithContentDescription("Clear search").performClick()
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).performTextInput("Passport")
        compose.mainClock.advanceTimeBy(300)
        compose.waitForIdle()

        compose.onNodeWithText("Passes & IDs").assertIsDisplayed()
        val resultRow = compose.onNode(hasText("Passport") and !hasSetTextAction())
        resultRow.assertIsDisplayed()
        compose.onAllNodesWithText("Z99887766", substring = true).assertCountEquals(0)

        resultRow.performClick()
        compose.waitForIdle()
        assertEquals(AppDestination.Wallet, env.navigator.destinations.lastOrNull())
    }

    @Test
    fun `wallet lock hides both Money and Passes & IDs tabs behind LockGate`() {
        env.preferences.setWalletLockEnabled(true)
        env.shell.walletTab = WalletTab.PassesAndIds.ordinal
        runBlocking {
            env.container.passes.add(samplePass("p1", "Secret Club"))
            env.container.identities.add(sampleIdentity(id = "i1", title = "Secret PAN"))
        }
        compose.setContent {
            CompositionLocalProvider(LocalReducedMotionOverride provides true) {
                env.Content { WalletScreen() }
            }
        }
        compose.waitForIdle()

        compose.onNodeWithText("Wallet is locked").assertIsDisplayed()
        compose.onAllNodesWithText("Money").assertCountEquals(0)
        compose.onAllNodesWithText("Passes & IDs").assertCountEquals(0)
        compose.onAllNodesWithContentDescription("Secret Club", substring = true).assertCountEquals(0)
        compose.onAllNodesWithContentDescription("Secret PAN", substring = true).assertCountEquals(0)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h2400dp", fontScale = 1.6f)
    fun `compact width and 1_6x font renders Passes & IDs and IdentitySheet cleanly`() {
        val dl = sampleIdentity(
            id = "dl-1",
            kind = IdentityKind.DrivingLicense,
            title = "Driving License",
            holderName = "Asha Rao",
            number = "KA0120260012345",
            issuer = "Karnataka RTO",
            expiry = LocalDate.of(2035, 3, 20),
        )
        runBlocking {
            env.container.passes.add(samplePass("p1", "Big Basket Star"))
            env.container.identities.add(dl)
        }
        env.shell.walletTab = WalletTab.PassesAndIds.ordinal

        compose.setContent {
            CompositionLocalProvider(LocalReducedMotionOverride provides true) {
                env.Content { WalletScreen() }
            }
        }
        compose.waitForIdle()

        compose.onNodeWithText("Passes & IDs").assertIsDisplayed()
        tile("Big Basket Star").assertIsDisplayed()
        tile("Driving License").assertIsDisplayed()

        // Tap the tile to open IdentitySheet at w360dp + 1.6x font scale and verify key controls render cleanly.
        tile("Driving License").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Show").fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()

        compose.onNodeWithTag(IDENTITY_CARD_TAG).assertIsDisplayed()
        compose.onNodeWithTag(IDENTITY_NUMBER_TAG, useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Show").assertIsDisplayed()
        compose.onNodeWithText("Copy details").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Remind before expiry").performScrollTo().assertIsDisplayed()
    }
}
