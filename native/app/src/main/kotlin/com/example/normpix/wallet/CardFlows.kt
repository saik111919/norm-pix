package com.example.normpix.wallet

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.example.normpix.AppContainer
import com.example.normpix.finance.ui.FinanceActions
import com.example.normpix.finance.ui.rememberFinanceActions
import com.example.normpix.navigation.AppNavigator
import com.example.normpix.navigation.LocalAppContainer
import com.example.normpix.navigation.LocalNavigator
import com.example.normpix.navigation.SettingsPage
import com.example.normpix.reminders.ReminderNotifications
import com.example.normpix.ui.components.AppHaptics
import com.example.normpix.ui.components.AppOverlays
import com.example.normpix.ui.components.AppSnackbars
import com.example.normpix.ui.components.LocalAppScope
import com.example.normpix.ui.components.LocalOverlays
import com.example.normpix.ui.components.LocalPermissions
import com.example.normpix.ui.components.LocalSnackbars
import com.example.normpix.ui.components.PermissionRequester
import com.example.normpix.ui.components.SnackbarKind
import com.example.normpix.ui.components.rememberAppHaptics
import com.example.normpix.wallet.clipboard.CardCopySheet
import com.example.normpix.wallet.clipboard.CardField
import com.example.normpix.wallet.clipboard.copiedMessage
import com.example.normpix.wallet.expiry.CardExpiryNotifications
import com.example.normpix.wallet.nfc.ExchangeTab
import com.example.normpix.wallet.nfc.NfcExchangeSheet
import com.example.normpix.wallet.nfc.PaymentCardInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Wallet flows (sheet/dialog -> shared card list -> feedback), used by the
 * Wallet tab, its floating action, and the reminder form's "Add card".
 */
