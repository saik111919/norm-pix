package com.example.normpix.wallet.passes

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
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
import com.example.normpix.wallet.clipboard.copiedFieldMessage
import com.example.normpix.wallet.expiryReminderFor
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val PASS_EXPIRY_REMINDER_LEAD_DAYS = 7L

/**
 * What the Wallet does with loyalty, membership and gift cards: add one (the form, typed or scanned), show one at the counter,
 * copy its number or PIN, pin it to the home screen, schedule an expiry reminder, import passes from external files, edit it,
 * and delete it (asking first, with Undo). On the app scope, so a flow finishes - and says so - when the screen that started it goes.
 */
class PassFlows(
    private val container: AppContainer,
    private val overlays: AppOverlays,
    private val snackbars: AppSnackbars,
    private val haptics: AppHaptics,
    private val scope: CoroutineScope,
    private val context: Context? = null,
) {
    private val passes get() = container.passes

    /** The form for a new pass; kept when saved. */
    fun add() {
        scope.launch {
            val made = overlays.sheet<StoredPass> { dismiss -> PassForm(null, dismiss) } ?: return@launch
            if (passes.add(made)) snackbars.show("${made.name} saved") else snackbars.show("Couldn't save the card. Try again.", SnackbarKind.Error)
        }
    }

    /** [pass] at the counter; Copy, Pin, Remind, Edit and Delete from there. */
    fun open(pass: StoredPass) {
        scope.launch {
            when (overlays.sheet<PassAction>(expandable = true) { dismiss -> PassSheet(pass, onAction = dismiss) }) {
                PassAction.Edit -> edit(pass)
                PassAction.Delete -> delete(pass)
                PassAction.Copy -> copy(pass)
                PassAction.PinShortcut -> pinShortcut(pass)
                PassAction.RemindExpiry -> remindExpiry(pass)
                null -> Unit
            }
        }
    }

    /** Parses raw pass file [bytes] named [fileName], previews them in a review sheet, and saves on confirmation. */
    fun importFromBytes(fileName: String, bytes: ByteArray) {
        scope.launch { handleImport(fileName, bytes) }
    }

    /** Reads a user-selected document [uri] safely off the main thread, previews the parsed passes, and saves on confirmation. */
    fun importFile(context: Context, uri: Uri) {
        scope.launch {
            val loaded = withContext(Dispatchers.IO) { readImportUri(context, uri) }
            if (loaded == null) {
                snackbars.show("Couldn't read that file, or it is larger than 16 MiB.", SnackbarKind.Error)
                return@launch
            }
            handleImport(loaded.first, loaded.second)
        }
    }

    private suspend fun handleImport(fileName: String, bytes: ByteArray) {
        val parsed = withContext(Dispatchers.Default) { importPassesFromBytes(fileName, bytes) }
        when (parsed) {
            is PassImportResult.Failed -> snackbars.show(parsed.reason, SnackbarKind.Error)
            is PassImportResult.Ready -> {
                val confirmed = overlays.sheet<Boolean>(expandable = true) { dismiss ->
                    PassImportReviewSheet(preview = parsed.preview, onConfirm = { dismiss(true) })
                }
                if (confirmed != true) return
                val outcome = passes.addAll(parsed.preview.passes)
                if (outcome == null) {
                    snackbars.show("Couldn't save the imported cards. Try again.", SnackbarKind.Error)
                } else {
                    val (added, already) = outcome
                    haptics.success()
                    snackbars.show(importSummaryMessage(added, already))
                }
            }
        }
    }

    private suspend fun copy(pass: StoredPass) {
        val timeout = container.preferences.state.value.clipboardTimeout
        if (!pass.hasPin) {
            if (container.clipboard.copy("Card number", pass.number, timeout)) {
                haptics.success()
                snackbars.show(copiedFieldMessage("Card number", timeout))
            } else {
                snackbars.show("Couldn't copy to the clipboard.", SnackbarKind.Error)
            }
            return
        }
        val fields = listOf(
            CopyFieldItem(
                id = "number",
                label = "Card number",
                preview = if (pass.ending.isNotEmpty()) "•••• ${pass.ending}" else "Hidden",
                value = pass.number,
                icon = pass.kind.icon,
                sensitive = true,
            ),
            CopyFieldItem(
                id = "pin",
                label = "PIN",
                preview = "•".repeat(pass.pin.length.coerceAtLeast(4).coerceAtMost(8)),
                value = pass.pin,
                icon = Icons.Outlined.Lock,
                sensitive = true,
            ),
        )
        overlays.sheet<Unit> { dismiss ->
            CopyFieldsSheet(
                title = "Copy card details",
                subtitle = pass.name,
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

    private fun pinShortcut(pass: StoredPass) {
        val appContext = context
        if (appContext != null && pinPassShortcut(appContext, pass)) {
            haptics.success()
            snackbars.show("Pinned ${pass.name} to home screen")
        } else {
            snackbars.show("Your launcher doesn't support pinned shortcuts.", SnackbarKind.Warning)
        }
    }

    private suspend fun remindExpiry(pass: StoredPass) {
        val expiry = pass.expiry ?: return
        val reminder = expiryReminderFor(
            title = pass.name,
            kindLabel = pass.kind.label,
            expiry = expiry,
            leadDays = PASS_EXPIRY_REMINDER_LEAD_DAYS,
        )
        container.reminders.addReminder(reminder)
        haptics.success()
        snackbars.show("Reminder set for ${pass.name}")
    }

    private suspend fun edit(pass: StoredPass) {
        val edited = overlays.sheet<StoredPass> { dismiss -> PassForm(pass, dismiss) } ?: return
        if (passes.update(edited)) snackbars.show("${edited.name} updated") else snackbars.show("Couldn't save the changes. Try again.", SnackbarKind.Error)
    }

    private suspend fun delete(pass: StoredPass) {
        val confirmed = overlays.confirm(
            title = "Delete ${pass.name}?",
            message = "Its number" + (if (pass.hasPin) " and PIN" else "") + " go from this phone. A cards file or backup made before keeps it.",
            confirmLabel = "Delete",
            destructive = true,
            icon = Icons.Outlined.DeleteOutline,
        )
        if (!confirmed) return
        val at = passes.passes.indexOfFirst { it.id == pass.id }
        if (passes.delete(pass.id)) {
            haptics.success()
            snackbars.showUndoable(
                "${pass.name} deleted",
                undo = {
                    scope.launch {
                        if (passes.restore(pass, at)) snackbars.show("${pass.name} restored") else snackbars.show("Couldn't restore the card.", SnackbarKind.Error)
                    }
                },
            )
        } else {
            snackbars.show("Couldn't delete the card. Try again.", SnackbarKind.Error)
        }
    }

    @Composable
    private fun PassForm(existing: StoredPass?, dismiss: (StoredPass?) -> Unit) {
        val scanner = container.scanner
        PassFormSheet(
            existing = existing,
            reader = container.passScanner,
            photoTarget = scanner?.let { s -> { s.newPhotoTarget() } },
            onDone = dismiss,
        )
    }
}

private fun importSummaryMessage(added: Int, already: Int): String = when {
    added == 0 && already > 0 -> "All $already ${if (already == 1) "card was" else "cards were"} already saved"
    added > 0 && already > 0 -> "Imported $added ${if (added == 1) "card" else "cards"} ($already already saved)"
    added > 0 -> "Imported $added ${if (added == 1) "card" else "cards"}"
    else -> "No cards were imported"
}

private fun readImportUri(context: Context, uri: Uri): Pair<String, ByteArray>? {
    val resolver = context.contentResolver
    val displayName = runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()?.takeIf { it.isNotBlank() }
        ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
        ?: "import"
    return try {
        val stream = resolver.openInputStream(uri) ?: return null
        stream.use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > MAX_ARCHIVE_BYTES) return null
                out.write(buffer, 0, read)
            }
            displayName to out.toByteArray()
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}

@Composable
fun rememberPassFlows(): PassFlows {
    val container = LocalAppContainer.current
    val overlays = LocalOverlays.current
    val snackbars = LocalSnackbars.current
    val haptics = rememberAppHaptics()
    val scope = LocalAppScope.current
    val context = LocalContext.current.applicationContext
    return remember(container, overlays, snackbars, haptics, scope, context) {
        PassFlows(container, overlays, snackbars, haptics, scope, context)
    }
}
