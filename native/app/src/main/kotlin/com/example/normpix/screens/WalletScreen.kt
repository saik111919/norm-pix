package com.example.normpix.screens

import com.example.normpix.finance.ui.FinanceState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import com.example.normpix.wallet.SectionAddButton
import com.example.normpix.wallet.rememberNfcExchangeOffered
import com.example.normpix.wallet.WalletSectionHeader
import com.example.normpix.wallet.WalletOverview
import com.example.normpix.wallet.AccountCarousel
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AddCard
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Nfc
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material.icons.outlined.ViewCarousel
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Nfc
import androidx.compose.material3.FilterChip
import com.example.normpix.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.example.normpix.finance.domain.Account
import com.example.normpix.finance.domain.AccountKind
import com.example.normpix.finance.domain.BillDue
import com.example.normpix.finance.domain.creditRoom
import com.example.normpix.finance.domain.nextBillDue
import com.example.normpix.finance.domain.percentLabel
import com.example.normpix.finance.domain.shareOf
import com.example.normpix.navigation.AmountsVisibilityButton
import java.time.LocalDate
import com.example.normpix.finance.ui.ChoiceOption
import com.example.normpix.finance.ui.ConnectedChoiceRow
import com.example.normpix.finance.ui.FinanceStatus
import com.example.normpix.finance.ui.LocalFinance
import com.example.normpix.finance.ui.TABULAR_FIGURES
import com.example.normpix.finance.ui.icon
import com.example.normpix.finance.ui.label
import com.example.normpix.finance.ui.rememberFinanceActions
import com.example.normpix.finance.ui.rememberFinanceState
import com.example.normpix.navigation.LocalAppContainer
import com.example.normpix.navigation.LocalNavigator
import com.example.normpix.navigation.LocalTabVisible
import com.example.normpix.ui.components.AnimatedEntrance
import com.example.normpix.ui.components.AppEmptyState
import com.example.normpix.ui.components.AppErrorState
import com.example.normpix.ui.components.AppLoadingState
import com.example.normpix.ui.components.AppPage
import com.example.normpix.banks.Bank
import com.example.normpix.banks.ui.BankBadge
import com.example.normpix.ui.components.BankGlyph
import com.example.normpix.ui.components.DeckStackState
import com.example.normpix.ui.components.LeadingIcon
import com.example.normpix.ui.components.ListRow
import com.example.normpix.ui.components.ListSection
import com.example.normpix.ui.components.LocalSnackbars
import com.example.normpix.ui.components.LockGate
import com.example.normpix.settings.AccountsLayout
import com.example.normpix.settings.CardsLayout
import com.example.normpix.settings.BankIconStyle
import com.example.normpix.settings.CardDesign
import com.example.normpix.ui.components.RevealVisibility
import com.example.normpix.ui.components.SheetHeader
import com.example.normpix.ui.components.SnackbarKind
import com.example.normpix.ui.components.StackButton
import com.example.normpix.ui.components.StackButtonHeight
import com.example.normpix.ui.components.rememberAppHaptics
import com.example.normpix.ui.components.rememberDeckStackState
import com.example.normpix.ui.theme.AppIconSizes
import com.example.normpix.ui.theme.AppLayout
import com.example.normpix.ui.components.isTwoColumn
import com.example.normpix.ui.theme.AppSpacing
import com.example.normpix.ui.theme.rememberReducedMotion
import com.example.normpix.ui.theme.rememberTabRoom
import com.example.normpix.wallet.AccountCardData
import com.example.normpix.wallet.AccountCardView
import com.example.normpix.wallet.AccountStack
import com.example.normpix.wallet.CardKind
import com.example.normpix.wallet.CardCarousel
import com.example.normpix.wallet.CardFolderStack
import com.example.normpix.wallet.CardStack
import com.example.normpix.wallet.CardsState
import com.example.normpix.wallet.passes.PassesGrid
import com.example.normpix.wallet.passes.PassesHeader
import com.example.normpix.wallet.passes.PassesState
import com.example.normpix.wallet.passes.rememberPassFlows
import com.example.normpix.wallet.WalletCardView
import com.example.normpix.wallet.expiry.CardExpiryNotice
import com.example.normpix.wallet.motion.CardTiltState
import com.example.normpix.wallet.motion.rememberCardTilt
import com.example.normpix.wallet.nfc.ExchangeTab
import com.example.normpix.wallet.rememberCardFlows
import com.example.normpix.wallet.rememberCardReveal
import kotlinx.coroutines.launch

/**
 * The Wallet tab: money accounts (with balances computed from the ledger) and
 * saved cards.
 *
 * Cards live in an encrypted, local-only vault and nothing here touches the
 * network. When the wallet lock is on, the whole tab stays behind [LockGate]
 * until the user authenticates. With Settings > Wallet & Cards > Store cards off
 * the tab shows the accounts alone.
 *
 * @param active whether the tab is the one on screen; each new visit may
 *   prompt for unlock once.
 */
