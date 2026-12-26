package com.example.normpix.navigation

import androidx.activity.BackEventCompat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.rounded.CallReceived
import androidx.compose.material.icons.automirrored.rounded.MenuOpen
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AddAlert
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.ConfirmationNumber
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.EventRepeat
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import com.example.normpix.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailDefaults
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.normpix.AppContainer
import com.example.normpix.finance.domain.TransactionType
import com.example.normpix.finance.ui.InsightsScreen
import com.example.normpix.finance.ui.rememberFinanceActions
import com.example.normpix.reminders.LocalReminders
import com.example.normpix.reminders.rememberReminderFlows
import com.example.normpix.screens.HomeScreen
import com.example.normpix.screens.PlansAndTransactionsScreen
import com.example.normpix.settings.PageAnimationType
import com.example.normpix.screens.WalletScreen
import com.example.normpix.ui.components.LocalDockGone
import com.example.normpix.ui.components.LocalFloatingDock
import com.example.normpix.ui.components.LocalFrostedBackdrop
import com.example.normpix.ui.components.LocalSnackbars
import com.example.normpix.ui.components.FooterBlur
import com.example.normpix.ui.components.frostedSource
import com.example.normpix.ui.components.rememberFrostedBackdrop
import com.example.normpix.ui.theme.AppIcons
import com.example.normpix.ui.theme.AppLayout
import com.example.normpix.ui.theme.AppMotion
import com.example.normpix.ui.theme.AppSpacing
import com.example.normpix.ui.theme.RailStyle
import com.example.normpix.ui.theme.WindowSize
import com.example.normpix.ui.theme.isDark
import com.example.normpix.ui.theme.rememberRailFoldable
import com.example.normpix.ui.theme.rememberRailStyle
import com.example.normpix.ui.theme.rememberReducedMotion
import com.example.normpix.ui.theme.rememberWindowSize
import com.example.normpix.wallet.passes.rememberPassFlows
import com.example.normpix.wallet.rememberCardFlows
import com.example.normpix.wallet.vault.rememberIdentityFlows
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

val AppDestination.icon: ImageVector
    get() = when (this) {
        AppDestination.Home -> Icons.Outlined.Home
        AppDestination.PlansAndTransactions -> Icons.AutoMirrored.Outlined.ReceiptLong
        AppDestination.Insights -> Icons.Outlined.Insights
        AppDestination.Wallet -> AppIcons.Wallet
    }

val AppDestination.selectedIcon: ImageVector
    get() = when (this) {
        AppDestination.Home -> Icons.Rounded.Home
        AppDestination.PlansAndTransactions -> Icons.AutoMirrored.Rounded.ReceiptLong
        AppDestination.Insights -> Icons.Rounded.Insights
        AppDestination.Wallet -> AppIcons.WalletFilled
    }

/** The shadow under the tab the back gesture is moving, at the end of the gesture. */
private val BACK_LIFT = 8.dp

/**
 * The app frame: the top-level destinations with a floating navigation bar on
 * phones and a navigation rail on larger windows (a wide one, with each label beside its icon, on a Large window) - each
 * also holding the one way into Settings - and contextual actions surfaced through the bottom More control
 * (on the rail: its button for the screen's main action, and a More menu for the rest).
 *
 * Tabs are composed on first visit and then kept (invisible and
 * non-interactive), so each keeps its scroll position, month and filters
 * while you move around.
 */
