package com.example.normpix.finance.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.rounded.TrendingFlat
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.EventRepeat
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import com.example.normpix.ui.components.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.normpix.finance.data.FinanceRepository
import com.example.normpix.finance.domain.CategoryChange
import com.example.normpix.finance.domain.CategoryTotal
import com.example.normpix.finance.domain.DailyTotal
import com.example.normpix.finance.domain.DateRange
import com.example.normpix.finance.domain.MoneyFormatter
import com.example.normpix.finance.domain.MonthKey
import com.example.normpix.finance.domain.MonthTotals
import com.example.normpix.finance.domain.PeopleSpending
import com.example.normpix.finance.domain.PeriodSummary
import com.example.normpix.finance.domain.SpendingMode
import com.example.normpix.finance.domain.TransactionType
import com.example.normpix.finance.domain.categoryChanges
import com.example.normpix.finance.domain.percentLabel
import com.example.normpix.finance.domain.comparisonRange
import com.example.normpix.finance.domain.isInProgress
import com.example.normpix.finance.domain.largestDecrease
import com.example.normpix.finance.domain.largestIncrease
import com.example.normpix.finance.domain.relativeChange
import com.example.normpix.finance.domain.settledBy
import com.example.normpix.finance.domain.shareOf
import com.example.normpix.navigation.AmountsVisibilityButton
import com.example.normpix.navigation.AppNavigator
import com.example.normpix.navigation.LocalAppContainer
import com.example.normpix.navigation.LocalNavigator
import com.example.normpix.settings.AppPrefsState
import com.example.normpix.settings.InsightsCategoriesLayout
import com.example.normpix.settings.collectPreference
import com.example.normpix.ui.components.AdaptiveColumns
import com.example.normpix.ui.components.AppEmptyState
import com.example.normpix.ui.components.AppErrorState
import com.example.normpix.ui.components.AppLoadingState
import com.example.normpix.ui.components.AppPage
import com.example.normpix.ui.components.LeadingIcon
import com.example.normpix.ui.components.ListRow
import com.example.normpix.ui.components.ListSection
import com.example.normpix.ui.components.LocalOverlays
import com.example.normpix.ui.components.RevealVisibility
import com.example.normpix.ui.components.SectionSubheader
import com.example.normpix.ui.theme.AppLayout
import com.example.normpix.ui.theme.AppSpacing
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** What Insights shows: one month (the default), or days the user picked. */
private sealed interface InsightsPeriod {
    /** The days shown. */
    val range: DateRange

    /** How many days are shown. */
    val days: Int

    /** As many days, just before [range] (the month before, for a month): the hero's dashed line is drawn from them. */
    val before: DateRange

    /** How many days [before] has. */
    val beforeDays: Int

    /** The part of [before] the figures are set against: the same number of days while the period is still going. */
    fun comparison(today: LocalDate): DateRange

    /** True while [today] is one of the days shown. */
    fun stillGoing(today: LocalDate): Boolean

    data class Month(val month: MonthKey) : InsightsPeriod {
        override val range: DateRange get() = month.range
        override val days: Int get() = month.dayCount
        override val before: DateRange get() = month.previous.range
        override val beforeDays: Int get() = month.previous.dayCount
        override fun comparison(today: LocalDate): DateRange = comparisonRange(month, today)
        override fun stillGoing(today: LocalDate): Boolean = isInProgress(month, today)
    }

    data class Days(override val range: DateRange) : InsightsPeriod {
        override val days: Int get() = dayCount(range)
        override val before: DateRange get() = DateRange(range.start.minusDays(days.toLong()), range.start)
        override val beforeDays: Int get() = days

        // The first as many days of [before] as have passed of the range, as a month in progress is set against the
        // same days of the month before - so the pill says what the hero's two lines show where they end.
        override fun comparison(today: LocalDate): DateRange =
            DateRange(before.start, before.start.plusDays(elapsedDays(range.start, days, today).toLong()))

        override fun stillGoing(today: LocalDate): Boolean = today.atStartOfDay() in range
    }
}

