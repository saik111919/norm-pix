package com.example.normpix

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.normpix.finance.data.FinanceDatabase
import com.example.normpix.finance.data.FinanceRepository
import com.example.normpix.finance.data.TransactionQuery
import com.example.normpix.finance.domain.Account
import com.example.normpix.finance.domain.AccountKind
import com.example.normpix.finance.domain.Category
import com.example.normpix.finance.domain.CategoryType
import com.example.normpix.finance.domain.FinanceTransaction
import com.example.normpix.finance.domain.MonthKey
import com.example.normpix.finance.domain.Person
import com.example.normpix.finance.domain.RecurringRule
import com.example.normpix.finance.domain.RecurrenceFrequency
import com.example.normpix.finance.domain.SavingsGoal
import com.example.normpix.finance.domain.Tag
import com.example.normpix.finance.domain.TransactionType
import com.example.normpix.finance.domain.comparisonRange
import com.example.normpix.finance.domain.parentMap
import com.example.normpix.finance.domain.pathName
import com.example.normpix.finance.domain.rollUpToParents
import com.example.normpix.finance.domain.settledBy
import com.example.normpix.finance.domain.settledCutoff
import com.example.normpix.finance.domain.upcomingOccurrences
import com.example.normpix.finance.ui.FinanceState
import com.example.normpix.finance.ui.Hero
import com.example.normpix.finance.ui.HeroAmount
import com.example.normpix.finance.ui.HeroWeather
import com.example.normpix.finance.ui.PaletteColors
import com.example.normpix.finance.ui.categoryPalette
import com.example.normpix.finance.ui.rememberFinanceState
import com.example.normpix.navigation.LocalTabVisible
import com.example.normpix.reminders.RemindersDatabase
import com.example.normpix.settings.AppPrefsState
import com.example.normpix.settings.collectPreference
import com.example.normpix.testing.TestEnvironment
import com.example.normpix.ui.components.FrostedBackdrop
import com.example.normpix.ui.components.LocalLiveMotion
import com.example.normpix.ui.components.SvgCache
import com.example.normpix.ui.components.frostedGlass
import com.example.normpix.ui.components.frostedSource
import com.example.normpix.ui.components.rememberFrostedBackdrop
import java.time.LocalDateTime
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Verifies the performance and smoothness guarantees across recomposition scoping, off-screen animation pausing,
 * frosted backdrop consumer gating, SVG raster caching, O(1) finance lookups, batched repository snapshots, and WAL mode.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h900dp")
class PerformanceSmoothnessTest {
    @get:Rule
    val compose = createComposeRule()

    private lateinit var env: TestEnvironment

    @Before
    fun setUp() {
        env = TestEnvironment("perf_smoothness")
    }

    @After
    fun tearDown() = env.close()

    @Test
    fun collectPreferenceSkipsRecompositionForUnrelatedWrites() {
        var compositions = 0
        var observed = false
        compose.setContent {
            env.Content {
                val hidden by env.preferences.collectPreference(AppPrefsState::amountsHidden)
                val current = hidden
                SideEffect {
                    compositions++
                    observed = current
                }
            }
        }
        compose.waitForIdle()
        val baseline = compositions
        assertFalse(observed)

        // Writing unrelated preferences must not trigger recomposition.
        env.preferences.setHeroWeather(false)
        env.preferences.setFooterBlurEnabled(false)
        env.preferences.markNotificationsSeen(setOf("n1", "n2"))
        compose.waitForIdle()
        assertEquals(baseline, compositions, "unrelated preference writes must not recompose")

        // Writing the observed preference must recompose once with the updated value.
        env.preferences.setAmountsHidden(true)
        compose.waitForIdle()
        assertEquals(baseline + 1, compositions, "changing observed preference should recompose once")
        assertTrue(observed)
    }