@Composable
fun AppShell(
    container: AppContainer,
    shell: ShellState = rememberShellState(),
    /** Under a pushed page (see [PersistentShell]): its back handlers stand down, and its menu is closed. */
    covered: Boolean = false,
) {
    val navigator = LocalNavigator.current
    val snackbars = LocalSnackbars.current
    val current = AppDestination.entries[shell.selected.coerceIn(0, AppDestination.entries.lastIndex)]
    val size = rememberWindowSize()
    val scope = rememberCoroutineScope()

    val remindersState by LocalReminders.current.state.collectAsState()
    val overdue = remindersState.overdue().size

    val expenseFlows = rememberFinanceActions()
    val reminderFlows = rememberReminderFlows()
    val cardFlows = rememberCardFlows()
    val passFlows = rememberPassFlows()
    val identityFlows = rememberIdentityFlows()

    val prefs by container.preferences.state.collectAsStateWithLifecycle()
    val lockVersion by container.lock.version.collectAsStateWithLifecycle()
    val walletLocked = remember(prefs, lockVersion) { container.lock.isWalletLocked(prefs) }

    // Each top-level destination defines the shape and destination of back:
    //   - on Plans, back first climbs up to the Plans root;
    //   - once at the root of a tab, it returns to the previously visited tab;
    //   - back on the first visited tab leaves the app.
    // The gesture tracks the system predictive-back progress and scales the content back slightly;
    // releasing early animates back to rest without navigating.
    val tabHistory = remember { mutableStateListOf(shell.selected) }
    // The back gesture as the tabs draw it (see TabBackPreview): the tab being left moves as the user's page style closes a
    // page, scrubbed by the finger, over the tab it goes back to.
    val backPreview = remember { TabBackPreview() }
    val backSettle = tween<Float>(AppMotion.duration(AppMotion.SHORT_MS), easing = AppMotion.standard)
    // How long a back gesture's close takes from start to end (the Back gesture speed; nothing with animations off): the finger
    // plays the start of it and letting go the rest, as for a pushed page (see BackGesture).
    val backGestureMs = AppMotion.duration(LocalBackGestureMs.current)
    // The ease back to rest after a gesture is let go early, so a new gesture can stop it.
    val backSettling = remember { arrayOfNulls<Job>(1) }
    // True from a committed gesture until the tab it went back to has taken over; a gesture started then is let go by.
    var backFinishing by remember { mutableStateOf(false) }
    // True for the moment of the switch a committed gesture makes: that tab is already there, whole, so it does not arrive again.
    var tabHandoff by remember { mutableStateOf(false) }

    // Inside Plans back steps up first - section to Budgets, then to the transaction history - and only then
    // falls back to the previous tab. The steps live on ShellState so the rule has one definition, and each is a back gesture
    // like any other (owner, 2026-11-14: "Activity & Plan screen is not following the predictive back"): what is left closes under
    // the finger over what it goes back to - the Plans view over Activity, a section over Budgets ([WithinTabBack]). Until then a
    // step only changed the state when the gesture was let go, with nothing to see while it was dragged.
    val withinTab = remember { WithinTabBack() }
    val walletBack = remember { WithinTabBack() }
    // The Back gesture style: Android's own preview, or a page style's close (see BackLook).
    val backLook = rememberBackLook()

    val hasHistory = tabHistory.size > 1
    val handlesBack = shell.canStepBackInPlans || shell.canStepBackInWallet || hasHistory

    PredictiveBackHandler(enabled = handlesBack && !covered) { progress ->
        if (backFinishing) {
            progress.collect { }
            return@PredictiveBackHandler
        }
        backSettling[0]?.cancel()
        val step = shell.planStep
        val walletStep = step == null && shell.canStepBackInWallet
        val toPreviousTab = step == null && !walletStep && hasHistory
        // The one preview this gesture moves: the view or section a step inside Plans or Wallet leaves, else the tab.
        val preview = when {
            step == PlanStep.View -> withinTab.view.also { it.target = PlansAndTransactionsTab.Transactions.ordinal }
            step == PlanStep.Section -> withinTab.section.also { it.target = PlanSection.Budgets.ordinal }
            walletStep -> walletBack.view.also { it.target = WalletTab.Money.ordinal }
            else -> backPreview.also { it.target = if (toPreviousTab) tabHistory[tabHistory.lastIndex - 1] else TabBackPreview.NO_TAB }
        }
        fun easeBackToRest() {
            backSettling[0] = scope.launch {
                animate(preview.progress, 0f, animationSpec = backSettle) { value, _ -> preview.progress = value }
                preview.target = TabBackPreview.NO_TAB
            }
        }
        // How far the finger has gone (0..1). What is drawn is the look's eased of it: in a page style the start of the close, not all
        // of it; in Android's own, the finger's progress as it is.
        var raw = 0f
        try {
            progress.collect { backEvent ->
                preview.direction = BackPreview.directionOf(backEvent.swipeEdge == BackEventCompat.EDGE_RIGHT)
                raw = backEvent.progress
                preview.progress = backLook.eased(raw)
            }
            // Gesture completed.
            if (step != null || walletStep || toPreviousTab) {
                // The close is finished from where the finger let go, and the switch is made when what is left is gone: what it
                // returns to is already on screen, whole, so it is switched to without arriving - nothing flashes.
                backFinishing = true
                val from = raw
                scope.launch {
                    try {
                        // The rest of the close, in what is left of the gesture's clock and along the curve the finger was on -
                        // not a fixed 160 ms from wherever it was, which after a quick swipe was most of the close in a blink.
                        animate(from, 1f, animationSpec = tween(BackGesture.finishMs(from, backGestureMs), easing = LinearEasing)) { value, _ ->
                            preview.progress = backLook.eased(value)
                        }
                        when {
                            step != null -> withinTab.handoff = true
                            walletStep -> walletBack.handoff = true
                            else -> tabHandoff = true
                        }
                        Snapshot.withMutableSnapshot {
                            when {
                                step != null -> shell.stepBackInPlans()
                                walletStep -> shell.stepBackInWallet()
                                else -> {
                                    tabHistory.removeAt(tabHistory.lastIndex)
                                    shell.selected = tabHistory.last()
                                }
                            }
                            preview.target = TabBackPreview.NO_TAB
                            preview.progress = 0f
                        }
                        // Two frames: the one that draws the switch, and the one after it.
                        withFrameNanos { }
                        withFrameNanos { }
                    } finally {
                        tabHandoff = false
                        withinTab.handoff = false
                        walletBack.handoff = false
                        backFinishing = false
                    }
                }
            } else {
                easeBackToRest()
            }
        } catch (_: CancellationException) {
            // Finger dragged back to the edge and released: the content eases back to rest instead of jumping.
            easeBackToRest()
        }
    }

    // Record tab visits so back retraces your steps without duplicates when you stay on a tab.
    LaunchedEffect(shell.selected) {
        if (tabHistory.isEmpty() || tabHistory.last() != shell.selected) {
            tabHistory.add(shell.selected)
        }
    }

    // Expandable More / Actions control state
    var isMoreOpen by remember { mutableStateOf(false) }
    // A page opened from the menu (Settings is) leaves it open under the page otherwise, and it would still be open on coming back.
    LaunchedEffect(covered) { if (covered) isMoreOpen = false }

    // Dismiss More menu when switching tabs, plans tab, or wallet tab
    LaunchedEffect(shell.selected, shell.plansTab, shell.walletTab) { isMoreOpen = false }

    // Edit mode of the menu (see ActionMenu): it ends with the menu, and Back leaves it before it closes the menu
    var editingActions by remember { mutableStateOf(false) }
    LaunchedEffect(isMoreOpen) { if (!isMoreOpen) editingActions = false }
    val actionLayout = remember(prefs.actionMenuLayout) { ActionMenuLayout.from(prefs.actionMenuLayout) }

    // Hardware or predictive back closes the More menu first before navigating back
    BackHandler(enabled = isMoreOpen && !covered) { if (editingActions) editingActions = false else isMoreOpen = false }

    // The menu's one clock: the panel, the "+" turning into a cross, the dock stepping back and the page's dim all follow it.
    val menuProgress = rememberActionMenuProgress(isMoreOpen)
    val menuProgressNow: () -> Float = remember(menuProgress) { { menuProgress.value } }
    val menuVisible by remember(menuProgress) { derivedStateOf { isMoreOpen || menuProgress.value > 0.001f } }

    // What the screen in front can add: the first of these, the main one, is the dock's button or the rail's.
    val pageActions = remember(current, shell.tab, shell.section, shell.currentWalletTab, walletLocked, prefs.walletCardsEnabled, passFlows, identityFlows) {
        buildList {
            when (current) {
                AppDestination.Home -> {
                    add(
                        FooterAction(
                            label = "Add expense",
                            icon = Icons.Rounded.Add,
                            isPrimary = true,
                            onClick = { expenseFlows.addTransaction(TransactionType.Expense) },
                        ),
                    )
                    add(
                        FooterAction(
                            label = "Add income",
                            icon = Icons.AutoMirrored.Rounded.CallReceived,
                            isPrimary = false,
                            onClick = { expenseFlows.addTransaction(TransactionType.Income) },
                        ),
                    )
                }
                AppDestination.PlansAndTransactions -> {
                    when (shell.tab) {
                        PlansAndTransactionsTab.Transactions -> {
                            add(
                                FooterAction(
                                    label = "Add expense",
                                    icon = Icons.Rounded.Add,
                                    isPrimary = true,
                                    onClick = { expenseFlows.addTransaction(TransactionType.Expense) },
                                ),
                            )
                            add(
                                FooterAction(
                                    label = "Add income",
                                    icon = Icons.AutoMirrored.Rounded.CallReceived,
                                    isPrimary = false,
                                    onClick = { expenseFlows.addTransaction(TransactionType.Income) },
                                ),
                            )
                        }
                        PlansAndTransactionsTab.Plans -> {
                            // On Recurring the thing to add is a recurring payment, whenever the list has some: a reminder stays one tap behind it.
                            val onRecurring = shell.section == PlanSection.Recurring
                            // And on Goals, a goal.
                            val onGoals = shell.section == PlanSection.Goals
                            if (onGoals) {
                                add(
                                    FooterAction(
                                        label = "Add goal",
                                        icon = Icons.Outlined.Savings,
                                        isPrimary = true,
                                        onClick = { expenseFlows.addGoal() },
                                    ),
                                )
                            }
                            if (onRecurring) {
                                add(
                                    FooterAction(
                                        label = "Add recurring payment",
                                        icon = Icons.Outlined.EventRepeat,
                                        isPrimary = true,
                                        onClick = { expenseFlows.addRecurring() },
                                    ),
                                )
                            }
                            add(
                                FooterAction(
                                    label = "Add reminder",
                                    icon = Icons.Outlined.AddAlert,
                                    isPrimary = !onRecurring && !onGoals,
                                    onClick = { reminderFlows.add() },
                                ),
                            )
                            add(
                                FooterAction(
                                    label = "Add expense",
                                    icon = Icons.Rounded.Add,
                                    isPrimary = false,
                                    onClick = { expenseFlows.addTransaction(TransactionType.Expense) },
                                ),
                            )
                        }
                    }
                }
                AppDestination.Insights -> {
                    add(
                        FooterAction(
                            label = "Add expense",
                            icon = Icons.Rounded.Add,
                            isPrimary = true,
                            onClick = { expenseFlows.addTransaction(TransactionType.Expense) },
                        ),
                    )
                }
                AppDestination.Wallet -> {
                    if (!walletLocked) {
                        if (shell.currentWalletTab == WalletTab.PassesAndIds) {
                            add(
                                FooterAction(
                                    label = "Add pass",
                                    icon = Icons.Outlined.ConfirmationNumber,
                                    isPrimary = true,
                                    onClick = { passFlows.add() },
                                ),
                            )
                            add(
                                FooterAction(
                                    label = "Add ID",
                                    icon = Icons.Outlined.Badge,
                                    isPrimary = false,
                                    onClick = { identityFlows.add() },
                                ),
                            )
                        } else {
                            // With Store cards off there are no cards to add, and adding an account is the Wallet's main action.
                            if (prefs.walletCardsEnabled) {
                                add(
                                    FooterAction(
                                        label = "Add card",
                                        icon = Icons.Outlined.CreditCard,
                                        isPrimary = true,
                                        onClick = { cardFlows.addCard() },
                                    ),
                                )
                            }
                            add(
                                FooterAction(
                                    label = "Add account",
                                    icon = Icons.Outlined.AccountBalanceWallet,
                                    isPrimary = !prefs.walletCardsEnabled,
                                    onClick = { expenseFlows.addAccount() },
                                ),
                            )
                        }
                    }
                    add(
                        FooterAction(
                            label = "Add expense",
                            icon = Icons.Rounded.Add,
                            isPrimary = walletLocked,
                            onClick = { expenseFlows.addTransaction(TransactionType.Expense) },
                        ),
                    )
                }
            }
        }
    }
    // All 11 NormPix actions surfaced in the expandable 4-column "+" action grid menu
    val allActions = remember(navigator, expenseFlows, reminderFlows, cardFlows, walletLocked, prefs.walletCardsEnabled) {
        buildList {
            add(
                FooterAction(
                    label = "Expense",
                    id = "expense",
                    contentDescription = "Add expense",
                    icon = Icons.Rounded.Add,
                    isPrimary = true,
                    onClick = { expenseFlows.addTransaction(TransactionType.Expense) },
                ),
            )
            add(
                FooterAction(
                    label = "Income",
                    id = "income",
                    contentDescription = "Add income",
                    icon = Icons.AutoMirrored.Rounded.CallReceived,
                    isPrimary = false,
                    onClick = { expenseFlows.addTransaction(TransactionType.Income) },
                ),
            )
            add(
                FooterAction(
                    label = "Recurring",
                    id = "recurring",
                    contentDescription = "Add recurring payment",
                    icon = Icons.Outlined.EventRepeat,
                    isPrimary = false,
                    onClick = { expenseFlows.addRecurring() },
                ),
            )
            add(
                FooterAction(
                    label = "Reminder",
                    id = "reminder",
                    contentDescription = "Add reminder",
                    icon = Icons.Outlined.AddAlert,
                    isPrimary = false,
                    onClick = { reminderFlows.add() },
                ),
            )
            add(
                FooterAction(
                    label = "Card",
                    id = "card",
                    contentDescription = "Add card",
                    icon = Icons.Outlined.CreditCard,
                    isPrimary = false,
                    onClick = {
                        if (prefs.walletCardsEnabled && !walletLocked) {
                            cardFlows.addCard()
                        } else {
                            navigator.go(AppDestination.Wallet)
                        }
                    },
                ),
            )
            add(
                FooterAction(
                    label = "Account",
                    id = "account",
                    contentDescription = "Add account",
                    icon = Icons.Outlined.AccountBalanceWallet,
                    isPrimary = false,
                    onClick = { expenseFlows.addAccount() },
                ),
            )
            add(
                FooterAction(
                    label = "Categories",
                    id = "categories",
                    contentDescription = "Categories",
                    icon = Icons.Outlined.Category,
                    isPrimary = false,
                    onClick = { navigator.openCategories() },
                ),
            )
            add(
                FooterAction(
                    label = "Budgets",
                    id = "budgets",
                    contentDescription = "Budgets",
                    icon = Icons.Outlined.PieChart,
                    isPrimary = false,
                    onClick = { navigator.openPlans(PlanSection.Budgets) },
                ),
            )
            add(
                FooterAction(
                    label = "People",
                    id = "people",
                    contentDescription = "People",
                    icon = Icons.Outlined.PeopleOutline,
                    isPrimary = false,
                    onClick = { navigator.openPeople() },
                ),
            )
            add(
                FooterAction(
                    label = "Search",
                    id = "search",
                    contentDescription = "Search",
                    icon = Icons.Outlined.Search,
                    isPrimary = false,
                    onClick = { navigator.openSearch() },
                ),
            )
            add(
                FooterAction(
                    label = "Settings",
                    id = "settings",
                    contentDescription = "Settings",
                    icon = Icons.Outlined.Settings,
                    isPrimary = false,
                    onClick = { navigator.openSettings() },
                ),
            )
        }
    }

    val compact = size == WindowSize.Compact
    val rail = rememberRailStyle()
    val foldable = rememberRailFoldable()
    DisposableEffect(compact) {
        snackbars.bottomInset = if (compact) 80.dp else 0.dp
        onDispose { snackbars.bottomInset = 0.dp }
    }

    val listStates = AppDestination.entries.map { rememberLazyListState() }
    val plansListState = rememberLazyListState()
    val walletPassesListState = rememberLazyListState()

    // The navigation bar steps out of the way while you scroll down and comes
    // back as soon as you scroll up, reach either end of the list, or the list has nowhere to go.
    val barScroll = rememberScrollAwareBarState()
    val activeList = when {
        current == AppDestination.PlansAndTransactions && shell.tab == PlansAndTransactionsTab.Plans -> plansListState
        current == AppDestination.Wallet && shell.currentWalletTab == WalletTab.PassesAndIds -> walletPassesListState
        else -> listStates[current.ordinal]
    }
    val listAtEdge by remember(activeList) {
        derivedStateOf { !activeList.canScrollForward || !activeList.canScrollBackward }
    }
    LaunchedEffect(shell.selected, shell.plansTab, shell.walletTab) { barScroll.show() }
    val barGone = barScroll.hidden && !listAtEdge
    LaunchedEffect(barGone) { if (barGone) isMoreOpen = false }
    val goneState = animateFloatAsState(if (barGone) 1f else 0f, AppMotion.spatial(), label = "nav_bar_gone")
    // Read [goneState.value] only in layout/draw lambdas (never during composition), so hiding or showing the dock
    // while scrolling never recomposes the shell.
    val dockGone: () -> Float = remember(goneState) { { goneState.value } }
    // A snackbar rides above the dock and comes down with it (phone only: the other layouts have no dock under it).
    DisposableEffect(dockGone, compact) {
        if (compact) snackbars.dockGone = dockGone
        onDispose { snackbars.dockGone = { 0f } }
    }
    var barHeightPx by remember { mutableIntStateOf(0) }

    // Keep tabs composed once visited so they remember scroll and sub-navigation state.
    // The tab that is selected when the shell appears is there from its first frame (see [shellSettled]).
    val visited = remember { mutableStateListOf(0).apply { if (shell.selected != 0) add(shell.selected) } }
    // The tabs there when the shell appears - on launch, or coming back from a page that was open over it - arrive with
    // the shell, in the page transition's own motion; fading them in as well would stack a second animation on the
    // first (Home would sit invisible while the page that covered it slides away). Only a tab opened or switched to
    // afterwards animates itself in.
    var shellSettled by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shellSettled = true }
    LaunchedEffect(shell.selected) {
        if (!visited.contains(shell.selected)) visited.add(shell.selected)
    }

    // Direction tells TabHost which side to bring the new screen from.
    var previousOrdinal by remember { mutableIntStateOf(shell.selected) }
    val step = (shell.selected - previousOrdinal).coerceIn(-1, 1)
    val enterOffset = (step * 24).dp
    LaunchedEffect(shell.selected) { previousOrdinal = shell.selected }

    val tabs: @Composable (Modifier) -> Unit = { tabModifier ->
        Box(
            // The back gesture's preview is drawn by the tabs themselves (see TabHost): the tab being left over the one it returns to.
            modifier = tabModifier
                .fillMaxSize()
                .nestedScroll(barScroll.connection),
        ) {
            if (visited.contains(0)) {
                TabHost(visible = current == AppDestination.Home, enterOffset = enterOffset, animateArrival = shellSettled && !tabHandoff, back = backPreview, ordinal = 0) {
                    HomeScreen(listState = listStates[0])
                }
            }
            if (visited.contains(1)) {
                TabHost(visible = current == AppDestination.PlansAndTransactions, enterOffset = enterOffset, animateArrival = shellSettled && !tabHandoff, back = backPreview, ordinal = 1) {
                    PlansAndTransactionsScreen(
                        transactionsListState = listStates[1],
                        plansListState = plansListState,
                        back = withinTab,
                    )
                }
            }
            if (visited.contains(2)) {
                TabHost(visible = current == AppDestination.Insights, enterOffset = enterOffset, animateArrival = shellSettled && !tabHandoff, back = backPreview, ordinal = 2) {
                    InsightsScreen(listState = listStates[2])
                }
            }
            if (visited.contains(3)) {
                TabHost(visible = current == AppDestination.Wallet, enterOffset = enterOffset, animateArrival = shellSettled && !tabHandoff, back = backPreview, ordinal = 3) {
                    WalletScreen(
                        listState = listStates[3],
                        passesListState = walletPassesListState,
                        back = walletBack,
                    )
                }
            }
        }
    }

    if (!compact) {
        Row(Modifier.fillMaxSize()) {
            if (rail == RailStyle.Wide) {
                WideRail(
                    actions = pageActions,
                    current = current,
                    overdue = overdue,
                    onSelect = { shell.selected = it.ordinal },
                    onOpenSettings = { navigator.openSettings() },
                    onFold = { container.preferences.setRailCollapsed(true) },
                )
            } else {
                // The rail's label is a word or two, wrapped to its width: unbounded, "Plans & Activity" ran out past both edges.
                val railLabel = Modifier.widthIn(max = AppLayout.railWidth - AppSpacing.sm)
                NavigationRail(
                    modifier = Modifier.width(AppLayout.railWidth),
                    header = {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            // Folded down by hand from the wide rail: the button that opens it again is the first thing in it.
                            if (foldable) {
                                IconButton(onClick = { container.preferences.setRailCollapsed(false) }) {
                                    Icon(Icons.Rounded.Menu, contentDescription = "Expand navigation")
                                }
                            }
                            RailActions(pageActions)
                        }
                    },
                ) {
                    // The destinations scroll when the window is short (a phone on its side), so none is out of reach;
                    // Settings stays where it is under them.
                    Column(
                        Modifier.weight(1f).verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(AppSpacing.md),
                    ) {
                        for (d in AppDestination.entries) {
                            NavigationRailItem(
                                selected = d == current,
                                onClick = { shell.selected = d.ordinal },
                                icon = { DestinationIcon(d, selected = d == current, overdue = overdue) },
                                label = if (prefs.showFooterLabels) {
                                    { Text(d.label, textAlign = TextAlign.Center, maxLines = 2, modifier = railLabel) }
                                } else null,
                                alwaysShowLabel = prefs.showFooterLabels,
                            )
                        }
                    }
                    NavigationRailItem(
                        selected = false,
                        onClick = { navigator.openSettings() },
                        icon = { Icon(Icons.Outlined.Settings, contentDescription = null) },
                        label = if (prefs.showFooterLabels) {
                            { Text("Settings", textAlign = TextAlign.Center, maxLines = 1, modifier = railLabel) }
                        } else null,
                        alwaysShowLabel = prefs.showFooterLabels,
                        modifier = Modifier.padding(bottom = AppSpacing.lg),
                    )
                }
            }
            // Nothing floats over the tabs here: their lists end under their last row (see LocalFloatingDock).
            CompositionLocalProvider(LocalFloatingDock provides false) {
                tabs(Modifier.weight(1f))
            }
        }
    } else {
        // The dock is glass: it blurs a recording of the tabs it floats over (it must stay out of the recording itself).
        val backdrop = rememberFrostedBackdrop()
        Box(Modifier.fillMaxSize()) {
            CompositionLocalProvider(LocalDockGone provides dockGone) {
                tabs(Modifier.frostedSource(backdrop))
            }

            // What scrolls under the dock is blurred and faded into the page, more towards the edge; it goes down with the dock.
            FooterBlur(backdrop, Modifier.align(Alignment.BottomCenter), visible = { 1f - goneState.value })

            // The page steps back behind the open menu, on the menu's own clock; a tap anywhere outside the menu closes it.
            // It stays while the menu closes (not pressable then) so the dim fades out instead of cutting.
            if (menuVisible) {
                val scrimColor = if (MaterialTheme.colorScheme.isDark) Color.Black.copy(alpha = 0.5f) else Color.Black.copy(alpha = 0.32f)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .actionMenuScrim(menuProgressNow, scrimColor)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            enabled = isMoreOpen,
                            onClickLabel = "Close actions",
                        ) { isMoreOpen = false },
                )
            }

            CompositionLocalProvider(LocalFrostedBackdrop provides backdrop) {
                FloatingNavigationRow(
                    destinations = AppDestination.entries,
                    current = current,
                    overdueCount = overdue,
                    onDestinationSelected = { shell.selected = it.ordinal },
                    onOpenSettings = { navigator.openSettings() },
                    onOpenNotifications = { navigator.openNotifications() },
                    actions = allActions,
                    isMoreOpen = isMoreOpen,
                    onMoreToggle = { isMoreOpen = !isMoreOpen },
                    menuProgress = menuProgress,
                    actionLayout = actionLayout,
                    onActionLayoutChange = { container.preferences.setActionMenuLayout(ActionMenuLayout.keptAs(it)) },
                    editingActions = editingActions,
                    onEditingActionsChange = { editingActions = it },
                    currentLabel = if (current == AppDestination.PlansAndTransactions) shell.tab.label else current.label,
                    showLabels = prefs.showFooterLabels,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .onSizeChanged { barHeightPx = it.height }
                        .offset { IntOffset(0, (goneState.value * barHeightPx).roundToInt()) }
                        .graphicsLayer { alpha = 1f - goneState.value.coerceIn(0f, 1f) },
                )
            }
        }
    }
}