/** Everything Insights shows for one period, read in one pass. */
private class InsightsData(
    val period: InsightsPeriod,
    val mode: SpendingMode,
    val summary: PeriodSummary,
    /** The comparable slice of the period before (see [InsightsPeriod.comparison]): the same days while [inProgress], else all of it. */
    val previous: PeriodSummary,
    val previousExpenses: List<CategoryTotal>,
    val inProgress: Boolean,
    val expenses: List<CategoryTotal>,
    val income: List<CategoryTotal>,
    val daily: List<DailyTotal>,
    /** What went out on each day of the whole period before: the hero's reference line. */
    val previousDaily: List<DailyTotal>,
    /** The months up to the one shown; nothing while days that were picked are shown. */
    val trend: List<MonthTotals>,
    val hasAnyData: Boolean,
    /** What the period's spending came to on each person; nothing when no expense names one. */
    val people: PeopleSpending = PeopleSpending.Empty,
    /** True when the ledger has any bulk-purchase EMIs (so Insights offers the Cash flow / Purchases view switch). */
    val hasFinancedPurchases: Boolean = false,
) {
    /** The month shown, or null while days that were picked are. */
    val month: MonthKey? get() = (period as? InsightsPeriod.Month)?.month

    /** The first day shown. */
    val start: LocalDateTime get() = period.range.start

    /** "in October", or "from 3 Oct to 15 Oct" ("on 15 Oct" for one day): the period after a verb. */
    val within: String
        get() = when (val p = period) {
            is InsightsPeriod.Month -> "in ${monthLabel(p.month)}"
            is InsightsPeriod.Days ->
                if (p.days == 1) "on ${shortDate(p.range.start)}" else "from ${shortDate(p.range.start)} to ${shortDate(p.range.end.minusDays(1))}"
        }

    /** One category's transactions over the period shown. */
    fun openCategory(navigator: AppNavigator, categoryId: Long) {
        when (val p = period) {
            is InsightsPeriod.Month -> navigator.openCategoryHistory(categoryId, p.month)
            is InsightsPeriod.Days -> navigator.openCategoryHistory(categoryId, p.range)
        }
    }

    companion object {
        suspend fun load(repo: FinanceRepository, period: InsightsPeriod, mode: SpendingMode): InsightsData {
            val today = LocalDate.now()
            // As of today: what is dated ahead in the period is upcoming, and counts on its own day (see settledCutoff).
            val asOf = today.plusDays(1).atStartOfDay()
            val range = period.range.settledBy(asOf)
            val compare = period.comparison(today)
            val snap = repo.loadInsightsSnapshot(
                range = range,
                comparison = compare,
                before = period.before,
                trendMonth = (period as? InsightsPeriod.Month)?.month,
                asOf = asOf,
                mode = mode,
            )
            return InsightsData(
                period = period,
                mode = mode,
                summary = snap.summary,
                previous = snap.previous,
                previousExpenses = snap.previousExpenses,
                inProgress = period.stillGoing(today),
                expenses = snap.expenses,
                income = snap.income,
                daily = snap.daily,
                previousDaily = snap.previousDaily,
                trend = snap.trend,
                hasAnyData = snap.hasAnyData,
                people = snap.people,
                hasFinancedPurchases = snap.hasFinancedPurchases,
            )
        }
    }
}

/**
 * The Insights tab: answers "where did my money go?", "am I spending more than
 * usual?" and "how did this month build up?" for one month at a time - or, when
 * asked, for days picked from the calendar ("Dates" beside the month).
 * Transfers are never counted as income or spending.
 */
