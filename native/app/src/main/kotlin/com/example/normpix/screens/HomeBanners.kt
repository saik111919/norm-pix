package com.example.normpix.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import com.example.normpix.finance.domain.BudgetOverview
import com.example.normpix.finance.domain.CardLimitAlert
import com.example.normpix.finance.domain.MoneyFormatter
import com.example.normpix.navigation.LocalNavigator
import com.example.normpix.notifications.LocalNotifications
import com.example.normpix.notifications.NotificationKind
import com.example.normpix.notifications.Notifications
import com.example.normpix.notifications.attentionBanner
import com.example.normpix.notifications.notificationItems
import com.example.normpix.settings.AppPrefsState
import com.example.normpix.ui.components.Banner
import com.example.normpix.ui.components.BannerStack
import com.example.normpix.ui.components.SectionHeader
import com.example.normpix.ui.components.rememberDeckStackState
import com.example.normpix.ui.theme.AppSpacing

/**
 * What needs attention, right under the month: **one banner** saying how many things are waiting and in what (overdue reminders,
 * budgets over or nearly used, cards about to expire, a crash report, a backup due), which opens the Notifications page where
 * each is dealt with (owner, 2026-11-09). An update to install is the exception and stays its own banner, with its own buttons,
 * as it always was. Nothing at all when nothing needs it.
 */
@Composable
internal fun NeedsAttention(budgets: BudgetOverview) {
    val navigator = LocalNavigator.current
    // What the app has already gathered for the bell, where it has (the running app provides it above every page): until
    // 2026-11-12 Home gathered the same six sources a second time - each with its own reads of the reminders, the cards, the
    // settings and the crash log - to show one banner. On its own (a test, a preview) Home still gathers them itself.
    val gathered = LocalNotifications.current
    val items = if (gathered !== Notifications.None) gathered.items else notificationItems(budgets)
    val waiting = items.filter { it.kind != NotificationKind.Update }
    val update = items.filter { it.kind == NotificationKind.Update }.map { it.banner }
    // Each banner is a stack of its own (of one), so each has its own state.
    val waitingDeck = rememberDeckStackState()
    val updateDeck = rememberDeckStackState()
    if (items.isEmpty()) return
    SectionHeader(title = "Needs attention", padding = HomeSectionPadding)
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
        if (waiting.isNotEmpty()) BannerStack(listOf(attentionBanner(waiting, open = navigator::openNotifications)), waitingDeck)
        if (update.isNotEmpty()) BannerStack(update, updateDeck)
    }
}

@Composable
internal fun reminderBanners(): List<Banner> = com.example.normpix.notifications.reminderBanners()

internal fun cardLimitBanner(alert: CardLimitAlert, money: MoneyFormatter, open: () -> Unit): Banner =
    com.example.normpix.notifications.cardLimitBanner(alert, money, open)

internal fun autoBackupProblemBanner(prefs: AppPrefsState, now: Long, open: () -> Unit): Banner? =
    com.example.normpix.notifications.autoBackupProblemBanner(prefs, now, open)