/**
 * The rail's way to add: a button for the main thing the screen in front adds (an expense, a card, a reminder...), and under
 * it, when there are others, a menu of them. The dock has these in its More control; the rail has no dock to carry them.
 */
@Composable
private fun RailActions(actions: List<FooterAction>) {
    val main = actions.firstOrNull { it.isPrimary } ?: actions.firstOrNull() ?: return
    val others = actions.filter { it !== main }
    var open by remember { mutableStateOf(false) }
    Column(
        Modifier.padding(top = AppSpacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(AppSpacing.xs),
    ) {
        FloatingActionButton(onClick = main.onClick) { Icon(main.icon, contentDescription = main.label) }
        if (others.isNotEmpty()) {
            Box {
                IconButton(onClick = { open = true }) { Icon(Icons.Rounded.MoreHoriz, contentDescription = "More actions") }
                RailActionMenu(others, expanded = open, onDismiss = { open = false })
            }
        }
    }
}

/** The menu of the actions a rail has no room for beside its main one. */
@Composable
private fun RailActionMenu(actions: List<FooterAction>, expanded: Boolean, onDismiss: () -> Unit) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        for (action in actions) {
            DropdownMenuItem(
                text = { Text(action.label) },
                leadingIcon = { Icon(action.icon, contentDescription = null) },
                onClick = {
                    onDismiss()
                    action.onClick()
                },
            )
        }
    }
}