@Composable
fun InsightsScreen(listState: LazyListState = rememberLazyListState()) {
    val actions = rememberFinanceActions()
    var month by remember { mutableStateOf(MonthKey.of(LocalDateTime.now())) }
    // Days picked from the calendar, shown instead of the month until "By month"; the month is kept for coming back to.
    var picked by remember { mutableStateOf<DateRange?>(null) }
    var picking by remember { mutableStateOf(false) }
    var spendingMode by remember { mutableStateOf(SpendingMode.CashFlow) }
    val chosen = picked
    val period: InsightsPeriod = if (chosen != null) InsightsPeriod.Days(chosen) else InsightsPeriod.Month(month)
    val result by rememberFinanceQuery(period to spendingMode) { InsightsData.load(this, period, spendingMode) }

    AppPage(
        title = "Insights",
        actions = { AmountsVisibilityButton() },
        maxWidth = AppLayout.maxWideContentWidth,
        listState = listState,
        insetBottom = false,
    ) {
        item(key = "month") {
            // Clear of the hero under it by the gap the hero keeps from what follows it on Home.
            Column(
                Modifier.fillMaxWidth().padding(AppSpacing.page).padding(bottom = AppSpacing.md),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (chosen == null) {
                    MonthSwitcher(
                        month = month,
                        latest = MonthKey.of(LocalDateTime.now()),
                        onChanged = { month = it },
                        modifier = Modifier.widthIn(max = 480.dp),
                        trailing = { MonthScopeButton("Dates", onClick = { picking = true }, icon = Icons.Rounded.DateRange) },
                    )
                } else {
                    DateRangeSwitcher(
                        range = chosen,
                        onChange = { picking = true },
                        onByMonth = { picked = null },
                        modifier = Modifier.widthIn(max = 480.dp),
                    )
                }
                val loadedData = (result as? AsyncValue.Data)?.value
                if (loadedData?.hasFinancedPurchases == true || spendingMode == SpendingMode.Accrual) {
                    Spacer(Modifier.height(AppSpacing.md))
                    SpendingModeToggle(
                        mode = spendingMode,
                        onSelect = { spendingMode = it },
                        modifier = Modifier.widthIn(max = 480.dp),
                    )
                }
            }
        }
        item(key = "content") {
            Column(Modifier.padding(AppSpacing.page)) {
                when (val value = result) {
                    is AsyncValue.Loading -> AppLoadingState(label = "Loading insights")
                    is AsyncValue.Failure -> AppErrorState(
                        title = "Couldn't load this",
                        message = "Your data is safe on this device. Try again.",
                    )
                    is AsyncValue.Data -> {
                        val data = value.value
                        if (!data.hasAnyData) {
                            AppEmptyState(
                                icon = Icons.Outlined.Insights,
                                title = "Nothing to show yet",
                                message = "Add a few transactions to see your spending patterns.",
                                actionLabel = "Add expense",
                                actionIcon = Icons.Rounded.Add,
                                onAction = { actions.addTransaction() },
                            )
                        } else {
                            // Reading order, this month before the months around it (research, 2026-11-13; both reports): the answer
                            // and how it compares, how it built up, what it is made of - each category with what changed in it, so
                            // there is no second list of the same categories - who it was for, then the months it sits among and,
                            // one tap away, the supporting detail.
                            val hasActivity = data.summary.count > 0
                            val hasDetail = data.daily.isNotEmpty() || data.income.isNotEmpty()
                            AdaptiveColumns(
                                narrow = {
                                    if (hasActivity) Snapshot(data) else EmptyMonth(data, onAdd = { actions.addTransaction() })
                                    if (hasActivity) PacePanel(data)
                                    if (data.expenses.isNotEmpty()) WhereMoneyWent(data)
                                    if (data.expenses.isNotEmpty()) ByPerson(data)
                                    // The way on to the year by tag (a page of its own: a financial year, not this month).
                                    YearByTagLink()
                                    Trend(data)
                                    if (hasDetail) MoreDetail(data)
                                    Footnote()
                                },
                                left = {
                                    if (hasActivity) Snapshot(data) else EmptyMonth(data, onAdd = { actions.addTransaction() })
                                    if (hasActivity) PacePanel(data)
                                    if (data.expenses.isNotEmpty()) WhereMoneyWent(data)
                                    if (data.expenses.isNotEmpty()) ByPerson(data)
                                    YearByTagLink()
                                },
                                right = {
                                    Trend(data)
                                    if (hasDetail) MoreDetail(data)
                                    Footnote()
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    if (picking) {
        DateRangePickerFor(
            initial = picked,
            onPicked = {
                picked = it
                picking = false
            },
            onDismiss = { picking = false },
            latest = LocalDate.now(),
        )
    }
}

/** Switches Insights between Cash flow (monthly EMI payments) and Purchases (full upfront amount). */
@Composable
private fun SpendingModeToggle(
    mode: SpendingMode,
    onSelect: (SpendingMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val options = remember {
        SpendingMode.entries.map {
            ChoiceOption(
                key = it,
                label = it.label,
                icon = when (it) {
                    SpendingMode.CashFlow -> Icons.Outlined.EventRepeat
                    SpendingMode.Accrual -> Icons.AutoMirrored.Outlined.ReceiptLong
                },
            )
        }
    }
    Column(
        modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ConnectedChoiceRow(
            options = options,
            selected = mode,
            onSelect = onSelect,
            modifier = Modifier.semantics { contentDescription = "How EMI purchases are counted" },
        )
        Spacer(Modifier.height(AppSpacing.xs))
        Text(
            when (mode) {
                SpendingMode.CashFlow -> "Cash flow counts monthly EMI payments as they fall due."
                SpendingMode.Accrual -> "Purchases counts the full upfront amount on the day you bought it."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = AppSpacing.sm),
        )
    }
}

/** A titled block on one tonal segment. */
@Composable
private fun Panel(title: String, footer: String? = null, content: @Composable () -> Unit) {
    ListSection(title = title, footer = footer) {
        item { Column(Modifier.padding(AppSpacing.lg)) { content() } }
    }
}

/** Rounded integer average (no floating point in money). */
private fun average(total: Long, count: Int): Long = if (count <= 0) 0 else (total + count / 2) / count

/** Which of the days from [start] [day] is, counting [start] as 1 (a month's day of the month). */
private fun dayNumber(start: LocalDateTime, day: LocalDate): Int = ChronoUnit.DAYS.between(start.toLocalDate(), day).toInt() + 1

/** How many of the [days] from [start] have passed by [today]: all of them once they are over, none before they begin. */
private fun elapsedDays(start: LocalDateTime, days: Int, today: LocalDate = LocalDate.now()): Int =
    dayNumber(start, today).coerceIn(0, days)

/** Running totals at the end of each of the first [days] days from [start], from what went out on each day. */
private fun runningTotalsFrom(daily: List<DailyTotal>, start: LocalDateTime, days: Int): List<Long> {
    val totals = LongArray(days)
    for (d in daily) {
        val i = dayNumber(start, d.day) - 1
        if (i in 0 until days) totals[i] += d.amount
    }
    for (i in 1 until days) totals[i] += totals[i - 1]
    return totals.toList()
}

/**
 * What the comparison is against, in words: "the same days of September" while this month is still going, else
 * "September"; for days that were picked, "the 13 days before" (or the same days of them, while they are still going).
 */
private fun comparisonBasis(data: InsightsData): String = when (val p = data.period) {
    is InsightsPeriod.Month ->
        if (data.inProgress) "the same days of ${monthLabel(p.month.previous)}" else monthLabel(p.month.previous)
    is InsightsPeriod.Days -> when {
        p.days == 1 -> "the day before"
        elapsedDays(p.range.start, p.days) in 1 until p.days -> "the same days of the ${p.days} days before"
        else -> "the ${p.days} days before"
    }
}

/**
 * What every comparison on this screen says it is against, in the one phrase the hero uses ("this time last month", or the month's
 * name once it is over): the hero's verdict and each category's change must not name the same thing two ways.
 */
private fun heroBasis(data: InsightsData): String = when (val period = data.period) {
    is InsightsPeriod.Month -> if (data.inProgress) "this time last month" else monthLabel(period.month.previous)
    is InsightsPeriod.Days -> comparisonBasis(data)
}

/**
 * The one answer the screen exists for, as the hero (the same group as Home's): how much went out and a sentence saying how that
 * compares with last month. Under it, what came in and what was left over. How the month built up is the panel under the hero.
 */
@Composable
private fun Snapshot(data: InsightsData) {
    val finance = rememberFinanceState()
    val money = finance.money
    val s = data.summary
    val net = s.net
    val change = relativeChange(s.expense, data.previous.expense)

    Hero(
        tiles = listOf(
            { slot ->
                HeroTile(slot, HeroTone.Secondary) { HeroFigure(label = "Income", value = money.format(s.income)) }
            },
            { slot ->
                HeroTile(slot, HeroTone.Tertiary) {
                    HeroFigure(label = if (net < 0) "Overspent" else "Saved", value = money.format(abs(net)))
                }
            },
        ),
    ) {
        val period = data.period
        Column(Modifier.semantics(mergeDescendants = true) {}) {
            HeroEyebrow(
                when (period) {
                    is InsightsPeriod.Month -> if (data.inProgress) "Spent this month" else "Spent in ${monthLabel(period.month)}"
                    is InsightsPeriod.Days -> "Spent ${data.within}"
                },
            )
            HeroAmount(money.format(s.expense))
        }
        if (change != null) {
            Spacer(Modifier.height(AppSpacing.sm))
            // The verdict as a sentence with the amount (research, 2026-11-13: Apple Card puts "how much more or less than the
            // previous period" under its total): the difference in rupees first, the percentage after it.
            HeroChangePill(
                trendIcon(change),
                verdict(change = change, difference = s.expense - data.previous.expense, basis = heroBasis(data), money = money),
            )
        }
    }
}

/** "₹4,100 less than this time last month (7%)": what the gap is, in money, then as a share. "About the same as ..." when it is. */
internal fun verdict(change: Double, difference: Long, basis: String, money: MoneyFormatter): String {
    val percent = (abs(change) * 100).roundToInt()
    if (percent == 0 || difference == 0L) return "About the same as $basis"
    return "${money.format(abs(difference), trimZeroFraction = true)} ${if (difference < 0) "less" else "more"} than $basis ($percent%)"
}

/**
 * The month building up day by day, the month before dashed behind it, so "more or less than usual" is a gap you can see on any
 * day - as a panel of its own, under the hero (owner, 2026-11-13: "the chart is not quite likable"). It was the small chart inside
 * the hero card: both researchers put the main question in the biggest chart, and Apple's guidance is to give a compact screen's
 * chart the plot's whole width and to let the whole plot area be touched, which now it can. Above it, the amount the chart is
 * pointing at (the month so far, or the day touched) with the dashed line's key beside it. Nothing when there is nothing to draw.
 */
@Composable
private fun PacePanel(data: InsightsData) {
    val money = rememberFinanceState().money
    val scheme = MaterialTheme.colorScheme
    val period = data.period
    val start = data.start
    val beforeStart = period.before.start
    // Up to today in a period still going - what is dated later is upcoming, in no total yet - and all of a finished one.
    val shown = maxOf(elapsedDays(start, period.days), data.daily.maxOfOrNull { dayNumber(start, it.day) } ?: 0)
    val current = remember(data) { runningTotalsFrom(data.daily, start, shown) }
    val previous = remember(data) {
        if (data.previousDaily.isEmpty()) emptyList() else runningTotalsFrom(data.previousDaily, beforeStart, period.beforeDays)
    }
    if ((current.lastOrNull() ?: 0L) <= 0L) return
    var day by remember(data) { mutableStateOf<Int?>(null) }

    val nowLabel = when (period) {
        is InsightsPeriod.Month -> if (data.inProgress) "This month" else monthLabel(period.month)
        is InsightsPeriod.Days -> "These days"
    }
    val spokenBefore = when (period) {
        is InsightsPeriod.Month ->
            if (data.inProgress) "Same days of ${monthLabel(period.month.previous)}" else monthLabel(period.month.previous)
        is InsightsPeriod.Days -> "${daysLabel(period.days)} before"
    }
    // The dashed line's name in the key when no day is touched.
    val beforeKey = when (period) {
        is InsightsPeriod.Month -> if (data.inProgress) "Last month" else monthLabel(period.month.previous)
        is InsightsPeriod.Days -> "Days before"
    }
    val spoken = buildString {
        append("$nowLabel ${money.format(data.summary.expense)}")
        if (previous.isNotEmpty()) append(", $spokenBefore ${money.format(data.previous.expense)}")
    }
    // A dashed line is a different shape, not only a different colour (never colour alone), and quieter than the line it is behind.
    val reference = scheme.onSurfaceVariant.copy(alpha = 0.75f)
    val d = day
    val sameDay = d?.coerceAtMost(previous.size)
    val heading = when (period) {
        is InsightsPeriod.Month -> if (data.inProgress) "How this month built up" else "How ${monthLabel(period.month)} built up"
        is InsightsPeriod.Days -> "How these days built up"
    }

    // Mid-sentence "this month" and "last month" are lower case; a month's name, once it is over, keeps its capital.
    fun inSentence(label: String) = if (period is InsightsPeriod.Month && !data.inProgress) label else label.replaceFirstChar { it.lowercase() }
    Panel(
        title = heading,
        footer = if (previous.isNotEmpty()) {
            "The solid line is ${inSentence(nowLabel)}; the dashed one is ${inSentence(beforeKey)}, day for day. Touch or drag along the chart to read a day."
        } else {
            "Touch or drag along the chart to read a day."
        },
    ) {
        // What the chart points at, above it: the total so far, or the day touched. The chart says all this to a screen reader already.
        ChartReadout(
            label = if (d == null) nowLabel else shortDate(start.plusDays(d - 1L)),
            value = money.format(if (d == null) current.last() else current[d - 1]),
            modifier = Modifier.clearAndSetSemantics {},
            key = if (previous.isEmpty()) {
                null
            } else {
                {
                    ChartKey(
                        color = reference,
                        label = if (sameDay != null) "$beforeKey · ${money.compact(previous[sameDay - 1])}" else beforeKey,
                        dashed = true,
                    )
                }
            },
        )
        Spacer(Modifier.height(AppSpacing.lg))
        PaceChart(
            current = current,
            previous = previous,
            days = maxOf(period.days, period.beforeDays),
            semanticsLabel = spoken,
            lineColor = scheme.primary,
            referenceColor = reference,
            guideColor = scheme.outlineVariant,
            // The ring round the dot is the panel's own tone, so the dot sits cut out of the lines rather than stuck on them.
            ringColor = scheme.surfaceContainer,
            scrubDay = day,
            onScrub = { day = it },
            height = PACE_CHART_HEIGHT,
        )
    }
}

/** Tall enough for the gap between the two lines to be read; the old one, in the hero card, was 104 dp. */
private val PACE_CHART_HEIGHT = 168.dp

/** What the numbers are, said once, at the bottom instead of repeated under every block. */
@Composable
private fun Footnote() {
    val currency = rememberFinanceState().currency
    Text(
        "Amounts in ${currency.name} (${currency.symbol.trim()}). Transfers aren't counted. Comparisons only describe, they aren't targets.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = AppSpacing.lg, top = AppSpacing.lg, end = AppSpacing.lg, bottom = AppSpacing.xl),
    )
}

/** A month (or days) with nothing recorded: say so, and still show the trend around it so the screen isn't blank. */
@Composable
private fun EmptyMonth(data: InsightsData, onAdd: () -> Unit) {
    val month = data.month
    AppEmptyState(
        icon = Icons.Outlined.EventBusy,
        title = if (month != null) "Nothing recorded in ${monthLabelFull(month)}" else "Nothing recorded ${data.within}",
        message = if (month != null) {
            "Use the arrows above to look at another month, or add an expense."
        } else {
            "Choose other dates above, or add an expense."
        },
        actionLabel = "Add expense",
        actionIcon = Icons.Rounded.Add,
        onAction = onAdd,
    )
}

private const val COLLAPSED_ROWS = 5

/**
 * Where it went: the biggest spend named in a sentence, then the categories - ranked, each with its share, or (Settings >
 * Appearance > Layouts > Categories in Insights) as a carousel of every category. The carousel is for a month, which its panel
 * compares with the one before; days that were picked are shown as the list whatever the choice.
 */
@Composable
private fun WhereMoneyWent(data: InsightsData) {
    val layout by LocalAppContainer.current.preferences.collectPreference(AppPrefsState::insightsCategoriesLayout)
    val month = data.month
    if (layout == InsightsCategoriesLayout.Carousel && month != null) {
        WhereMoneyWentCarousel(data, month)
    } else {
        WhereMoneyWentList(data)
    }
}

/** Every category of the month as a carousel: the biggest in front, its share, comparison and budget on the panel under it. */
@Composable
private fun WhereMoneyWentCarousel(data: InsightsData, month: MonthKey) {
    val finance = rememberFinanceState()
    val navigator = LocalNavigator.current
    val overlays = LocalOverlays.current
    val scope = rememberCoroutineScope()
    val total = data.summary.expense
    val spends = remember(data, finance.categories) {
        data.expenses.map { t ->
            CategorySpend(
                categoryId = t.categoryId,
                category = finance.category(t.categoryId),
                month = month,
                amount = t.amount,
                count = t.count,
                share = shareOf(t.amount, total),
                previous = data.previousExpenses.firstOrNull { it.categoryId == t.categoryId }?.amount ?: 0L,
                budget = null,
            )
        }
    }
    val biggest = spends.first()
    Column(Modifier.fillMaxWidth()) {
        SectionSubheader("Where your money went")
        Text(
            "${biggest.name} is your biggest spend: ${percentLabel(biggest.share)} of ${monthLabel(month)}.",
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(start = AppSpacing.lg, end = AppSpacing.lg, bottom = AppSpacing.sm),
        )
        CategoryCarousel(
            spends = spends,
            onOpen = { spend ->
                scope.launch {
                    // The sheet sits above the navigation graph: it closes, and this does the navigating.
                    val seeAll = overlays.sheet<Boolean>(expandable = true) { dismiss ->
                        CategorySpendSheet(spend, onSeeAll = { dismiss(true) })
                    }
                    if (seeAll == true) data.openCategory(navigator, spend.categoryId)
                }
            },
            onSeeAll = { spend -> data.openCategory(navigator, spend.categoryId) },
        )
        Text(
            "Swipe across to change category. Tap the card for its month.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = AppSpacing.lg, top = AppSpacing.sm, end = AppSpacing.lg),
        )
    }
}

/** Where it went as the ranked list: each category a row with its share. */
@Composable
private fun WhereMoneyWentList(data: InsightsData) {
    val finance = rememberFinanceState()
    val navigator = LocalNavigator.current
    val money = finance.money
    var expanded by remember { mutableStateOf(false) }
    val totals = data.expenses
    val total = data.summary.expense

    val rows = if (expanded) totals else totals.take(COLLAPSED_ROWS)
    val biggest = totals.first()
    val biggestName = finance.category(biggest.categoryId)?.name ?: "Deleted category"

    val biggestShare = percentLabel(shareOf(biggest.amount, total))
    val month = data.month
    // What each category came to in the period it is compared with. With nothing spent then there is nothing to compare, and no
    // row says "new" about every category of a first month.
    val basis = heroBasis(data)
    val compared = data.previousExpenses.isNotEmpty()
    ListSection(
        title = "Where your money went",
        intro = if (month != null) {
            "$biggestName is your biggest spend: $biggestShare of ${monthLabel(month)}."
        } else {
            "$biggestName is your biggest spend: $biggestShare of spending ${data.within}."
        },
        footer = if (compared) "Tap a category to see its transactions. The small figure is its change from $basis." else "Tap a category to see its transactions.",
    ) {
        for (t in rows) item {
            val category = finance.category(t.categoryId)
            val name = category?.name ?: "Deleted category"
            val percent = percentLabel(shareOf(t.amount, total))
            val count = "${t.count} ${if (t.count == 1) "transaction" else "transactions"}"
            val open = { data.openCategory(navigator, t.categoryId) }
            val before = data.previousExpenses.firstOrNull { it.categoryId == t.categoryId }?.amount ?: 0L
            val change = if (compared) CategoryRowChange(delta = t.amount - before, isNew = before == 0L) else null
            CategoryShareRow(
                category = category,
                amount = t.amount,
                share = shareOf(t.amount, total),
                change = change,
                onClick = open,
                modifier = Modifier.clearAndSetSemantics {
                    val said = change?.spoken(money, basis)?.let { ", $it" }.orEmpty()
                    contentDescription = "$name, ${money.format(t.amount)}, $percent, $count$said. Show transactions"
                    role = Role.Button
                    onClick { open(); true }
                },
            )
        }
        if (totals.size > COLLAPSED_ROWS) item {
            ListRow(
                headline = if (expanded) "Show fewer" else "Show all ${totals.size} categories",
                leading = { LeadingIcon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore) },
                onClick = { expanded = !expanded },
            )
        }
    }
}

/**
 * How much of the month went on each person - the top few, with a way on to everyone. These are the same expenses as above,
 * grouped by who they were for, so they are part of the spending shown, never added to it. Where no one has been added yet
 * it is a single quiet row that explains the idea and opens People.
 */
@Composable
private fun ByPerson(data: InsightsData) {
    val finance = rememberFinanceState()
    val navigator = LocalNavigator.current
    val money = finance.money
    val spending = data.people
    if (spending.byPerson.isEmpty()) {
        // Offered only to someone who has not started: a row that explains the idea and opens People.
        if (finance.people.isEmpty()) {
            ListSection(title = "By person") {
                item {
                    ListRow(
                        headline = "See what you spend on each person",
                        supporting = "Add the people you spend on, then pick one when you record an expense.",
                        leading = { LeadingIcon(Icons.Outlined.Groups) },
                        onClick = navigator::openPeople,
                    )
                }
            }
        }
        return
    }
    val top = spending.byPerson.take(PEOPLE_ROWS)
    ListSection(
        title = "Spent on people",
        intro = "${money.format(spending.assigned)} of ${money.format(spending.totalExpense)} went on " +
            "${spending.byPerson.size} ${if (spending.byPerson.size == 1) "person" else "people"} ${data.within}.",
        footer = "The rest wasn't for anyone in particular. Tap a person to see their expenses.",
    ) {
        for (entry in top) item {
            val person = finance.person(entry.personId)
            val name = person?.name ?: "Deleted person"
            ListRow(
                headline = name,
                supporting = "${entry.count} ${if (entry.count == 1) "expense" else "expenses"} · " +
                    "${percentLabel(shareOf(entry.amount, spending.totalExpense))} of spending",
                leading = { PersonAvatar(person) },
                trailing = {
                    Text(
                        money.format(entry.amount),
                        style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
                    )
                },
                onClick = { navigator.openPerson(entry.personId) },
            )
        }
        item {
            ListRow(
                headline = if (spending.byPerson.size > top.size) "See all ${spending.byPerson.size} people" else "Open People",
                leading = { LeadingIcon(Icons.Outlined.Groups) },
                onClick = navigator::openPeople,
            )
        }
    }
}

/** How many people the Insights summary lists before sending you on to the People page. */
private const val PEOPLE_ROWS = 3

/**
 * Spending month by month, from the first month with any: one series with the month on screen emphasised and the usual
 * month dashed across it, so "am I spending more than usual?" is one look. Touching a bar reads that month above the
 * chart. Months before there was anything are left out rather than drawn as empty space; with fewer than two months there
 * is no trend to show.
 */
@Composable
private fun Trend(data: InsightsData) {
    // Only a month sits among months; days that were picked have no trend here.
    val month = data.month ?: return
    val money = rememberFinanceState().money
    val scheme = MaterialTheme.colorScheme
    val first = data.trend.indexOfFirst { it.expense > 0 }
    if (first < 0) return
    val months = data.trend.drop(first)
    if (months.size < 2) return
    // "Usual" is what the finished months came to; the month in progress is still filling up.
    val finished = if (data.inProgress) months.dropLast(1) else months
    val usual = average(finished.sumOf { it.expense }, finished.count { it.expense > 0 })
    val label = buildList {
        add("Spending by month, last ${months.size} months")
        for (m in months) add("${monthLabelFull(m.month)}: ${money.format(m.expense)}")
        if (usual > 0) add("Usual month: ${money.format(usual)}")
    }.joinToString(". ")
    var selected by remember(month, months.size) { mutableIntStateOf(months.lastIndex) }
    val pick = months[selected.coerceIn(0, months.lastIndex)]
    val stillGoing = data.inProgress && pick.month == month
    val peak = months.maxBy { it.expense }

    Panel(
        title = "Spending by month",
        footer = buildString {
            append("The last bar is ${monthLabelFull(month)}")
            if (data.inProgress) append(" so far, left out of the average")
            append(". Tap a bar to see its month.")
        },
    ) {
        // The chart says all of this to a screen reader already.
        ChartReadout(
            label = if (stillGoing) "${monthLabelFull(pick.month)} so far" else monthLabelFull(pick.month),
            value = money.format(pick.expense),
            modifier = Modifier.clearAndSetSemantics {},
        )
        Spacer(Modifier.height(AppSpacing.lg))
        BarChart(
            values = months.map { it.expense },
            money = money,
            semanticsLabel = label,
            labels = months.indices.associateWith { monthShort(months[it].month) },
            selected = selected,
            onSelect = { it?.let { index -> selected = index } },
            highlight = months.lastIndex.takeIf { data.inProgress },
        )
        Spacer(Modifier.height(AppSpacing.lg))
        ChartStats(
            first = { m ->
                ChartStatTile(
                    Icons.AutoMirrored.Rounded.TrendingFlat,
                    "Average",
                    if (usual > 0) money.format(usual, trimZeroFraction = true) else "None yet",
                    m,
                    detail = "a month",
                )
            },
            second = { m ->
                ChartStatTile(Icons.Rounded.Bolt, "Peak", money.format(peak.expense, trimZeroFraction = true), m, detail = "in ${monthShort(peak.month)}")
            },
        )
    }
}

/** The supporting detail, one tap away: day by day, and where income came from. */
@Composable
private fun MoreDetail(data: InsightsData) {
    var open by remember { mutableStateOf(false) }
    // No subheader of its own to give it room, so it keeps its distance from the footer above it.
    ListSection(modifier = Modifier.padding(top = AppSpacing.lg)) {
        item {
            ListRow(
                headline = "More detail",
                supporting = if (data.income.isNotEmpty() && data.daily.isNotEmpty()) "Day by day and income sources" else if (data.daily.isNotEmpty()) "Day by day" else "Income sources",
                trailing = { Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null) },
                onClick = { open = !open },
                modifier = Modifier.semantics { stateDescription = if (open) "Expanded" else "Collapsed" },
            )
        }
    }
    RevealVisibility(visible = open) {
        Column {
            if (data.daily.isNotEmpty()) DailySpending(data)
            if (data.income.isNotEmpty()) IncomeSources(data)
        }
    }
}

/**
 * Each day of the month (or of the days picked) as a column, the daily average dashed across them. Above the chart it reads
 * the average until a day is touched, then that day (touching it again goes back). Days still to come are dots on the
 * baseline.
 */
@Composable
private fun DailySpending(data: InsightsData) {
    val money = rememberFinanceState().money
    val start = data.start
    val days = data.period.days
    val values = MutableList(days) { 0L }
    for (d in data.daily) {
        val i = dayNumber(start, d.day) - 1
        if (i in 0 until days) values[i] = d.amount
    }
    val elapsed = elapsedDays(start, days)
    // The average and the count of days are taken over the same days the total is: those up to today (an entry dated later
    // is upcoming and in no total yet), all of them once the period is over. The later of the two is kept should a day ever
    // be in the totals past today, so the average is never spread over fewer days than it was spent on ("6 of 4 days").
    val drawn = maxOf(elapsed, data.daily.maxOf { dayNumber(start, it.day) })
    val average = average(data.summary.expense, drawn)
    val peak = data.daily.maxBy { it.amount }
    val spendDays = data.daily.size
    var selected by remember(data.period) { mutableStateOf<Int?>(null) }
    val month = data.month
    // Today, while the period is still going: the column the chart marks until another is picked.
    val today = (dayNumber(start, LocalDate.now()) - 1).takeIf { data.inProgress && it in 0 until days }
    val focus = selected ?: today
    // Weekly marks (1, 8, 15, 22 and the last day for a month), and the day in focus; a mark too close to it gives way.
    val marks = listOf(0, 7, 14, 21, days - 1).filter { it in 0 until days }.distinct()
        .filter { focus == null || it == focus || kotlin.math.abs(it - focus) >= 3 }
    val labelled = (marks + listOfNotNull(focus)).distinct()

    Panel(
        title = "Day by day",
        footer = "Spent on $spendDays of $drawn days. Tap a day to see what went out on it.",
    ) {
        val day = focus
        ChartReadout(
            label = when {
                selected != null -> shortDate(start.plusDays(selected!!.toLong()))
                day != null -> "Today"
                month != null -> "Spent in ${monthLabel(month)}"
                else -> "Spent ${data.within}"
            },
            value = if (day != null) money.format(values[day]) else money.format(data.summary.expense),
            modifier = Modifier.clearAndSetSemantics {},
        )
        Spacer(Modifier.height(AppSpacing.lg))
        BarChart(
            values = values,
            money = money,
            semanticsLabel = "Spending per day ${if (month != null) "in ${monthLabelFull(month)}" else data.within}. " +
                "Daily average ${money.format(average)}. Biggest day ${shortDate(peak.day.atStartOfDay())}, ${money.format(peak.amount)}.",
            labels = labelled.associateWith { "${start.plusDays(it.toLong()).dayOfMonth}" },
            selected = selected,
            onSelect = { selected = it },
            clearable = true,
            elapsed = drawn,
            maxBarWidth = 14.dp,
            height = 168.dp,
            highlight = today,
        )
        Spacer(Modifier.height(AppSpacing.lg))
        ChartStats(
            first = { m ->
                ChartStatTile(Icons.AutoMirrored.Rounded.TrendingFlat, "Average", money.format(average, trimZeroFraction = true), m, detail = "a day")
            },
            second = { m ->
                ChartStatTile(
                    Icons.Rounded.Bolt,
                    "Peak",
                    money.format(peak.amount, trimZeroFraction = true),
                    m,
                    detail = "on ${shortDate(peak.day.atStartOfDay())}",
                )
            },
        )
    }
}

@Composable
private fun IncomeSources(data: InsightsData) {
    val finance = rememberFinanceState()
    val navigator = LocalNavigator.current
    val total = data.summary.income
    ListSection(title = "Income sources") {
        for (t in data.income) {
            item {
                ListRow(
                    headline = finance.category(t.categoryId)?.name ?: "Deleted category",
                    supporting = "${percentLabel(shareOf(t.amount, total))} of income",
                    leading = { CategoryAvatar(finance.category(t.categoryId)) },
                    trailing = {
                        Text(
                            finance.money.format(t.amount),
                            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
                        )
                    },
                    onClick = { data.openCategory(navigator, t.categoryId) },
                )
            }
        }
    }
}