    @Test
    fun rememberFinanceStateIgnoresUnrelatedPreferences() {
        var compositions = 0
        var hiddenObserved = false
        compose.setContent {
            env.Content {
                val finance = rememberFinanceState()
                SideEffect {
                    compositions++
                    hiddenObserved = finance.amountsHidden
                }
            }
        }
        compose.waitForIdle()
        val baseline = compositions
        assertFalse(hiddenObserved)

        env.preferences.setHeroWeather(false)
        env.preferences.setFooterBlurEnabled(false)
        env.preferences.markNotificationsSeen(setOf("k1"))
        compose.waitForIdle()
        assertEquals(baseline, compositions, "rememberFinanceState should ignore unrelated preferences")

        env.preferences.setAmountsHidden(true)
        compose.waitForIdle()
        assertEquals(baseline + 1, compositions)
        assertTrue(hiddenObserved)
    }

    @Test
    fun heroWeatherStopsTickingWhenTabIsNotVisible() {
        var tabVisible by mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalLiveMotion provides true, LocalTabVisible provides tabVisible) {
                env.Content {
                    Box(Modifier.testTag("hero").width(379.dp)) {
                        Hero(weather = HeroWeather.Rain) { HeroAmount("₹1,384.00") }
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(1_000)

        fun shot(): ImageBitmap = compose.onNodeWithTag("hero").captureToImage()
        fun same(a: ImageBitmap, b: ImageBitmap): Boolean = a.asAndroidBitmap().sameAs(b.asAndroidBitmap())

        // Hidden tab: weather clock is paused so pixels stay identical across ticks.
        val hiddenBefore = shot()
        compose.mainClock.advanceTimeBy(400)
        assertTrue(same(hiddenBefore, shot()), "hero weather must pause when LocalTabVisible is false")

        // Switching back to the visible tab resumes animation.
        tabVisible = true
        compose.mainClock.advanceTimeBy(100)
        val visibleBefore = shot()
        compose.mainClock.advanceTimeBy(400)
        assertFalse(same(visibleBefore, shot()), "hero weather should animate when LocalTabVisible is true")
    }

    @Test
    fun frostedBackdropTracksActiveGlassConsumers() {
        var blurOn by mutableStateOf(false)
        var captured: FrostedBackdrop? = null
        compose.setContent {
            env.Content {
                val backdrop = rememberFrostedBackdrop()
                captured = backdrop
                Box(Modifier.size(200.dp)) {
                    Box(Modifier.fillMaxSize().frostedSource(backdrop).background(Color.Red))
                    Box(
                        Modifier
                            .align(Alignment.Center)
                            .size(80.dp, 32.dp)
                            .frostedGlass(backdrop, RectangleShape, blurAvailable = blurOn),
                    )
                }
            }
        }
        compose.waitForIdle()
        assertEquals(0, captured?.consumers, "no glass consumers when blur is unavailable")

        blurOn = true
        compose.waitForIdle()
        assertEquals(1, captured?.consumers, "active glass modifier registers a consumer")

        blurOn = false
        compose.waitForIdle()
        assertEquals(0, captured?.consumers, "disposing glass modifier releases consumer")
    }

    @Test
    fun svgCacheReusesRasterizedBitmapsAndAppliesTint() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val path = "banks/airp_symbol.svg"
        val svg = assertNotNull(SvgCache.get(context, path), "expected bundled SVG asset")

        SvgCache.clearBitmaps()
        val before = SvgCache.bitmapCount()
        val first = assertNotNull(SvgCache.raster(svg, path, 64, 64, tint = null))
        val second = assertNotNull(SvgCache.raster(svg, path, 64, 64, tint = null))
        assertSame(first, second, "identical SVG size/tint should hit the bitmap cache")
        assertEquals(before + 1, SvgCache.bitmapCount(), "cache should rasterize once")

        val tintedFirst = assertNotNull(SvgCache.raster(svg, path, 64, 64, tint = Color.Red))
        val tintedSecond = assertNotNull(SvgCache.raster(svg, path, 64, 64, tint = Color.Red))
        assertSame(tintedFirst, tintedSecond, "tinted SVG should hit the bitmap cache")

        val pixels = tintedFirst.toPixelMap()
        var coloredPixels = 0
        for (y in 0 until pixels.height) {
            for (x in 0 until pixels.width) {
                val c = pixels[x, y]
                if (c.alpha > 0.5f) {
                    coloredPixels++
                    assertTrue(c.red > 0.9f && c.green < 0.1f && c.blue < 0.1f, "expected red-tinted pixel, got $c")
                }
            }
        }
        assertTrue(coloredPixels > 0, "expected visible tinted pixels")
    }

    @Test
    fun financeStateIndexedLookupsAndCategoryPathsMatchLegacyBehavior() {
        val now = LocalDateTime.of(2026, 11, 10, 12, 0)
        val a1 = Account(id = 1, name = "Bank", kind = AccountKind.Bank, createdAt = now, updatedAt = now)
        val a2 = Account(id = 2, name = "Old Card", kind = AccountKind.Card, archived = true, createdAt = now, updatedAt = now)
        val parent = Category(id = 10, name = "Food", type = CategoryType.Expense, icon = "food", color = 1, createdAt = now, updatedAt = now)
        val sub = Category(id = 11, name = "Groceries", type = CategoryType.Expense, icon = "groceries", color = 1, parentId = 10, createdAt = now, updatedAt = now)
        val p1 = Person(id = 20, name = "Alex", createdAt = now, updatedAt = now)
        val p2 = Person(id = 21, name = "Sam", archived = true, createdAt = now, updatedAt = now)
        val tag = Tag(id = 30, name = "Work", createdAt = now)
        val goal = SavingsGoal(id = 40, name = "Trip", target = 50_000, createdAt = now, updatedAt = now)

        val state = FinanceState(
            accounts = listOf(a1, a2),
            categories = listOf(parent, sub),
            balances = mapOf(1L to 120_000L, 2L to -35_000L),
            people = listOf(p1, p2),
            tags = listOf(tag),
            goals = listOf(goal),
        )

        assertEquals(a1, state.account(1))
        assertEquals(a2, state.account(2))
        assertNull(state.account(999))
        assertNull(state.account(null))
        assertEquals(listOf(a1), state.activeAccounts)

        assertEquals(parent, state.category(10))
        assertEquals(sub, state.category(11))
        assertEquals(state.categories.pathName(parent), state.categoryPath(parent))
        assertEquals(state.categories.pathName(sub), state.categoryPath(sub))

        assertEquals(p1, state.person(20))
        assertEquals(listOf(p1), state.activePeople)
        assertEquals(tag, state.tag(30))
        assertEquals(goal, state.goal(40))

        assertEquals(85_000L, state.totalBalance)
        assertEquals(120_000L, state.heldBalance)
        assertEquals(35_000L, state.owedBalance)
    }

    @Test
    fun batchedRepositorySnapshotsMatchIndividualQueries() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val now = LocalDateTime.of(2026, 11, 15, 14, 0)
        val repo = FinanceRepository(
            FinanceDatabase(context, name = null, clock = { now }),
            clock = { now },
            dispatcher = Dispatchers.Unconfined,
        )
        try {
            val cash = repo.accounts().first()
            val cashId = assertNotNull(cash.id)
            val expenseCats = repo.categories().filter { it.type == CategoryType.Expense && it.parentId == null }
            val incomeCat = repo.categories().first { it.type == CategoryType.Income && it.parentId == null }
            val parent = expenseCats[0]
            val sub = repo.saveCategory(
                Category(
                    name = "Coffee",
                    type = CategoryType.Expense,
                    icon = parent.icon,
                    color = parent.color,
                    parentId = parent.id,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
            val archivedCat = repo.saveCategory(
                Category(
                    name = "Legacy",
                    type = CategoryType.Expense,
                    icon = parent.icon,
                    color = parent.color,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
            val person = repo.savePerson(Person(name = "Priya", createdAt = now, updatedAt = now))
            val tag = repo.saveTag(Tag(name = "Daily", createdAt = now))
            repo.saveGoal(SavingsGoal(name = "Laptop", target = 100_000, createdAt = now, updatedAt = now))

            val month = MonthKey.of(now)
            repo.setBudget(categoryId = null, from = month, amount = 500_000)
            repo.setBudget(categoryId = parent.id, from = month, amount = 200_000)
            repo.setBudget(categoryId = archivedCat.id, from = month, amount = 50_000)
            repo.setCategoryArchived(assertNotNull(archivedCat.id), archived = true)

            // Past month, current month, and upcoming transactions
            repo.saveTransaction(
                FinanceTransaction(
                    type = TransactionType.Expense,
                    amount = 25_000,
                    accountId = cashId,
                    categoryId = sub.id,
                    occurredAt = now.minusMonths(1),
                    payee = "Cafe Last Month",
                    createdAt = now,
                    updatedAt = now,
                ),
            )
            repo.saveTransaction(
                FinanceTransaction(
                    type = TransactionType.Expense,
                    amount = 40_000,
                    accountId = cashId,
                    categoryId = sub.id,
                    occurredAt = now.minusHours(2),
                    payee = "Cafe Today",
                    personId = person.id,
                    tagIds = setOf(assertNotNull(tag.id)),
                    createdAt = now,
                    updatedAt = now,
                ),
            )
            repo.saveTransaction(
                FinanceTransaction(
                    type = TransactionType.Income,
                    amount = 150_000,
                    accountId = cashId,
                    categoryId = incomeCat.id,
                    occurredAt = now.minusDays(1),
                    payee = "Salary",
                    createdAt = now,
                    updatedAt = now,
                ),
            )
            repo.saveTransaction(
                FinanceTransaction(
                    type = TransactionType.Expense,
                    amount = 12_000,
                    accountId = cashId,
                    categoryId = parent.id,
                    occurredAt = now.plusDays(3),
                    payee = "Upcoming Bill",
                    createdAt = now,
                    updatedAt = now,
                ),
            )
            repo.saveRecurringRule(
                RecurringRule(
                    type = TransactionType.Expense,
                    amount = 9_900,
                    accountId = cashId,
                    categoryId = parent.id,
                    payee = "Internet",
                    frequency = RecurrenceFrequency.Monthly,
                    interval = 1,
                    startDate = now.plusDays(2),
                    nextDate = now.plusDays(2),
                    createdAt = now,
                    updatedAt = now,
                ),
            )

            // 1. referenceData() matches individual queries
            val ref = repo.referenceData()
            val asOf = repo.settledCutoff()
            assertEquals(repo.accounts(), ref.accounts)
            assertEquals(repo.categories(), ref.categories)
            assertEquals(asOf, ref.asOf)
            assertEquals(repo.accountBalances(asOf), ref.balances)
            assertEquals(repo.countFrom(asOf), ref.upcomingCount)
            assertEquals(repo.defaultAccountId(), ref.defaultAccountId)
            assertEquals(repo.currencyCode(), ref.currencyCode)
            assertEquals(repo.customBanks(), ref.customBanks)
            assertEquals(repo.people(), ref.people)
            assertEquals(repo.tags(), ref.tags)
            assertEquals(repo.goals(), ref.goals)
            assertEquals(repo.debts(), ref.debts)

            // 2. loadHomeSnapshot() matches individual queries
            val home = repo.loadHomeSnapshot(now, comingUpDays = 7L, topLimit = 5)
            val soFar = month.range.settledBy(asOf)
            val compare = comparisonRange(month, now.toLocalDate())
            val parents = repo.categories().parentMap()
            assertEquals(month, home.month)
            assertEquals(repo.summary(soFar), home.summary)
            assertEquals(repo.summary(compare), home.previous)
            assertEquals(repo.transactions(TransactionQuery(before = asOf), limit = 5).items, home.recent)
            assertEquals(rollUpToParents(repo.categoryTotals(soFar, TransactionType.Expense), parents).take(5), home.topSpending)
            assertEquals(
                rollUpToParents(repo.categoryTotals(compare, TransactionType.Expense), parents).associate { it.categoryId to it.amount },
                home.previousSpending,
            )
            assertEquals(repo.budgetOverview(month, asOf = asOf), home.budgets)
            val expectedUpcoming = repo.recurringRules()
                .filter { it.active && !it.isFinished }
                .flatMap { r -> upcomingOccurrences(r, 8).filter { !it.isAfter(now.plusDays(7)) }.map { it to r } }
                .sortedBy { it.first }
            assertEquals(expectedUpcoming, home.upcoming)

            // 3. loadInsightsSnapshot() matches individual queries
            val insights = repo.loadInsightsSnapshot(
                range = soFar,
                comparison = compare,
                before = month.previous.range,
                trendMonth = month,
                asOf = asOf,
            )
            assertEquals(repo.summary(soFar), insights.summary)
            assertEquals(repo.summary(compare), insights.previous)
            assertEquals(rollUpToParents(repo.categoryTotals(compare, TransactionType.Expense), parents), insights.previousExpenses)
            assertEquals(rollUpToParents(repo.categoryTotals(soFar, TransactionType.Expense), parents), insights.expenses)
            assertEquals(rollUpToParents(repo.categoryTotals(soFar, TransactionType.Income), parents), insights.income)
            assertEquals(repo.dailyTotals(soFar, TransactionType.Expense), insights.daily)
            assertEquals(repo.dailyTotals(month.previous.range, TransactionType.Expense), insights.previousDaily)
            assertEquals(repo.monthlyTotals(month.addMonths(-5), month, asOf = asOf), insights.trend)
            assertEquals(repo.firstActiveMonth() != null, insights.hasAnyData)
            assertEquals(repo.peopleSpending(soFar), insights.people)

            // 4. loadHistoryPage() matches individual queries
            val historyQuery = TransactionQuery(range = month.range, before = asOf)
            val upcomingQuery = TransactionQuery(notBefore = asOf)
            val history = repo.loadHistoryPage(
                query = historyQuery,
                upcomingQuery = upcomingQuery,
                pageSize = 40,
                upcomingMax = 50,
                lockedPersonId = null,
            )
            val directPage = repo.transactions(historyQuery, limit = 40)
            assertEquals(directPage.items, history.page.items)
            assertEquals(directPage.next, history.page.next)
            assertEquals(repo.summaryFor(historyQuery), history.summary)
            assertEquals(repo.transactions(upcomingQuery, limit = 50).items.asReversed(), history.upcoming)
            assertEquals(repo.summaryFor(upcomingQuery), history.upcomingSummary)
            assertTrue(history.hasAnyData)
        } finally {
            repo.close()
        }
    }

    @Test
    fun categoryPaletteIsSharedAcrossSeparateCompositions() {
        var first: List<PaletteColors>? = null
        var second: List<PaletteColors>? = null
        compose.setContent {
            env.Content {
                Box { first = categoryPalette() }
                Box { second = categoryPalette() }
            }
        }
        compose.waitForIdle()
        assertNotNull(first)
        assertSame(first, second, "categoryPalette should reuse the cached palette across sibling rows")
    }

    @Test
    fun onDiskDatabasesEnableWriteAheadLogging() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val finName = "perf_wal_finance.db"
        val remName = "perf_wal_reminders.db"
        val finFile = context.getDatabasePath(finName)
        val remFile = context.getDatabasePath(remName)
        SQLiteDatabase.deleteDatabase(finFile)
        SQLiteDatabase.deleteDatabase(remFile)
        try {
            FinanceDatabase(context, name = finName).use { db ->
                val mode = db.writableDatabase.query("PRAGMA journal_mode").use { c ->
                    if (c.moveToFirst()) c.getString(0) else ""
                }
                assertEquals("wal", mode.lowercase(), "FinanceDatabase should run in WAL mode on disk")
            }
            RemindersDatabase(context, name = remName).use { db ->
                val mode = db.writableDatabase.query("PRAGMA journal_mode").use { c ->
                    if (c.moveToFirst()) c.getString(0) else ""
                }
                assertEquals("wal", mode.lowercase(), "RemindersDatabase should run in WAL mode on disk")
            }
        } finally {
            SQLiteDatabase.deleteDatabase(finFile)
            SQLiteDatabase.deleteDatabase(remFile)
        }
    }
}