/**
 * The rail of a Large window (a tablet in landscape), where the narrow one looks lost: a column with room for the words. The
 * screen's main action is an extended button at the top, naming what it adds, and the others are a row under it that opens the
 * same menu; each destination is a pill with its label beside its icon, and Settings is the last row, kept at the foot. It is
 * the same destinations, icons, colours and shapes as the narrow rail and the dock - only laid out for the room. A button above
 * it folds it down to the narrow rail by hand ([onFold]); the narrow rail of a window with room for this one has the button that
 * opens it again, and the choice is kept (`AppPrefsState.railCollapsed`).
 */
@Composable
private fun WideRail(
    actions: List<FooterAction>,
    current: AppDestination,
    overdue: Int,
    onSelect: (AppDestination) -> Unit,
    onOpenSettings: () -> Unit,
    onFold: () -> Unit,
) {
    Column(
        Modifier
            .width(AppLayout.wideRailWidth)
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surface)
            .windowInsetsPadding(NavigationRailDefaults.windowInsets)
            .padding(horizontal = AppSpacing.md),
    ) {
        // Folds the rail down to the narrow one; the button that opens it again is the first thing in that.
        IconButton(onClick = onFold, modifier = Modifier.padding(top = AppSpacing.sm)) {
            Icon(Icons.AutoMirrored.Rounded.MenuOpen, contentDescription = "Collapse navigation")
        }
        val main = actions.firstOrNull { it.isPrimary } ?: actions.firstOrNull()
        if (main != null) {
            val others = actions.filter { it !== main }
            var open by remember { mutableStateOf(false) }
            Spacer(Modifier.height(AppSpacing.sm))
            // The content form, not the icon-and-text one: that hides its text from semantics, and the button would have no name.
            ExtendedFloatingActionButton(
                onClick = main.onClick,
                // Starts where the destinations' icons do, not wider than the rail's own padding allows.
                modifier = Modifier.padding(start = AppSpacing.xs),
            ) {
                Icon(main.icon, contentDescription = null)
                Spacer(Modifier.width(AppSpacing.md))
                Text(main.label, maxLines = 1)
            }
            if (others.isNotEmpty()) {
                Spacer(Modifier.height(AppSpacing.sm))
                Box {
                    NavigationDrawerItem(
                        label = { Text("More actions", maxLines = 1) },
                        selected = false,
                        onClick = { open = true },
                        icon = { Icon(Icons.Rounded.MoreHoriz, contentDescription = null) },
                    )
                    RailActionMenu(others, expanded = open, onDismiss = { open = false })
                }
            }
            Spacer(Modifier.height(AppSpacing.lg))
        }
        // The destinations scroll when the window is short, so none is out of reach; Settings stays where it is under them.
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.xs),
        ) {
            for (d in AppDestination.entries) {
                NavigationDrawerItem(
                    label = { Text(d.label, maxLines = 1) },
                    selected = d == current,
                    onClick = { onSelect(d) },
                    icon = { DestinationIcon(d, selected = d == current, overdue = overdue) },
                )
            }
        }
        NavigationDrawerItem(
            label = { Text("Settings", maxLines = 1) },
            selected = false,
            onClick = onOpenSettings,
            icon = { Icon(Icons.Outlined.Settings, contentDescription = null) },
            modifier = Modifier.padding(bottom = AppSpacing.lg),
        )
    }
}

