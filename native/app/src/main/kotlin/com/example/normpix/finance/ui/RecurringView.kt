package com.example.normpix.finance.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.EventRepeat
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.example.normpix.finance.data.repeatSuggestions
import com.example.normpix.finance.domain.RecurringRule
import com.example.normpix.finance.domain.TransactionType
import com.example.normpix.finance.domain.loanOutlook
import com.example.normpix.finance.domain.repeatingCosts
import com.example.normpix.finance.domain.upcomingOccurrences
import com.example.normpix.navigation.LocalNavigator
import com.example.normpix.ui.components.AppEmptyState
import com.example.normpix.ui.components.AppErrorState
import com.example.normpix.ui.components.AppLoadingState
import com.example.normpix.ui.components.Icon
import com.example.normpix.ui.components.LeadingIcon
import com.example.normpix.ui.components.ListRow
import com.example.normpix.ui.components.ListSection
import com.example.normpix.ui.theme.AppSpacing
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Plan > Recurring: rent, subscriptions, salary and other regular
 * transactions, recorded automatically on this device when due.
 */
@Composable
fun RecurringView() {
    val actions = rememberFinanceActions()
    val navigator = LocalNavigator.current
    val rules by rememberFinanceQuery(Unit) { recurringRules() }
    val today = LocalDate.now()
    val suggested by rememberFinanceQuery(today) { repeatSuggestions(today) }
    Column(Modifier.padding(AppSpacing.page)) {
        when (val value = rules) {
            is AsyncValue.Loading -> AppLoadingState(label = "Loading recurring payments")
            is AsyncValue.Failure -> AppErrorState(title = "Couldn't load this", message = "Your data is safe on this device. Try again.")
            is AsyncValue.Data -> {
                val all = value.value
                // What the repeating payments cost, and the payees that look like they should be one; a suggestion that failed to load is none.
                val costs = repeatingCosts(all)
                if (costs.active.isNotEmpty()) {
                    RepeatingCostsBanner(costs, onOpen = navigator::openRepeatingCosts)
                    Spacer(Modifier.height(AppSpacing.sm))
                }
                RepeatSuggestions((suggested as? AsyncValue.Data)?.value.orEmpty())
                // The forecast is about the money to come as a whole, so it is here whether or not anything repeats.
                ListSection(modifier = Modifier.padding(vertical = AppSpacing.sm)) {
                    item {
                        ListRow(
                            headline = "Forecast",
                            supporting = "See your money day by day, to a date you pick",
                            leading = { LeadingIcon(Icons.AutoMirrored.Outlined.ShowChart) },
                            trailing = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
                            onClick = navigator::openForecast,
                        )
                    }
                    item {
                        ListRow(
                            headline = "Bills calendar",
                            supporting = "Card bills, repeating payments and reminders by day",
                            leading = { LeadingIcon(Icons.Outlined.CalendarMonth) },
                            trailing = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
                            onClick = navigator::openBillsCalendar,
                        )
                    }
                }
                if (all.isEmpty()) {
                    AppEmptyState(
                        icon = Icons.Outlined.EventRepeat,
                        title = "No recurring payments",
                        message = "Add rent, subscriptions, salary and other regular transactions. They're recorded on their date, on this device.",
                        actionLabel = "Add recurring payment",
                        actionIcon = Icons.Rounded.Add,
                        onAction = actions::addRecurring,
                    )
                } else {
                    val active = all.filter { it.active && !it.isFinished }
                    val paused = all.filter { !it.active && !it.isFinished }
                    val ended = all.filter { it.isFinished }
                    if (active.isNotEmpty()) {
                        NextThirtyDays(active)
                        ListSection(title = "Active") { for (r in active) item { RuleTile(r) } }
                    }
                    if (paused.isNotEmpty()) ListSection(title = "Paused") { for (r in paused) item { RuleTile(r) } }
                    if (ended.isNotEmpty()) ListSection(title = "Ended") { for (r in ended) item { RuleTile(r) } }
                    // Always at hand, not only while the list is empty.
                    ListSection(modifier = Modifier.padding(top = AppSpacing.lg)) {
                        item {
                            ListRow(
                                headline = "Add recurring payment",
                                leading = { LeadingIcon(Icons.Rounded.Add) },
                                onClick = actions::addRecurring,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Exact totals of the occurrences due in the next 30 days. */
@Composable
private fun NextThirtyDays(rules: List<RecurringRule>) {
    val finance = rememberFinanceState()
    val horizon = LocalDateTime.now().plusDays(30)
    var expense = 0L
    var income = 0L
    var count = 0
    var transferCount = 0
    for (rule in rules) {
        // A daily rule has at most 31 occurrences in the window.
        for (date in upcomingOccurrences(rule, 32)) {
            if (date.isAfter(horizon)) break
            count++
            when (rule.type) {
                TransactionType.Expense -> expense += rule.amount
                TransactionType.Income -> income += rule.amount
                TransactionType.Transfer -> transferCount++
            }
        }
    }
    ListSection(
        title = "Next 30 days",
        footer = when {
            count == 0 -> "Nothing is due in the next 30 days."
            transferCount == 0 -> "$count ${if (count == 1) "payment" else "payments"} due."
            transferCount == count -> "$count ${if (count == 1) "transfer or EMI" else "transfers or EMIs"} due. Transfers aren't counted as spending or income."
            else -> "$count ${if (count == 1) "payment" else "payments"} due ($transferCount ${if (transferCount == 1) "transfer or EMI" else "transfers or EMIs"}). Transfers aren't counted as spending or income."
        },
    ) {
        item {
            Row(Modifier.padding(AppSpacing.lg)) {
                SummaryStat(label = "Going out", value = finance.money.format(expense), modifier = Modifier.weight(1f))
                Spacer(Modifier.width(AppSpacing.lg))
                SummaryStat(label = "Coming in", value = finance.money.format(income), modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun RuleTile(rule: RecurringRule) {
    val finance = rememberFinanceState()
    val actions = rememberFinanceActions()
    // Whether a reminder is set for it: the payment and its reminder are one thing, so the row says so (see RecurringReminders).
    val remindedRules = LocalReminderLauncher.current?.remindedRules?.collectAsState()?.value.orEmpty()
    val reminded = rule.id != null && rule.id in remindedRules && rule.active && !rule.isFinished
    val isTransfer = rule.type == TransactionType.Transfer
    val category = finance.category(rule.categoryId)
    val account = finance.account(rule.accountId)
    val target = finance.account(rule.toAccountId)
    val subLoan = target?.takeIf { isTransfer && it.isSubLoan }
    val subLoanTerms = subLoan?.loan
    val subLoanRemaining = subLoan?.id?.let { maxOf(0L, -finance.balanceOf(it)) } ?: 0L
    val subLoanParent = subLoanTerms?.parentAccountId?.let(finance::account) ?: account
    val subLoanMonthsLeft = if (subLoanTerms != null && subLoanRemaining > 0L) {
        loanOutlook(subLoanTerms, subLoanRemaining, 0)?.monthsLeft?.takeIf { it > 0 }
    } else {
        null
    }
    val title = rule.payee ?: if (isTransfer) (subLoan?.name ?: "Transfer") else category?.name ?: "Uncategorized"
    val schedule = scheduleLabel(rule.frequency, rule.interval)
    // Where it stands, in the place a transaction row puts its day: when it is next due, or that it is not going to be.
    val status = when {
        rule.isFinished -> "Ended"
        !rule.active -> "Paused"
        else -> "Next ${shortDate(rule.nextDate)}"
    }
    // Where it stops, while it is still going: a finished one already says "Ended".
    val until = rule.endDate?.takeIf { !rule.isFinished }?.let { " until ${shortDate(it)}" }.orEmpty()
    // The details a transaction row has (where, for whom), with how often it repeats in front. Not the category's path, which a
    // transaction row adds under a payee: the avatar already shows the category, and on a phone the line is too short to hold it
    // as well as the account (the account was what got cut off).
    val details = buildList {
        add(schedule + until)
        if (subLoan != null) {
            subLoanParent?.name?.let(::add)
            add(if (subLoanMonthsLeft != null) "EMI · $subLoanMonthsLeft left" else "EMI")
        } else if (isTransfer) {
            add("${account?.name ?: "Unknown"} → ${target?.name ?: "Unknown"}")
        } else {
            add(account?.name ?: "Unknown account")
            finance.person(rule.personId)?.let { add("For ${it.name}") }
        }
    }
    val spoken = "${rule.type.label}, ${finance.money.format(rule.amount)}, $title, repeating, ${details.joinToString(", ")}, $status" +
        if (reminded) ", with a reminder" else ""

    LedgerRow(
        title = title,
        details = details,
        spoken = spoken,
        type = rule.type,
        amount = rule.amount,
        leading = { if (isTransfer) TransferAvatar() else CategoryAvatar(category, payee = rule.payee) },
        onClick = { rule.id?.let(actions::editRecurring) },
        repeating = true,
        note = status,
        muted = rule.isFinished || !rule.active,
        reminder = reminded,
    )
}