class CardFlows(
    private val container: AppContainer,
    private val overlays: AppOverlays,
    private val snackbars: AppSnackbars,
    private val haptics: AppHaptics,
    private val finance: FinanceActions,
    private val navigator: AppNavigator,
    private val scope: CoroutineScope,
    private val context: Context,
    private val permissions: PermissionRequester,
    /** Outlives the screen: an Undo has to work after the user has moved on. */
    private val appScope: CoroutineScope = scope,
) {
    private val cards get() = container.cards

    /** Whether cards are being stored at all (Settings > Wallet & Cards > Store cards); no way to add one is offered otherwise. */
    private val storing get() = container.preferences.state.value.walletCardsEnabled

    private fun saySettingsKeepNoCards() {
        snackbars.show("NormPix isn't storing cards. Turn on Store cards in Settings > Wallet & Cards to add one.", SnackbarKind.Warning)
    }

    /**
     * Shows the add-card form and stores the result; null if cancelled or the vault refused.
     * [tapped]: a bank card identified by NFC, so the form starts from what the tap could tell.
     */
    suspend fun addAndSave(tapped: PaymentCardInfo? = null): StoredCard? {
        if (!storing) {
            saySettingsKeepNoCards()
            return null
        }
        val card = overlays.sheet<StoredCard> { dismiss -> AddCardSheet(initial = null, onDone = dismiss, tapped = tapped) } ?: return null
        if (!cards.add(card)) {
            snackbars.show("Couldn't save to the card vault. Try again.", SnackbarKind.Error)
            return null
        }
        haptics.success()
        return card
    }

    fun addCard(tapped: PaymentCardInfo? = null) {
        scope.launch { if (addAndSave(tapped) != null) snackbars.show("Card added") }
    }

    fun editCard(card: StoredCard) {
        scope.launch {
            val updated = overlays.sheet<StoredCard> { dismiss -> AddCardSheet(initial = card, onDone = dismiss) } ?: return@launch
            if (cards.update(updated)) {
                haptics.success()
                snackbars.show("Card updated")
            } else {
                snackbars.show("Couldn't update the card", SnackbarKind.Error)
            }
        }
    }

    /**
     * Copies one detail of [card] and says so, with how long it will stay. Returns whether it was copied. The number
     * and CVV are copied without ever being shown on screen.
     */
    fun copyField(card: StoredCard, field: CardField): Boolean {
        // A card kept without a CVV has none to copy.
        if (field == CardField.Cvv && !card.hasCvv) return false
        val timeout = container.preferences.state.value.clipboardTimeout
        if (!container.clipboard.copy(field.label, field.valueOf(card), timeout)) return false
        haptics.success()
        return true
    }

    /**
     * [copyField] with the confirmation said by [say] - a snackbar when it is null - for copies that don't happen inside
     * the copy sheet. A snackbar sits under any open sheet, so a sheet that copies says it itself.
     */
    fun copyFieldAndSay(card: StoredCard, field: CardField, say: ((String) -> Unit)? = null) {
        if (copyField(card, field)) {
            val message = copiedMessage(field, container.preferences.state.value.clipboardTimeout)
            if (say != null) say(message) else snackbars.show(message)
        } else {
            val message = "Couldn't copy to the clipboard."
            if (say != null) say(message) else snackbars.show(message, SnackbarKind.Error)
        }
    }

    /** The "Copy card details" sheet: pick what to copy, as many times as needed. */
    fun copyDetails(card: StoredCard) {
        scope.launch {
            val timeout = container.preferences.state.value.clipboardTimeout
            overlays.sheet<Unit> { dismiss ->
                CardCopySheet(card = card, timeout = timeout, onCopy = { field -> copyField(card, field) }, onDone = { dismiss(null) })
            }
        }
    }

    /** Opens [card]'s details in a sheet: the card itself, each detail one tap from the clipboard, and Wallet's controls for it. */
    fun showCard(card: StoredCard) {
        scope.launch {
            overlays.sheet<Unit>(expandable = true) { dismiss ->
                CardDetailsSheet(cardId = card.id, flows = this@CardFlows, onDismiss = { dismiss(null) })
            }
        }
    }

    /**
     * "Turn on" on a card's expiry notice: switches Allow notifications back on if it was off in Settings, then asks for the
     * notification permission (Android 13+), or sends the user to the system's notification settings for NormPix when Android is
     * still the one saying no.
     */
    fun turnOnExpiryNotifications() {
        scope.launch {
            val preferences = container.preferences
            if (!preferences.state.value.notificationsEnabled) preferences.setNotificationsEnabled(true)
            val granted = Build.VERSION.SDK_INT >= 33 && !ReminderNotifications.hasPermission(context) &&
                permissions.request(Manifest.permission.POST_NOTIFICATIONS)
            if (!granted && !CardExpiryNotifications.enabled(context)) {
                // Leaving NormPix on purpose: the lock must not close behind the person.
                container.lock.expectExternalActivity()
                val opened = runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }.isSuccess
                if (!opened) container.lock.cancelExternalActivity()
            }
        }
    }

    fun deleteCard(card: StoredCard) {
        scope.launch {
            val confirmed = overlays.confirm(
                title = "Delete ${card.bankName} card?",
                message = "The card ending in ${card.last4} will be removed from this device's encrypted vault. You can undo it for a few seconds.",
                confirmLabel = "Delete",
                destructive = true,
                icon = Icons.Outlined.DeleteOutline,
            )
            if (!confirmed) return@launch
            val at = cards.cards.indexOfFirst { it.id == card.id }
            if (cards.delete(card.id)) {
                haptics.success()
                snackbars.showUndoable(
                    "Card deleted",
                    undo = {
                        appScope.launch {
                            if (cards.restore(card, at)) snackbars.show("Card restored") else snackbars.show("Couldn't restore the card.", SnackbarKind.Error)
                        }
                    },
                )
            }
        }
    }

    /**
     * Opens the NFC Card Exchange sheet.
     * Supports both Inlet (receive card) and Outlet (broadcast card). A bank card tapped on the
     * Inlet continues in the add-card form, since its details can only be typed or scanned.
     */
    fun openNfcExchange(tab: ExchangeTab = ExchangeTab.Inlet, card: StoredCard? = null) {
        if (!storing) {
            saySettingsKeepNoCards()
            return
        }
        scope.launch {
            val next = overlays.sheet<ManualEntry> { dismiss ->
                NfcExchangeSheet(
                    initialTab = tab,
                    initialCard = card,
                    onDismiss = { dismiss(null) },
                    onAddCardDetails = { info -> dismiss(ManualEntry(info)) },
                    // Sheets sit above the navigation graph, so the sheet closes and this flow does the navigating.
                    onOpenSchedule = { dismiss(ManualEntry(tapped = null, openSchedule = true)) },
                )
            } ?: return@launch
            if (next.openSchedule) {
                navigator.openSettings(SettingsPage.Availability)
                return@launch
            }
            addCard(next.tapped)
        }
    }

    /** The exchange sheet's way of saying "continue in the add-card form". */
    private class ManualEntry(val tapped: PaymentCardInfo?, val openSchedule: Boolean = false)
}

@Composable
fun rememberCardFlows(): CardFlows {
    val container = LocalAppContainer.current
    val overlays = LocalOverlays.current
    val snackbars = LocalSnackbars.current
    val haptics = rememberAppHaptics()
    val finance = rememberFinanceActions()
    val navigator = LocalNavigator.current
    val scope = rememberCoroutineScope()
    val appScope = LocalAppScope.current
    val context = LocalContext.current
    val permissions = LocalPermissions.current
    return remember(container, overlays, snackbars, haptics, finance, navigator, scope, context, permissions, appScope) {
        CardFlows(container, overlays, snackbars, haptics, finance, navigator, scope, context, permissions, appScope)
    }
}