/** A destination's icon; Plans & Transactions carries a badge with the number of overdue reminders. */
@Composable
private fun DestinationIcon(destination: AppDestination, selected: Boolean, overdue: Int) {
    val icon = if (selected) destination.selectedIcon else destination.icon
    if (destination != AppDestination.PlansAndTransactions || overdue == 0) {
        Icon(icon, contentDescription = null)
        return
    }
    BadgedBox(
        badge = {
            Badge(Modifier.semantics { contentDescription = "$overdue overdue" }) { Text("$overdue") }
        },
    ) { Icon(icon, contentDescription = null) }
}

/** Whether the tab this content lives in is the one on screen. Tabs stay composed when hidden, so ongoing work (sensors) checks this. */
val LocalTabVisible = staticCompositionLocalOf { true }

/** Whether the shell is under a pushed page: still composed and drawn, but it takes no touch, back, reading or sensor work. */
val LocalShellCovered = staticCompositionLocalOf { false }

/**
 * How far the shell is uncovered while pages open and close over it: 1 at rest on the shell, 0 under a page. Written by the
 * shell's own entry in the navigation graph ([shellPage]) from that entry's transition - which the back gesture seeks to where
 * the finger is - and read in the draw phase, so a gesture moves a layer and recomposes nothing.
 */
