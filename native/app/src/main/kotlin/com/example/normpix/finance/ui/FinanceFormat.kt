package com.example.normpix.finance.ui

import android.text.format.DateFormat
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import com.example.normpix.finance.domain.AmountSign
import com.example.normpix.finance.domain.FinanceTransaction
import com.example.normpix.finance.domain.MoneyFormatter
import com.example.normpix.finance.domain.MonthKey
import com.example.normpix.finance.domain.RecurrenceFrequency
import com.example.normpix.finance.domain.TransactionType
import com.example.normpix.finance.domain.label as domainLabel
import com.example.normpix.finance.domain.unit as domainUnit
import com.example.normpix.ui.theme.StatusTone
import com.example.normpix.ui.theme.resolve
import java.time.LocalDateTime

/*
 * Shared finance text formatting, so every screen phrases amounts, dates and
 * transaction types the same way. Pure formatters live in `finance/domain/DateLabels.kt`
 * and are forwarded here so existing UI callers remain source-compatible.
 */

val TransactionType.label: String
    get() = domainLabel

val TransactionType.icon: ImageVector
    get() = when (this) {
        TransactionType.Expense -> Icons.Rounded.ArrowUpward
        TransactionType.Income -> Icons.Rounded.ArrowDownward
        TransactionType.Transfer -> Icons.Rounded.SwapHoriz
    }

/**
 * Signed display amount: "-Rs 500.00" (expense), "+Rs 500.00" (income),
 * "Rs 500.00" (transfer - money moved, not gained or spent).
 */
fun signedAmount(
    money: MoneyFormatter,
    type: TransactionType,
    amount: Long,
    direction: TransferDirection? = null,
): String = when (type) {
    TransactionType.Expense -> money.format(-amount)
    TransactionType.Income -> money.format(amount, AmountSign.Explicit)
    TransactionType.Transfer -> when (direction) {
        TransferDirection.In -> money.format(amount, AmountSign.Explicit)
        TransferDirection.Out -> money.format(-amount)
        null -> money.format(amount)
    }
}

/** Which way a transfer runs, seen from one of its two accounts (so that account's list adds up to its balance). */
enum class TransferDirection(val label: String) {
    In("Transfer in"),
    Out("Transfer out"),
}

/** [transaction]'s direction for [accountId]; null when it is not a transfer, or not one of that account's. */
fun transferDirection(transaction: FinanceTransaction, accountId: Long?): TransferDirection? = when {
    accountId == null || transaction.type != TransactionType.Transfer -> null
    transaction.toAccountId == accountId -> TransferDirection.In
    transaction.accountId == accountId -> TransferDirection.Out
    else -> null
}

/** Spoken form of [signedAmount]: "expense of ..." so the direction never depends on a symbol. */
fun spokenAmount(money: MoneyFormatter, type: TransactionType, amount: Long): String =
    "${type.label.lowercase()} of ${money.format(amount)}"

/** Tabular figures keep columns of amounts aligned. */
const val TABULAR_FIGURES = com.example.normpix.ui.theme.TABULAR_FIGURES

/**
 * The amount of a transaction, styled by type. Color is only a secondary cue
 * - the sign and the row's icon/label always carry the meaning too.
 */
@Composable
fun TransactionAmount(
    type: TransactionType,
    amount: Long,
    money: MoneyFormatter,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.titleMedium,
    /** For a transfer listed under one of its accounts: whether the money came in or went out there. */
    direction: TransferDirection? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val color = when (type) {
        TransactionType.Income -> StatusTone.Success.resolve().color
        TransactionType.Expense -> scheme.onSurface
        TransactionType.Transfer -> scheme.onSurfaceVariant
    }
    Text(
        signedAmount(money, type, amount, direction),
        modifier = modifier,
        style = style.copy(fontFeatureSettings = TABULAR_FIGURES),
        color = color,
    )
}

/** Group header for a day in the transaction timeline. */
fun dayHeading(day: LocalDateTime, now: LocalDateTime = LocalDateTime.now()): String =
    com.example.normpix.finance.domain.dayHeading(day, now)

/** "12 Sep" (or "12 Sep 2025" outside the current year). */
fun shortDate(day: LocalDateTime, now: LocalDateTime = LocalDateTime.now()): String =
    com.example.normpix.finance.domain.shortDate(day, now)

/** "12 Sep, 6:30 PM" using the device's 12/24-hour preference. */
@Composable
fun dateTimeLabel(moment: LocalDateTime): String {
    val context = LocalContext.current
    return dateTimeLabel(moment, DateFormat.is24HourFormat(context))
}

fun dateTimeLabel(moment: LocalDateTime, is24Hour: Boolean): String =
    com.example.normpix.finance.domain.dateTimeLabel(moment, is24Hour)

fun timeLabel(moment: LocalDateTime, is24Hour: Boolean): String =
    com.example.normpix.finance.domain.timeLabel(moment, is24Hour)

/** "September" for the current year, "September 2025" otherwise. */
fun monthLabel(month: MonthKey, now: LocalDateTime = LocalDateTime.now()): String =
    com.example.normpix.finance.domain.monthLabel(month, now)

fun monthLabelFull(month: MonthKey): String = com.example.normpix.finance.domain.monthLabelFull(month)

fun monthShort(month: MonthKey): String = com.example.normpix.finance.domain.monthShort(month)

val RecurrenceFrequency.label: String
    get() = domainLabel

/** "day" / "days", etc. */
fun RecurrenceFrequency.unit(count: Int): String = domainUnit(count)

/** "Monthly", or "Every 2 weeks". */
fun scheduleLabel(frequency: RecurrenceFrequency, interval: Int): String =
    com.example.normpix.finance.domain.scheduleLabel(frequency, interval)