@Composable
fun WalletScreen(listState: LazyListState = rememberLazyListState(), active: Boolean = true) {
    val container = LocalAppContainer.current
    val prefs by container.preferences.state.collectAsState()
    val lockVersion by container.lock.version.collectAsState()
    val cardsState by container.cards.state.collectAsState()
    // With "Store cards" off the Wallet is accounts only: no cards, no way to add one, nothing about their expiry.
    val cardsOn = prefs.walletCardsEnabled
    val snackbars = LocalSnackbars.current
    val haptics = rememberAppHaptics()
    val scope = rememberCoroutineScope()
    val flows = rememberCardFlows()
    val catalog = rememberFinanceState().catalog

    var autoPrompted by remember { mutableStateOf(false) }
    var showArchived by remember { mutableStateOf(false) }
    var bankFilter by remember { mutableStateOf<String?>(null) }
    // What is showing its number and CVV, and the NFC-tag step in front of showing it: shared with the card sheet on Home.
    val reveal = rememberCardReveal(flows)
    val revealed = reveal.revealed

    LaunchedEffect(cardsOn) { if (cardsOn && container.cards.state.value is CardsState.Loading) container.cards.load() }
    // Loyalty, membership and gift cards (2026-11-19): read from their own vault the first time the Wallet opens.
    val passesState by container.passes.state.collectAsState()
    val passFlows = rememberPassFlows()
    LaunchedEffect(container.passes) { if (container.passes.state.value is PassesState.Loading) container.passes.load() }

    // Expiry reminders follow the card list. The app keeps them in step on its own (so they work without this tab
    // ever opening); doing it here too covers the sample-data cards, which have their own, silent tracker.
    LaunchedEffect(cardsState, container.expiry, cardsOn) {
        if (cardsOn) (cardsState as? CardsState.Ready)?.let { container.expiry.sync(it.cards) }
    }
    val expiryStates by container.expiry.states.collectAsState()
    // Read again when Allow notifications is switched (here or in Settings), as well as on coming back from Android's settings.
    var notificationsOn by remember(prefs.notificationsEnabled) { mutableStateOf(container.expiry.notificationsEnabled()) }
    LifecycleResumeEffect(container.expiry) {
        notificationsOn = container.expiry.notificationsEnabled() // may have been changed in system settings
        onPauseOrDispose {}
    }

    @Suppress("UNUSED_EXPRESSION")
    lockVersion // re-evaluate the lock whenever it may have changed
    val locked = container.lock.isWalletLocked(prefs)

    // Cards - the saved ones and the accounts drawn as cards - lean with the phone only while they can be seen: this tab in front,
    // unlocked, and the setting on. One sensor feeds them all, and the accounts lean even where the saved cards are switched off.
    val tilt = rememberCardTilt(enabled = prefs.cardTiltEnabled && LocalTabVisible.current && !locked)
    // Whether the cards are spread out of their stack; the layout selector's "Stack" segment gathers them again.
    val cardsDeck = rememberDeckStackState()

    fun attemptUnlock() {
        scope.launch {
            if (container.lock.authenticate("Unlock your wallet")) {
                autoPrompted = false
            } else {
                snackbars.show("Couldn't unlock. Try again.", SnackbarKind.Error)
            }
        }
    }

    // Each new visit to a locked wallet prompts once on its own.
    LaunchedEffect(active) { if (active) autoPrompted = false }
    LaunchedEffect(active, locked, autoPrompted) {
        if (active && locked && !autoPrompted) {
            autoPrompted = true
            if (container.lock.isDeviceSupported()) attemptUnlock()
        }
    }

    if (locked) {
        AppPage(title = "Wallet", listState = listState, insetBottom = false) {
            item {
                LockGate(
                    title = "Wallet is locked",
                    message = if (cardsOn) {
                        "Unlock with your fingerprint, face or screen lock to see your accounts and cards."
                    } else {
                        "Unlock with your fingerprint, face or screen lock to see your accounts."
                    },
                    unlockLabel = "Unlock",
                    onUnlock = ::attemptUnlock,
                    modifier = Modifier.height(480.dp),
                )
            }
        }
        return
    }

    // Two columns - the accounts, the cards - when the tab has the room for them; otherwise one list, the accounts then the cards.
    val wide = isTwoColumn(minOf(rememberTabRoom(), AppLayout.maxWideContentWidth) - AppSpacing.lg * 2)
    // The card exchange needs the phone's NFC and the app's own switch for it (Availability & Schedules, off until turned on):
    // with either off, or no NFC in the phone, nothing offers it - not the button, not the "Tap to add" row, not a card's Share.
    val nfcOn = rememberNfcExchangeOffered()

    AppPage(
        title = "Wallet",
        actions = {
            AmountsVisibilityButton()
            if (cardsOn && nfcOn) {
                IconButton(onClick = { flows.openNfcExchange(ExchangeTab.Inlet) }) {
                    Icon(Icons.Outlined.Nfc, contentDescription = "NFC Card Exchange (Inlet / Outlet)")
                }
            }
        },
        maxWidth = AppLayout.maxWideContentWidth,
        listState = listState,
        bottomPadding = AppLayout.fabClearance,
        insetBottom = false,
    ) {
        // How many cards each bank has: the other half of the account-to-bank link, seen from the account.
        val cardsPerBank = if (cardsOn) {
            (cardsState as? CardsState.Ready)?.cards.orEmpty().mapNotNull { it.bankKey }.groupingBy { it }.eachCount()
        } else {
            emptyMap()
        }
        val accountsSection: @Composable (Boolean) -> Unit = { overview ->
            AccountsSection(
                cardsPerBank = cardsPerBank,
                amountsHidden = prefs.amountsHidden,
                showArchived = showArchived,
                onToggleArchived = { showArchived = !showArchived },
                layout = prefs.accountsLayout,
                onLayout = container.preferences::setAccountsLayout,
                bankIconStyle = prefs.bankIconStyle,
                tilt = tilt,
                overview = overview,
                cardDesign = prefs.cardDesign,
            )
        }
        // Cards are shown only while NormPix stores them (Settings > Wallet & Cards > Store cards). Their blocks, in the order
        // they sit, are items of the page's list on a phone and the second column's contents on a wide window.
        val cardBlocks = if (!cardsOn) emptyList() else buildList<WalletBlock> {
            fun block(key: String, content: @Composable (Modifier) -> Unit) {
                add(WalletBlock(key, content))
            }
            block("cards-header") {
                val saved = (cardsState as? CardsState.Ready)?.cards?.size
                Box(Modifier.padding(AppSpacing.page).padding(top = AppSpacing.xxl, bottom = AppSpacing.sm)) {
                    WalletSectionHeader(
                        title = "Cards",
                        summary = when (saved) {
                            null -> null
                            0 -> "None saved yet. Encrypted, and kept on this device"
                            else -> "$saved ${if (saved == 1) "card" else "cards"}, encrypted and kept on this device"
                        },
                        action = { SectionAddButton("Add card", flows::addCard) },
                    )
                }
            }
            when (val state = cardsState) {
                is CardsState.Loading -> block("cards-loading") { AppLoadingState(label = "Loading cards") }
                is CardsState.Failed -> block("cards-failed") {
                    AppErrorState(
                        title = "Couldn't open the card vault",
                        message = "Your cards are still stored on this device. Try again, or restart the app.",
                        onRetry = { scope.launch { container.cards.load() } },
                    )
                }
                is CardsState.Ready -> {
                    val cards = state.cards
                    if (cards.isEmpty()) {
                        block("cards-empty") {
                            Box(Modifier.padding(AppSpacing.page)) {
                                ListSection {
                                    item {
                                        ListRow(
                                            headline = "Add your first card",
                                            supporting = "Card details are encrypted and stay on this device.",
                                            leading = { LeadingIcon(Icons.Outlined.AddCard) },
                                            onClick = flows::addCard,
                                        )
                                    }
                                    if (nfcOn) {
                                        item {
                                            ListRow(
                                                headline = "Tap to add (NFC)",
                                                supporting = "Tap a phone sharing a card from NormPix, or your contactless card.",
                                                leading = { LeadingIcon(Icons.Outlined.Nfc) },
                                                onClick = { flows.openNfcExchange(ExchangeTab.Inlet) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        // The banks the cards belong to - the same banks the accounts name, not names read off the cards.
                        val banks = cards.mapNotNull { catalog.byKey(it.bankKey) }.distinct()
                        // The filtered bank may have just lost its last card.
                        val activeFilter = bankFilter?.takeIf { key -> banks.any { it.key == key } }
                        val visible = if (activeFilter == null) cards else cards.filter { it.bankKey == activeFilter }
                        block("cards-layout") {
                            // The same cards four ways, as the accounts above; the choice is the Wallet's own (Settings > Appearance > Layouts has it too).
                            Box(Modifier.padding(horizontal = AppSpacing.lg).padding(bottom = AppSpacing.md)) {
                                LayoutChoice(
                                    options = cardsLayoutOptions,
                                    // Spread out, the cards are no longer the stack: none is chosen, and "Stack" puts them back.
                                    selected = if (cardsDeck.unfolded) null else prefs.cardsLayout,
                                    onSelect = {
                                        haptics.selection()
                                        // "Stack" while spread out only gathers them. Any other pick takes the cards out of the stack for
                                        // good: they aren't "spread out" any more, or no segment would show as chosen.
                                        val gatheringOnly = it == CardsLayout.Stack && cardsDeck.unfolded
                                        cardsDeck.fold()
                                        if (!gatheringOnly) container.preferences.setCardsLayout(it)
                                    },
                                    description = "How the cards are shown",
                                )
                            }
                        }
                        if (banks.size > 1) {
                            block("cards-filter") {
                                BankFilter(
                                    banks = banks,
                                    selected = activeFilter,
                                    onSelected = {
                                        haptics.selection()
                                        bankFilter = it
                                    },
                                )
                            }
                        }
                        if (prefs.cardsLayout != CardsLayout.Cards) {
                            // A card's expiry needs saying whichever way the cards are laid out.
                            if (visible.any { expiryStates[it.id]?.needsAttention == true }) {
                                block("cards-notices") {
                                    Column(Modifier.padding(horizontal = AppSpacing.lg)) {
                                        for (card in visible) {
                                            val expiry = expiryStates[card.id]?.takeIf { it.needsAttention } ?: continue
                                            CardExpiryNotice(
                                                state = expiry,
                                                card = "${card.bankName} •••• ${card.last4}",
                                                notificationsOn = notificationsOn,
                                                onMarkDone = {
                                                    haptics.success()
                                                    container.expiry.markDone(card.id)
                                                },
                                                onTurnOnNotifications = flows::turnOnExpiryNotifications,
                                                modifier = Modifier.padding(bottom = AppSpacing.md),
                                                onOpen = { flows.showCard(card) },
                                            )
                                        }
                                    }
                                }
                            }
                            if (prefs.cardsLayout == CardsLayout.Stack) {
                                block("cards-stack") {
                                    Column(Modifier.padding(horizontal = AppSpacing.lg).padding(bottom = AppSpacing.lg)) {
                                        CardStack(cards = visible, onOpen = flows::showCard, state = cardsDeck, bankIconStyle = prefs.bankIconStyle, tilt = tilt, cardDesign = prefs.cardDesign)
                                    }
                                }
                            } else if (prefs.cardsLayout == CardsLayout.Carousel) {
                                block("cards-carousel") {
                                    Column(Modifier.padding(bottom = AppSpacing.lg)) {
                                        CardCarousel(
                                            cards = visible,
                                            revealed = revealed,
                                            nfcGated = prefs.nfcTagRevealEnabled,
                                            bankIconStyle = prefs.bankIconStyle,
                                            tilt = tilt,
                                            cardDesign = prefs.cardDesign,
                                            onToggleReveal = { reveal.toggle(it.id) },
                                            onShareNfc = if (nfcOn) { { flows.openNfcExchange(ExchangeTab.Outlet, it) } } else null,
                                            onEdit = { flows.editCard(it) },
                                            onDelete = {
                                                revealed.remove(it.id)
                                                flows.deleteCard(it)
                                            },
                                            onCopy = { card, field -> reveal.copy(card, field) },
                                        )
                                    }
                                }
                            } else {
                                block("cards-rows") {
                                    Box(Modifier.padding(horizontal = AppSpacing.lg).padding(bottom = AppSpacing.lg)) {
                                        ListSection {
                                            for (card in visible) {
                                                item {
                                                    ListRow(
                                                        headline = "${card.bankName} •••• ${card.last4}",
                                                        supporting = "${if (card.kind == CardKind.Credit) "Credit card" else "Debit card"} · Expires ${card.expiryMonth}/${card.expiryYear}",
                                                        leading = { BankBadge(catalog.byKey(card.bankKey), Icons.Outlined.CreditCard) },
                                                        onClick = { flows.showCard(card) },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                          visible.forEachIndexed { index, card ->
                            block("card-${card.id}") { itemModifier ->
                                Box(itemModifier.fillMaxWidth().padding(horizontal = AppSpacing.lg).padding(bottom = AppSpacing.lg), contentAlignment = Alignment.Center) {
                                    // Card art keeps a card's proportions; cap it on wide windows.
                                    Box(Modifier.widthIn(max = 440.dp)) {
                                        AnimatedEntrance(delayMs = 40L * index) {
                                            Column {
                                                val expiry = expiryStates[card.id]?.takeIf { it.needsAttention }
                                                // Keeps showing what it showed while the notice eases out after "Mark as done".
                                                var lastShown by remember { mutableStateOf(expiry) }
                                                if (expiry != null) lastShown = expiry
                                                RevealVisibility(visible = expiry != null) {
                                                    lastShown?.let { shown ->
                                                        CardExpiryNotice(
                                                            state = shown,
                                                            card = "${card.bankName} •••• ${card.last4}",
                                                            notificationsOn = notificationsOn,
                                                            onMarkDone = {
                                                                haptics.success()
                                                                container.expiry.markDone(card.id)
                                                            },
                                                            onTurnOnNotifications = flows::turnOnExpiryNotifications,
                                                            modifier = Modifier.padding(bottom = AppSpacing.md),
                                                            onOpen = { flows.showCard(card) },
                                                        )
                                                    }
                                                }
                                                WalletCardView(
                                                    card = card,
                                                    revealed = card.id in revealed,
                                                    actionStyle = prefs.walletCardActionStyle,
                                                    nfcGated = prefs.nfcTagRevealEnabled,
                                                    bankIconStyle = prefs.bankIconStyle,
                                                    onToggleReveal = { reveal.toggle(card.id) },
                                                    onShareNfc = if (nfcOn) { { flows.openNfcExchange(ExchangeTab.Outlet, card) } } else null,
                                                    onEdit = { flows.editCard(card) },
                                                    onDelete = {
                                                        revealed.remove(card.id)
                                                        flows.deleteCard(card)
                                                    },
                                                    tilt = tilt,
                                                    onCopy = { field -> reveal.copy(card, field) },
                                                    cardDesign = prefs.cardDesign,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                          }
                        }
                    }
                }
            }
        }
        // Loyalty, membership and gift cards, after the cards: shown whatever "Store cards" says (they are not payment cards).
        val passBlocks = buildList<WalletBlock> {
            add(
                WalletBlock("passes-header") {
                    Box(Modifier.padding(AppSpacing.page).padding(top = AppSpacing.xxl, bottom = AppSpacing.sm)) {
                        PassesHeader(count = (passesState as? PassesState.Ready)?.passes?.size, onAdd = passFlows::add)
                    }
                },
            )
            when (val state = passesState) {
                is PassesState.Loading -> Unit
                is PassesState.Failed -> add(
                    WalletBlock("passes-failed") {
                        AppErrorState(
                            title = "Couldn't open your loyalty and gift cards",
                            message = "They are still stored on this device. Try again, or restart the app.",
                            onRetry = { scope.launch { container.passes.load() } },
                        )
                    },
                )
                is PassesState.Ready -> if (state.passes.isNotEmpty()) {
                    add(
                        WalletBlock("passes") { modifier ->
                            Box(modifier.padding(AppSpacing.page).padding(bottom = AppSpacing.xxl)) {
                                PassesGrid(state.passes, onOpen = passFlows::open)
                            }
                        },
                    )
                }
            }
        }
        if (wide) {
            // The total across the top, then the accounts and the cards side by side, scrolling together.
            item(key = "overview") {
                Column(Modifier.padding(AppSpacing.page)) { WalletTotals(prefs.amountsHidden) }
            }
            item(key = "columns") {
                Row(Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f).padding(start = AppSpacing.lg, end = AppSpacing.xs)) { accountsSection(false) }
                    // The cards' blocks carry the page's side padding themselves, so the two columns end up as far apart as
                    // Insights' (AdaptiveColumns).
                    Column(Modifier.weight(1f)) {
                        for (b in cardBlocks) key(b.key) { b.content(Modifier) }
                        for (b in passBlocks) key(b.key) { b.content(Modifier) }
                    }
                }
            }
        } else {
            item(key = "accounts") {
                Column(Modifier.padding(AppSpacing.page)) { accountsSection(true) }
            }
            for (b in cardBlocks) item(key = b.key) { b.content(Modifier.animateItem()) }
            for (b in passBlocks) item(key = b.key) { b.content(Modifier.animateItem()) }
        }
    }
}

/**
 * One block of the Wallet's cards section: its key in the page's list and how it is drawn, given the modifier of the place it is
 * put in (the list's, which animates it as cards come and go, or none in a column).
 */
private class WalletBlock(val key: String, val content: @Composable (Modifier) -> Unit)

/** At or above this font scale the layout choice is two rows of two segments, so no label is cut short. */
private const val WRAP_CHOICE_AT_FONT_SCALE = 1.3f

/**
 * The choice of how a section is laid out: a [ConnectedChoiceRow], named for a screen reader ([description]) - and, with large
 * text, in two rows, because four labels in one row would lose their ends. The choice is whichever segment is selected, in
 * whichever row it is.
 */
@Composable
private fun <K> LayoutChoice(options: List<ChoiceOption<K>>, selected: K?, onSelect: (K) -> Unit, description: String) {
    val wrap = LocalDensity.current.fontScale >= WRAP_CHOICE_AT_FONT_SCALE && options.size > 2
    Column(Modifier.semantics { contentDescription = description }, verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
        if (wrap) {
            val rows = options.chunked((options.size + 1) / 2)
            for (row in rows) ConnectedChoiceRow(options = row, selected = selected.takeIf { current -> row.any { it.key == current } }, onSelect = onSelect)
        } else {
            ConnectedChoiceRow(options = options, selected = selected, onSelect = onSelect)
        }
    }
}

private val cardsLayoutOptions = listOf(
    ChoiceOption(CardsLayout.Stack, "Stack", Icons.Outlined.Layers),
    ChoiceOption(CardsLayout.Cards, "Cards", Icons.Outlined.ViewAgenda),
    ChoiceOption(CardsLayout.Rows, "Rows", Icons.AutoMirrored.Outlined.ViewList),
    ChoiceOption(CardsLayout.Carousel, "Carousel", Icons.Outlined.ViewCarousel),
)

private val accountsLayoutOptions = listOf(
    ChoiceOption(AccountsLayout.Stack, "Stack", Icons.Outlined.Layers),
    ChoiceOption(AccountsLayout.Cards, "Cards", Icons.Outlined.ViewAgenda),
    ChoiceOption(AccountsLayout.Rows, "Rows", Icons.AutoMirrored.Outlined.ViewList),
    ChoiceOption(AccountsLayout.Carousel, "Carousel", Icons.Outlined.ViewCarousel),
)

/** The Wallet's overview: the total balance and the two figures it is made of. Nothing until the accounts have loaded. */
@Composable
private fun WalletTotals(amountsHidden: Boolean) {
    val finance = rememberFinanceState()
    if (finance.status != FinanceStatus.Ready) return
    // The total is what is held minus what is owed (a card's bill, a loan): the two figures are named under it, so the sum can
    // be checked; and a screen reader hears the whole as one sentence.
    val total = finance.money.format(finance.totalBalance)
    val held = finance.money.format(finance.heldBalance)
    val owed = if (finance.owedBalance > 0) finance.money.format(finance.owedBalance) else null
    WalletOverview(
        total = total,
        held = held,
        owed = owed,
        negative = finance.totalBalance < 0,
        spoken = when {
            amountsHidden -> "Total balance hidden. Amounts are hidden: show them with the eye button at the top."
            owed != null -> "Total balance $total: $held in accounts, minus $owed owed."
            else -> "Total balance $total: $held in accounts."
        },
        note = if (finance.activeAccounts.isEmpty()) null else walletNote(finance),
    )
}

/**
 * What the Wallet's totals are made of, in words: worked out from every account's starting balance and its transactions up to
 * today. It says so too when money in archived accounts is in them (those accounts are not shown), and when entries dated after
 * today are not yet - the two things that would otherwise make the total read as something other than the accounts above it.
 */
private fun walletNote(finance: FinanceState): String {
    val archivedHeld = finance.accounts.filter { it.archived }.sumOf { finance.balanceOf(it.id ?: return@sumOf 0L) }
    return buildString {
        append("Balances are worked out from the starting balance and every transaction up to today.")
        if (archivedHeld != 0L) append(" They include ${finance.money.format(archivedHeld)} in archived accounts.")
        when (val n = finance.upcomingCount) {
            0 -> Unit
            1 -> append(" 1 entry dated after today counts from its day.")
            else -> append(" $n entries dated after today count from their day.")
        }
    }
}

/**
 * The Wallet's overview ([WalletTotals], unless the page puts it elsewhere: [overview] false) and the accounts, laid out as
 * [layout] says.
 */
@Composable
private fun AccountsSection(
    cardsPerBank: Map<String, Int>,
    amountsHidden: Boolean,
    showArchived: Boolean,
    onToggleArchived: () -> Unit,
    layout: AccountsLayout,
    onLayout: (AccountsLayout) -> Unit,
    bankIconStyle: BankIconStyle,
    tilt: CardTiltState?,
    overview: Boolean = true,
    cardDesign: CardDesign = CardDesign.Classic,
) {
    val controller = LocalFinance.current
    val finance = rememberFinanceState()
    val actions = rememberFinanceActions()
    val scope = rememberCoroutineScope()
    val haptics = rememberAppHaptics()
    // Whether the accounts (and the archived ones) are spread out of their stack; the selector's "Stack" segment gathers the
    // first again, and the archived ones, which have no selector, a button beside "Hide archived accounts".
    val accountsDeck = rememberDeckStackState()
    val archivedDeck = rememberDeckStackState()
    when (finance.status) {
        FinanceStatus.Loading -> {
            AppLoadingState(label = "Loading accounts")
            return
        }
        FinanceStatus.Failed -> {
            AppErrorState(
                title = "Couldn't load your accounts",
                message = "Your data is safe on this device. Try again.",
                onRetry = { scope.launch { controller.load() } },
            )
            return
        }
        FinanceStatus.Ready -> Unit
    }
    val active = finance.activeAccounts
    val archived = finance.accounts.filter { it.archived }

    Column {
        if (overview) WalletTotals(amountsHidden)
        // The bills owed on credit cards, as banners, between the totals and the accounts they come from.
        val bills = rememberDueBills()
        val billsDeck = rememberDeckStackState()
        if (bills.isNotEmpty()) {
            Spacer(Modifier.height(AppSpacing.xxl))
            // Several bills are a stack; laid out (press and hold), the heading's button gathers them again. The heading keeps the
            // button's room whenever there is a stack, so showing it moves nothing.
            WalletSectionHeader(
                title = if (bills.size == 1) "Bill due" else "Bills due",
                summary = null,
                modifier = if (bills.size > 1) Modifier.heightIn(min = StackButtonHeight) else Modifier,
                action = { StackButton(billsDeck) },
            )
            Spacer(Modifier.height(AppSpacing.sm))
            BillBanners(bills, billsDeck)
        }
        Spacer(Modifier.height(AppSpacing.xxl))
        // The way to add one more is beside the heading, as for the cards - in every layout, and not a tile after the last.
        WalletSectionHeader(
            title = "Accounts",
            summary = buildString {
                append(active.size).append(if (active.size == 1) " account" else " accounts")
                if (archived.isNotEmpty()) append(" · ").append(archived.size).append(" archived")
            },
            action = { SectionAddButton("Add account", actions::addAccount) },
        )
        Spacer(Modifier.height(AppSpacing.sm))
        // The same accounts four ways; the choice is the Wallet's own (Settings > Appearance > Layouts has it too).
        LayoutChoice(
            options = accountsLayoutOptions,
            // Spread out, the accounts are no longer the stack: none is chosen, and "Stack" puts them back.
            selected = if (accountsDeck.unfolded) null else layout,
            onSelect = {
                haptics.selection()
                // "Stack" while spread out only gathers them. Any other pick takes the accounts out of the stack for good: they
                // aren't "spread out" any more, or no segment would show as chosen.
                val gatheringOnly = it == AccountsLayout.Stack && accountsDeck.unfolded
                accountsDeck.fold()
                if (!gatheringOnly) onLayout(it)
            },
            description = "How the accounts are shown",
        )
        Spacer(Modifier.height(AppSpacing.md))
        if (active.isEmpty()) {
            // Nothing to lay out yet: what to do first, as the cards say when there are none.
            ListSection {
                item {
                    ListRow(
                        headline = "Add your first account",
                        supporting = "Cash, a bank, a card or a wallet",
                        leading = { LeadingIcon(Icons.Outlined.AccountBalanceWallet) },
                        onClick = actions::addAccount,
                    )
                }
            }
        } else if (layout == AccountsLayout.Rows) {
            ListSection { for (a in active) item { AccountTile(a, cardsPerBank) } }
        } else {
            AccountCards(active, layout, cardsPerBank, bankIconStyle, accountsDeck, tilt, cardDesign = cardDesign)
        }
        if (archived.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onToggleArchived) {
                    Icon(if (showArchived) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null)
                    Spacer(Modifier.width(AppSpacing.sm))
                    Text(
                        if (showArchived) {
                            "Hide archived accounts"
                        } else {
                            "Show ${archived.size} archived ${if (archived.size == 1) "account" else "accounts"}"
                        },
                    )
                }
                Spacer(Modifier.weight(1f))
                StackButton(archivedDeck)
            }
            if (showArchived) {
                if (layout == AccountsLayout.Rows) {
                    ListSection { for (a in archived) item { AccountTile(a, cardsPerBank) } }
                } else {
                    AccountCards(archived, layout, cardsPerBank, bankIconStyle, archivedDeck, tilt, cardDesign = cardDesign)
                }
            }
        }
    }
}

/** When a card's bill falls due, or null: it has no due day, or nothing is owed on it (a bill that is paid is not due). */
private fun billDueOf(account: Account, balance: Long, today: LocalDate): BillDue? =
    if (account.kind == AccountKind.Card && balance < 0) nextBillDue(account.dueDay, today) else null

/** What is said under an account's amount when the amount needs saying in words, or null when it doesn't. */
private fun accountStanding(balance: Long, kind: AccountKind, loan: Boolean = false): String? = when {
    balance < 0 -> if (loan || kind == AccountKind.Card || kind == AccountKind.Other) "Owed" else "Overdrawn"
    // A card paid past its bill: the bank owes the difference back, and it counts as money held.
    balance > 0 && kind == AccountKind.Card -> "In credit"
    else -> null
}

/** The accounts as cards: a stack with the first in front, or a list of them one under another. */
@Composable
private fun AccountCards(
    accounts: List<Account>,
    layout: AccountsLayout,
    cardsPerBank: Map<String, Int>,
    bankIconStyle: BankIconStyle,
    /** Whether the stack is spread out; unused when the accounts are laid out as cards. */
    deck: DeckStackState,
    /** The phone's motion as a lean for the cards you can see whole (the carousel's front card, the list's cards). */
    tilt: CardTiltState?,
    cardDesign: CardDesign = CardDesign.Classic,
) {
    val finance = rememberFinanceState()
    val actions = rememberFinanceActions()
    val navigator = LocalNavigator.current
    val today = LocalDate.now()
    val cards = accounts.map { account ->
        val balance = finance.balanceOf(account.id!!)
        val room = creditRoom(account.creditLimit, balance)
        val due = billDueOf(account, balance, today)
        AccountCardData(
            id = account.id,
            name = account.name,
            kind = account.kind,
            bankName = finance.catalog.byKey(account.bankKey)?.name,
            balance = finance.money.format(balance),
            standing = accountStanding(balance, account.kind, account.isLoan),
            isDefault = finance.defaultAccount?.id == account.id,
            archived = account.archived,
            cards = account.bankKey?.let { cardsPerBank[it] } ?: 0,
            credit = room?.let { if (it.overLimit) "Over limit" else "${finance.money.format(it.available, trimZeroFraction = true)} left" },
            creditSpoken = room?.let {
                "credit limit ${finance.money.format(it.limit, trimZeroFraction = true)}, " +
                    if (it.overLimit) "over it by ${finance.money.format(-it.available)}" else "${finance.money.format(it.available)} available"
            },
            overLimit = room?.overLimit == true,
            creditUsed = room?.used?.toFloat(),
            due = due?.let { "Due ${it.inWords}" },
            dueSoon = due?.soon == true,
            dueSpoken = due?.let { "bill ${it.line().replaceFirstChar(Char::lowercase)}" },
            // A share of the money held is said only for money that is held, and never while amounts are hidden (it would give them away).
            share = if (balance >= 0 && finance.heldBalance > 0 && !finance.money.hidden) percentLabel(shareOf(balance, finance.heldBalance)) else null,
            hidden = finance.money.hidden,
        )
    }
    fun accountOf(card: AccountCardData) = accounts.first { it.id == card.id }
    if (layout == AccountsLayout.Stack) {
        AccountStack(
            accounts = cards,
            onOpen = { navigator.openAccountHistory(it.id) },
            onManage = { actions.manageAccount(accountOf(it)) },
            state = deck,
            bankIconStyle = bankIconStyle,
            cardDesign = cardDesign,
        )
    } else if (layout == AccountsLayout.Carousel) {
        AccountCarousel(
            accounts = cards,
            onOpen = { navigator.openAccountHistory(it.id) },
            onManage = { actions.manageAccount(accountOf(it)) },
            bankIconStyle = bankIconStyle,
            tilt = tilt,
            cardDesign = cardDesign,
        )
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.lg)) {
            cards.forEachIndexed { index, card ->
                key(card.id) {
                    // Card art keeps a card's proportions; cap it on wide windows, as the saved cards are.
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Box(Modifier.widthIn(max = 440.dp)) {
                            AnimatedEntrance(delayMs = 40L * index) {
                                AccountCardView(
                                    data = card,
                                    onOpen = { navigator.openAccountHistory(card.id) },
                                    onManage = { actions.manageAccount(accountOf(card)) },
                                    bankIconStyle = bankIconStyle,
                                    tilt = tilt,
                                    cardDesign = cardDesign,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountTile(account: Account, cardsPerBank: Map<String, Int>) {
    val finance = rememberFinanceState()
    val actions = rememberFinanceActions()
    val navigator = LocalNavigator.current
    val balance = finance.balanceOf(account.id!!)
    val isDefault = finance.defaultAccount?.id == account.id
    val bank = finance.catalog.byKey(account.bankKey)
    val cards = account.bankKey?.let { cardsPerBank[it] } ?: 0
    val standing = accountStanding(balance, account.kind, account.isLoan)
    val room = creditRoom(account.creditLimit, balance)
    val due = billDueOf(account, balance, LocalDate.now())
    val details = listOfNotNull(
        bank?.name,
        account.kind.label,
        room?.let {
            if (it.overLimit) "Over its ${finance.money.format(it.limit, trimZeroFraction = true)} limit"
            else "${finance.money.format(it.available, trimZeroFraction = true)} left of ${finance.money.format(it.limit, trimZeroFraction = true)}"
        },
        due?.line(),
        if (cards > 0) "$cards ${if (cards == 1) "card" else "cards"}" else null,
        if (isDefault) "Default" else null,
        if (account.archived) "Archived" else null,
    ).joinToString(" · ")
    ListRow(
        headline = account.name,
        supporting = details,
        leading = { BankBadge(bank, account.kind.icon) },
        trailing = {
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    finance.money.format(balance),
                    style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
                    color = if (balance < 0) MaterialTheme.colorScheme.error else androidx.compose.ui.graphics.Color.Unspecified,
                )
                if (standing != null) {
                    Text(
                        standing,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (balance < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        onClick = { navigator.openAccountHistory(account.id) },
        onLongClick = { actions.manageAccount(account) },
    )
}

/** "All" plus one chip per bank, once the wallet holds cards from more than one bank. [selected] is a bank's key. */
@Composable
private fun BankFilter(banks: List<Bank>, selected: String?, onSelected: (String?) -> Unit) {
    Row(
        Modifier
            .horizontalScroll(rememberScrollState())
            .padding(start = AppSpacing.lg, end = AppSpacing.lg, bottom = AppSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
    ) {
        FilterChip(selected = selected == null, onClick = { onSelected(null) }, label = { Text("All") })
        for (bank in banks) {
            FilterChip(
                selected = selected == bank.key,
                onClick = { onSelected(bank.key) },
                label = { Text(bank.name) },
                leadingIcon = { BankGlyph(bank, tint = MaterialTheme.colorScheme.onSurfaceVariant, size = 18.dp) },
            )
        }
    }
}