@Stable
internal class ShellBeneath {
    var progress by mutableFloatStateOf(1f)

    /**
     * Whether the transition under way is the back gesture's (see `BackGestureTransitions`), and the side it came from. Set by the
     * navigation host as it asks for the transition - before [progress] moves - and read where [progress] is, so they need not be
     * states of their own: the shell is then drawn in the Back gesture style, on the gesture's clock, not the page style's.
     */
    var byGesture = false
    var direction = 1f

    fun gestureFrom(swipeEdge: Int) {
        byGesture = true
        direction = BackGesture.directionOf(swipeEdge)
    }
}

/**
 * The shell, kept composed under every page that is pushed over it. A page opened over it used to dispose it, so the back
 * gesture had nothing to show under the page - the plain background - until the gesture was let go, and then waited for the
 * whole shell to be composed again (measured: a 450-550 ms frame backing out of Settings). Tabs never had this: they stay
 * composed, so the tab being gone back to is there from the first frame. Now the shell is too.
 *
 * Under a page ([covered]) it takes no touch (a page's empty corners must not reach it), no screen reading, no back, and its
 * tabs' ongoing work stops ([LocalShellCovered]); and while pages open and close over it, it is drawn as the page beneath
 * ([BackPreview.revealed], the same motion the tabs give the tab beneath) by [beneath].
 */
