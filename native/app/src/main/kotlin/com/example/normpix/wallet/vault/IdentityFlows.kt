package com.example.normpix.wallet.vault

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.outlined.Person
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.example.normpix.AppContainer
import com.example.normpix.navigation.LocalAppContainer
import com.example.normpix.ui.components.AppHaptics
import com.example.normpix.ui.components.AppOverlays
import com.example.normpix.ui.components.AppSnackbars
import com.example.normpix.ui.components.LocalAppScope
import com.example.normpix.ui.components.LocalOverlays
import com.example.normpix.ui.components.LocalSnackbars
import com.example.normpix.ui.components.SnackbarKind
import com.example.normpix.ui.components.rememberAppHaptics
import com.example.normpix.wallet.clipboard.CopyFieldItem
import com.example.normpix.wallet.clipboard.CopyFieldsSheet
import com.example.normpix.wallet.expiryReminderFor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private const val DEFAULT_EXPIRY_REMINDER_DAYS = 30L

/**
 * Orchestrates encrypted identity card and scanned document flows (add, open, copy details,
 * schedule expiry reminder, edit, delete with Undo) on the app coroutine scope so operations
 * complete cleanly even if the originating screen leaves composition.
 */
class IdentityFlows(
    private val container: AppContainer,
    private val overlays: AppOverlays,
    private val snackbars: AppSnackbars,
    private val haptics: AppHaptics,
    private val scope: CoroutineScope,
) {
    private val identities get() = container.identities

    /** Opens the add form for a new identity card or scanned document. */
    fun add(initialKind: IdentityKind = IdentityKind.Pan) {
        scope.launch {
            val made = overlays.sheet<StoredIdentity>(expandable = true) { dismiss ->
                IdentityForm(existing = null, initialKind = initialKind, dismiss = dismiss)
            } ?: return@launch
            if (identities.add(made)) {
                snackbars.show("${made.title} saved")
            } else {
                snackbars.show("Couldn't save to the vault. Try again.", SnackbarKind.Error)
            }
        }
    }

    /** Opens [identity] in [IdentitySheet]; handles Copy, Remind before expiry, Edit, and Delete. */
    fun open(identity: StoredIdentity) {
        scope.launch {
            when (
                overlays.sheet<IdentityAction>(expandable = true) { dismiss ->
                    IdentitySheet(identity = identity, media = identities.media, onAction = dismiss)
                }
            ) {
                IdentityAction.Edit -> edit(identity)
                IdentityAction.Delete -> delete(identity)
                IdentityAction.Copy -> copy(identity)
                IdentityAction.RemindExpiry -> remindExpiry(identity)
                null -> Unit
            }
        }
    }

    private suspend fun copy(identity: StoredIdentity) {
        val timeout = container.preferences.state.value.clipboardTimeout
        val fields = copyFieldsOf(identity)
        if (fields.isEmpty()) {
            snackbars.show("Nothing to copy for ${identity.title}.")
            return
        }
        overlays.sheet<Unit> { dismiss ->
            CopyFieldsSheet(
                title = "Copy details",
                subtitle = identity.title,
                fields = fields,
                timeout = timeout,
                onCopy = { item ->
                    val ok = container.clipboard.copy(item.label, item.value, timeout)
                    if (ok) haptics.success()
                    ok
                },
                onDone = { dismiss(null) },
            )
        }
    }

    private suspend fun remindExpiry(identity: StoredIdentity) {
        val expiry = identity.expiry ?: return
        val leadDays = identity.kind.expiryReminderDays ?: DEFAULT_EXPIRY_REMINDER_DAYS
        val reminder = expiryReminderFor(
            title = identity.title,
            kindLabel = identity.kind.label,
            expiry = expiry,
            leadDays = leadDays,
        )
        container.reminders.addReminder(reminder)
        haptics.success()
        snackbars.show("Reminder set for ${identity.title}")
    }

    private suspend fun edit(identity: StoredIdentity) {
        val edited = overlays.sheet<StoredIdentity>(expandable = true) { dismiss ->
            IdentityForm(existing = identity, initialKind = identity.kind, dismiss = dismiss)
        } ?: return
        if (identities.update(edited)) {
            snackbars.show("${edited.title} updated")
        } else {
            snackbars.show("Couldn't save the changes. Try again.", SnackbarKind.Error)
        }
    }

    private suspend fun delete(identity: StoredIdentity) {
        val confirmed = overlays.confirm(
            title = "Delete ${identity.title}?",
            message = "Its details and attached scans go from this phone's encrypted vault. You can undo it for a few seconds.",
            confirmLabel = "Delete",
            destructive = true,
            icon = Icons.Outlined.DeleteOutline,
        )
        if (!confirmed) return
        val at = identities.identities.indexOfFirst { it.id == identity.id }
        if (identities.delete(identity.id)) {
            haptics.success()
            snackbars.showUndoable(
                "${identity.title} deleted",
                undo = {
                    scope.launch {
                        if (identities.restore(identity, at)) {
                            snackbars.show("${identity.title} restored")
                        } else {
                            snackbars.show("Couldn't restore the item.", SnackbarKind.Error)
                        }
                    }
                },
                settle = {
                    scope.launch { identities.sweepUnusedMedia() }
                },
            )
        } else {
            snackbars.show("Couldn't delete the item. Try again.", SnackbarKind.Error)
        }
    }

    @Composable
    private fun IdentityForm(
        existing: StoredIdentity?,
        initialKind: IdentityKind,
        dismiss: (StoredIdentity?) -> Unit,
    ) {
        val scanner = container.scanner
        IdentityFormSheet(
            existing = existing,
            initialKind = initialKind,
            media = identities.media,
            photoTarget = scanner?.let { s -> { s.newPhotoTarget() } },
            onDone = dismiss,
        )
    }
}

