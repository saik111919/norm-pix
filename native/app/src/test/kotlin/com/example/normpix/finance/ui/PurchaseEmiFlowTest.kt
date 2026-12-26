package com.example.normpix.finance.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.normpix.finance.data.PurchaseEmiRequest
import com.example.normpix.finance.domain.Account
import com.example.normpix.finance.domain.AccountKind
import com.example.normpix.finance.domain.CategoryType
import com.example.normpix.finance.domain.FinanceTransaction
import com.example.normpix.finance.domain.INDIAN_CC_EMI_GST_BP
import com.example.normpix.finance.domain.TransactionType
import com.example.normpix.finance.domain.emiFor
import com.example.normpix.testing.TestEnvironment
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale
import kotlin.test.assertEquals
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
 * UI flow verification for Milestone M2 (Bulk-Purchase & Credit-Card EMIs):
 * - PurchaseEmiSheet live Standard vs No-Cost + 18% GST preview and submit
 * - AccountHistoryPage Active EMIs section, On EMI chip, & TalkBack semantics
 * - InsightsScreen Cash flow / Purchases view switch
 * - TransactionDetails Convert-to-EMI action
 * - LoanPanel GST schedule & Close early foreclosure flow
 * - 360dp / 1.6x large-font layout stability
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h2400dp")
class PurchaseEmiFlowTest {
    @get:Rule
    val compose = createComposeRule()

    private lateinit var env: TestEnvironment
    private val now = LocalDateTime.now().withSecond(0).withNano(0)
    private val today = LocalDate.now()

    @Before
    fun setUp() {
        Locale.setDefault(Locale.US)
        env = TestEnvironment("purchase_emi_flow_test")
    }

    @After
    fun tearDown() = env.close()

    private val finance get() = env.container.finance

    private fun seedCard(): Pair<Account, Long> = runBlocking {
        val card = finance.saveAccount(
            Account(
                name = "HDFC Millennia",
                kind = AccountKind.Card,
                openingBalance = 0L,
                creditLimit = 1_00_000_00L,
                statementDay = 15,
                dueDay = 5,
                createdAt = now,
                updatedAt = now,
            ),
        )
        val cat = finance.state.value.categoriesOf(CategoryType.Expense).first().id!!
        card to cat
    }

    private fun seedLaptopEmi(card: Account, cat: Long) = runBlocking {
        finance.createPurchaseEmi(
            PurchaseEmiRequest(
                title = "Laptop",
                fundingAccountId = card.id!!,
                categoryId = cat,
                purchaseAmount = 60_000_00L,
                rateBp = 1_500,
                tenureMonths = 6,
                emi = emiFor(60_000_00L, 1_500, 6),
                taxBp = INDIAN_CC_EMI_GST_BP,
                occurredAt = now,
                firstEmiDate = today.plusMonths(1),
            ),
        )
    }

    @Test
    fun purchaseEmiSheetPreviewsNoCostAndGstAndSubmitsRequest() {
        val (card, cat) = seedCard()
        var saved: PurchaseEmiRequest? = null
        compose.setContent {
            env.Content {
                PurchaseEmiSheet(
                    fundingAccountId = card.id,
                    initialAmount = 60_000_00L,
                    initialCategoryId = cat,
                    initialPayee = "Laptop",
                    onSave = { saved = it },
                )
            }
        }
        compose.waitForIdle()

        compose.onNodeWithText("Buy on EMI").assertIsDisplayed()
        compose.onNodeWithText("Cost breakdown").assertIsDisplayed()
        compose.onNodeWithText("True extra cost:", substring = true).assertIsDisplayed()

        // Switch to No-Cost EMI and verify instant discount appears in live preview
        compose.onNodeWithText("No-Cost EMI").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Instant discount").assertIsDisplayed()

        // Submit the sheet
        compose.onNodeWithText("Create EMI", substring = true).performClick()
        compose.waitForIdle()

        val req = assertNotNull(saved, "PurchaseEmiSheet should invoke onSave with a valid request")
        assertEquals("Laptop", req.title)
        assertEquals(card.id, req.fundingAccountId)
        assertEquals(60_000_00L, req.purchaseAmount)
        assertEquals(INDIAN_CC_EMI_GST_BP, req.taxBp)
        assertTrue(req.upfrontDiscount > 0L, "No-Cost EMI should compute upfront merchant discount")
    }

    @Test
    fun accountHistoryShowsActiveEmisAndOnEmiSemantics() {
        val (card, cat) = seedCard()
        seedLaptopEmi(card, cat)

        compose.setContent {
            env.Content {
                AccountHistoryPage(accountId = card.id!!)
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Active EMIs").assertIsDisplayed()
        compose.onNodeWithContentDescription(", on EMI", substring = true).assertIsDisplayed()
        compose.onNodeWithText("On EMI", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun insightsTogglesCashFlowVsPurchasesWhenFinancedPurchasesExist() {
        val (card, cat) = seedCard()
        seedLaptopEmi(card, cat)

        compose.setContent {
            env.Content {
                InsightsScreen()
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Cash flow").assertIsDisplayed()
        compose.onNodeWithText("Purchases").assertIsDisplayed()
        compose.onNodeWithText("Purchases").performClick()
        compose.waitForIdle()
        assertTrue(
            compose.onAllNodesWithText("60,000", substring = true).fetchSemanticsNodes().isNotEmpty(),
            "Purchases (Accrual) mode should display the full ₹60,000 purchase amount",
        )
    }

    @Test
    fun transactionDetailsShowsConvertToEmiButton() {
        val (card, cat) = seedCard()
        val swipe = runBlocking {
            finance.saveTransaction(
                FinanceTransaction(
                    type = TransactionType.Expense,
                    amount = 24_000_00L,
                    accountId = card.id!!,
                    categoryId = cat,
                    occurredAt = now,
                    payee = "Apple Store",
                    createdAt = now,
                    updatedAt = now,
                ),
            )
        }
        var convertTapped = false
        compose.setContent {
            env.Content {
                TransactionDetailsSheet(
                    transaction = swipe,
                    onAction = {},
                    onConvertToEmi = { convertTapped = true },
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Convert to EMI").assertIsDisplayed().performClick()
        assertTrue(convertTapped, "Convert to EMI button should trigger callback")
    }

    @Test
    fun subLoanAccountHistoryShowsLoanPanelWithGstAndCloseEarly() {
        val (card, cat) = seedCard()
        val created = seedLaptopEmi(card, cat)

        compose.setContent {
            env.Content {
                AccountHistoryPage(accountId = created.subLoan.id!!)
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Close early").assertIsDisplayed()
        assertTrue(
            compose.onAllNodesWithText("GST", substring = true).fetchSemanticsNodes().isNotEmpty(),
            "Sub-loan LoanPanel should display GST details",
        )
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h2400dp", fontScale = 1.6f)
    fun purchaseEmiSheetHoldsAtCompactWidthAndLargeFont() {
        val (card, cat) = seedCard()
        compose.setContent {
            env.Content {
                PurchaseEmiSheet(
                    fundingAccountId = card.id,
                    initialAmount = 45_000_00L,
                    initialCategoryId = cat,
                    initialPayee = "Camera",
                    onSave = {},
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Buy on EMI").assertIsDisplayed()
        compose.onNodeWithText("True extra cost:", substring = true).performScrollTo().assertIsDisplayed()
    }
}