@Composable
internal fun PersistentShell(
    container: AppContainer,
    shell: ShellState,
    covered: Boolean,
    beneath: ShellBeneath,
    hidden: Boolean,
) {
    val animation = LocalPageAnimation.current
    val backLook = rememberBackLook()
    val reduced = rememberReducedMotion()
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                val uncovered = beneath.progress
                if (!reduced && uncovered < 1f) {
                    // Under the back gesture: the page beneath of the Back gesture style, as far along as the gesture's curve puts it.
                    val pose = if (beneath.byGesture) {
                        backLook.revealed(backLook.eased(uncovered), beneath.direction)
                    } else {
                        BackPreview.revealed(animation, uncovered, 1f)
                    }
                    applyBackPose(pose)
                    // Drawn as a window while it recedes, as a page leaving is (see PageWindow): its corners round as it goes.
                    val round = ((1f - uncovered) / BackPreview.CORNERS_BY).coerceAtMost(1f)
                    if (round > 0f && !clip) {
                        clip = true
                        shape = RoundedCornerShape(PageCornerRadius.toPx() * round)
                    }
                }
            }
            .then(
                if (covered || hidden) {
                    // Swallows what a page lets through, as the lock screen does.
                    Modifier.clearAndSetSemantics {}.pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
                } else {
                    Modifier
                },
            ),
    ) {
        CompositionLocalProvider(LocalShellCovered provides covered) { AppShell(container, shell, covered = covered) }
    }
}

/**
 * Cross-fade wrapper for a top-level tab. Stays in the tree so scroll and nested state survive;
 * zero-sized and non-interactive when hidden so it costs nothing to lay out or draw.
 *
 * A tab fades and moves in when it is switched to. With [animateArrival] false it is simply there from its first
 * frame: that is for the tabs that arrive together with the shell, whose entrance belongs to the page transition.
 */