/** Builds the masked-preview copyable fields for [identity], preserving user-entered order. */
internal fun copyFieldsOf(identity: StoredIdentity): List<CopyFieldItem> = buildList {
    if (identity.number.isNotBlank()) {
        add(
            CopyFieldItem(
                id = "number",
                label = "ID number",
                preview = identity.maskedNumber.ifEmpty { "Hidden" },
                value = identity.number,
                icon = identity.kind.icon,
                sensitive = true,
            ),
        )
    }
    if (identity.holderName.isNotBlank()) {
        add(
            CopyFieldItem(
                id = "holder",
                label = "Holder name",
                preview = identity.holderName,
                value = identity.holderName,
                icon = Icons.Outlined.Person,
                sensitive = false,
            ),
        )
    }
    if (identity.issuer.isNotBlank()) {
        add(
            CopyFieldItem(
                id = "issuer",
                label = "Issuer",
                preview = identity.issuer,
                value = identity.issuer,
                icon = Icons.Outlined.AccountBalance,
                sensitive = false,
            ),
        )
    }
    identity.expiry?.let { exp ->
        val formatted = formatIdentityDate(exp)
        add(
            CopyFieldItem(
                id = "expiry",
                label = "Expiry date",
                preview = formatted,
                value = formatted,
                icon = Icons.Outlined.CalendarMonth,
                sensitive = false,
            ),
        )
    }
    for ((key, value) in identity.extraFields) {
        if (key.isBlank() || value.isBlank()) continue
        add(
            CopyFieldItem(
                id = "extra_$key",
                label = key,
                preview = "••••",
                value = value,
                icon = Icons.AutoMirrored.Outlined.Label,
                sensitive = true,
            ),
        )
    }
}

@Composable
fun rememberIdentityFlows(): IdentityFlows {
    val container = LocalAppContainer.current
    val overlays = LocalOverlays.current
    val snackbars = LocalSnackbars.current
    val haptics = rememberAppHaptics()
    val scope = LocalAppScope.current
    return remember(container, overlays, snackbars, haptics, scope) {
        IdentityFlows(container, overlays, snackbars, haptics, scope)
    }
}