@Composable
internal fun TabHost(
    visible: Boolean,
    enterOffset: Dp = 0.dp,
    animateArrival: Boolean = true,
    back: TabBackPreview? = null,
    ordinal: Int = -1,
    content: @Composable () -> Unit,
) {
    val animation = LocalPageAnimation.current
    // What the back gesture plays: the page style's own close, the one the Back gesture style names, or Android's own preview.
    val backLook = rememberBackLook()
    val reduced = rememberReducedMotion()
    // While the back gesture is taking the app to the previous tab: the tab on screen is moved as that style closes a page,
    // and the tab it goes back to is laid out, whole, beneath it. Reduced motion shows neither: the gesture just goes back.
    val preview = back?.takeIf { !reduced && it.target != TabBackPreview.NO_TAB }
    // What the tab being left is drawn on, so the tab beneath does not show through it as it fades or slides away.
    val surface = MaterialTheme.colorScheme.surface
    val animate = animateArrival && !reduced
    val density = LocalDensity.current
    val travel = remember(visible) { with(density) { enterOffset.toPx() } }
    // Keyed on [visible], so the first frame a tab is switched to is already at the start of its arrival - not one frame
    // at full strength before it jumps back and fades in, which read as a flicker.
    val arrival = remember(visible) { Animatable(if (visible && animate) 0f else 1f) }
    val departure = remember(visible) { Animatable(0f) }
    // The tab that was in front stays drawn under the one arriving, going away in the chosen style, until that one is
    // there: the arriving tab never fades in over an empty background.
    var onScreen by remember { mutableStateOf(visible) }
    val departing = !visible && onScreen && animate
    LaunchedEffect(visible) {
        if (visible) {
            onScreen = true
            // Linear in time: each part of the motion applies its own easing over its own share of it (see TabMotion), as
            // a pushed page's do - the window's quick fade over the first 60%, its growth over all of it.
            if (animate) arrival.animateTo(1f, tween(TabMotion.openMs(animation), easing = LinearEasing))
        } else {
            if (animate && onScreen) departure.animateTo(1f, tween(TabMotion.openMs(animation), easing = LinearEasing))
            onScreen = false
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            // The arriving tab over the leaving one, as a page opening over the one it was opened from.
            .zIndex(if (visible) 1f else 0f)
            .then(
                when {
                    visible && preview != null -> Modifier
                        .graphicsLayer { applyBackPose(backLook.leaving(preview.progress, preview.direction)) }
                        .background(surface)
                    visible -> Modifier.graphicsLayer {
                        val t = arrival.value
                        val p = TabMotion.ease(animation, t)
                        alpha = TabMotion.arrivalAlpha(animation, t)
                        // A window is not scaled: it is uncovered from the bottom edge up (see TabMotion.reveal).
                        val scale = if (animation == PageAnimationType.LinuxWindow) 1f else TabMotion.scale(animation, p)
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TabMotion.origin(animation)
                        translationX = if (TabMotion.slides(animation)) (1f - p) * travel else 0f
                        val reveal = TabMotion.reveal(animation, p)
                        if (reveal < 1f) {
                            clip = true
                            shape = BottomRevealShape(reveal, PageCornerRadius.toPx())
                        }
                    }
                    preview != null && preview.target == ordinal -> Modifier
                        .graphicsLayer { applyBackPose(backLook.revealed(preview.progress, preview.direction)) }
                        .clearAndSetSemantics {}
                    departing -> Modifier
                        .graphicsLayer {
                            val t = departure.value
                            val q = TabMotion.ease(animation, t)
                            alpha = TabMotion.departureAlpha(animation, t)
                            val scale = TabMotion.departureScale(animation, q)
                            scaleX = scale
                            scaleY = scale
                            transformOrigin = TabMotion.origin(animation)
                            translationX = if (TabMotion.slides(animation)) -q * travel / 2 else 0f
                        }
                        .clearAndSetSemantics {}
                    else -> Modifier.layout { _, _ -> layout(0, 0) {} }.clearAndSetSemantics {}
                },
            ),
        contentAlignment = Alignment.TopStart,
    ) { CompositionLocalProvider(LocalTabVisible provides (visible && !LocalShellCovered.current)) { content() } }
}

/**
 * The back gesture as the tabs draw it: how far it has gone ([progress], 0..1 - scrubbed by the finger, then finished or
 * eased back by the shell), the side it came from ([direction], see [BackPreview.directionOf]) and the tab it takes the
 * app back to ([target], an [AppDestination] ordinal, or [NO_TAB] when the gesture does not change tab). Read in the
 * tabs' draw phase, so a gesture moves layers, not compositions.
 */
@Stable
internal class TabBackPreview {
    var progress by mutableFloatStateOf(0f)
    var direction by mutableFloatStateOf(1f)
    var target by mutableIntStateOf(NO_TAB)

    companion object {
        const val NO_TAB = -1
    }
}

/**
 * The back gesture as it takes Plans & Activity up a step inside the tab (see [ShellState.planStep]): the Plans view going back to
 * Activity ([view], its targets are [PlansAndTransactionsTab] ordinals) and a section going back to Budgets ([section], [PlanSection]
 * ordinals). Each is a [TabBackPreview] the gesture moves as it moves the tabs; [handoff] is true for the moment of the switch a
 * finished gesture makes, so what it went back to - already on screen, whole - does not arrive again.
 */
@Stable
internal class WithinTabBack {
    val view = TabBackPreview()
    val section = TabBackPreview()
    var handoff by mutableStateOf(false)
}

/**
 * The part of a layer that is on screen, from [update] in `onPlaced`: a section of a list can be screens long, and a pose that
 * shrinks it about its middle, or sinks it from its top, moves what nobody sees. [applyBackPose] given one moves the part that shows.
 */
internal class ShownPart {
    /** The top and bottom of the part on screen, in the layer's own pixels; the whole layer until placed. */
    var top = 0f
        private set
    var bottom = Float.NaN
        private set

    fun update(coordinates: LayoutCoordinates) {
        if (!coordinates.isAttached) return
        val y = coordinates.positionInRoot().y
        val shown = coordinates.boundsInRoot()
        top = (shown.top - y).coerceAtLeast(0f)
        bottom = (shown.bottom - y).coerceAtLeast(top)
    }
}

/** Draws a tab in [pose]: the shape, shadow and motion of the user's page style part-way through going back. */
internal fun GraphicsLayerScope.applyBackPose(pose: BackPose, shown: ShownPart) {
    val bottom = if (shown.bottom.isNaN()) size.height else shown.bottom.coerceAtMost(size.height)
    val top = shown.top.coerceAtMost(bottom)
    if (top <= 0f && bottom >= size.height) {
        applyBackPose(pose)
        return
    }
    val height = (bottom - top).coerceAtLeast(1f)
    scaleX = pose.scale
    scaleY = pose.scale
    alpha = pose.alpha
    translationX = pose.shiftX * size.width
    // About the middle of what shows, not of the whole section.
    transformOrigin = TransformOrigin(pose.origin.pivotFractionX, ((top + bottom) / 2f) / size.height.coerceAtLeast(1f))
    val corner = PageCornerRadius.toPx()
    if (pose.reveal < 1f) {
        clip = true
        shape = ShownPartShape(bottom - height * pose.reveal, bottom, corner * pose.corners, roundBottom = false)
    } else if (pose.corners > 0f) {
        clip = true
        shape = ShownPartShape(top, bottom, corner * pose.corners, roundBottom = true)
    }
    shadowElevation = BACK_LIFT.toPx() * pose.lift
}

/** A rectangle from [top] to [bottom] of the layer, its top corners (and its bottom ones with [roundBottom]) rounded by [corner]. */
private class ShownPartShape(private val top: Float, private val bottom: Float, private val corner: Float, private val roundBottom: Boolean) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val rect = Rect(0f, top.coerceIn(0f, size.height), size.width, bottom.coerceIn(0f, size.height))
        val radius = CornerRadius(corner.coerceIn(0f, rect.height / 2f))
        val lower = if (roundBottom) radius else CornerRadius.Zero
        return Outline.Rounded(RoundRect(rect, topLeft = radius, topRight = radius, bottomLeft = lower, bottomRight = lower))
    }
}

/** Draws a tab in [pose]: the shape, shadow and motion of the user's page style part-way through going back. */
internal fun GraphicsLayerScope.applyBackPose(pose: BackPose) {
    scaleX = pose.scale
    scaleY = pose.scale
    alpha = pose.alpha
    translationX = pose.shiftX * size.width
    transformOrigin = pose.origin
    if (pose.reveal < 1f) {
        // A window sinking into its strip: what shows of it is the part along the bottom edge, its top corners as round as it is far gone.
        clip = true
        shape = BottomRevealShape(pose.reveal, PageCornerRadius.toPx() * pose.corners)
    } else if (pose.corners > 0f) {
        clip = true
        shape = RoundedCornerShape(PageCornerRadius.toPx() * pose.corners)
    }
    shadowElevation = BACK_LIFT.toPx() * pose.lift
}
