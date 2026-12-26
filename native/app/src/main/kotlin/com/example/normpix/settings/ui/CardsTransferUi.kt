package com.example.normpix.settings.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import com.example.normpix.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentDataType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.contentDataType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import com.example.normpix.AppContainer
import com.example.normpix.backup.LockedFile
import com.example.normpix.ui.components.AppOverlays
import com.example.normpix.ui.components.AppSnackbars
import com.example.normpix.ui.components.ConfirmSheetContent
import com.example.normpix.ui.components.EditorSheet
import com.example.normpix.ui.components.SnackbarKind
import com.example.normpix.ui.theme.AppSpacing
import com.example.normpix.wallet.CardsState
import com.example.normpix.wallet.CardsTransfer
import com.example.normpix.wallet.StoredCard
import com.example.normpix.wallet.passes.PassesState
import com.example.normpix.wallet.passes.StoredPass
import com.example.normpix.wallet.vault.IdentitiesState
import com.example.normpix.wallet.vault.StoredIdentity
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val cardsFileDate = DateTimeFormatter.ofPattern("yyyy-MM-dd")

/** What an app backup does with the saved cards (see [CardsTransferFlows.forBackup]). */
internal sealed interface CardsForBackup {
    /** They are not in the backup: there are none to keep, Wallet keeps no cards, or the user chose to leave them out. */
    data object LeftOut : CardsForBackup

    /**
     * They are in the backup, locked with the password just set: the cards file's text (see [CardsTransfer.encode]), how many cards it
     * holds, how many loyalty and gift cards ([passes], 2026-11-19), how many identity records ([identities]), and optional streaming
     * media names + [LockedFile.Locker] for `app/vault.locked`.
     */
    class Locked(
        val file: String,
        val count: Int,
        val passes: Int = 0,
        val identities: Int = 0,
        val vaultMediaNames: List<String> = emptyList(),
        val vaultLocker: LockedFile.Locker? = null,
    ) : CardsForBackup
}

/** A decoded cards file paired with the password that unlocked it, so an app restore can reuse it for `app/vault.locked`. */
internal class UnlockedCards(val result: CardsTransfer.Result.Cards, val password: CharArray) {
    fun wipe() = password.fill('\u0000')
}

/**
 * Exporting and importing saved cards on their own (Settings > Wallet & Cards). The file is always locked with a password the user
 * picks (see [CardsTransfer]); exporting asks for the biometric unlock first while Wallet lock is on, since the file holds
 * every card in full. Importing only ever adds cards: one already saved is skipped, nothing is replaced. Both follow the card
 * settings: nothing is exported or imported while Store cards is off, and an import leaves CVVs out while Save CVV is off.
 */
internal class CardsTransferFlows(
    private val container: AppContainer,
    private val overlays: AppOverlays,
    private val snackbars: AppSnackbars,
    private val files: BackupFiles,
) {
    suspend fun export() {
        // Loyalty/gift cards and identity records go with the cards; with none of them, everything below is as it always was.
        val passes = readPasses()
        val identities = readIdentities()
        val cardsOn = container.preferences.state.value.walletCardsEnabled
        if (!cardsOn && passes.isEmpty() && identities.isEmpty()) {
            snackbars.show("NormPix isn't storing cards, so there are none to export.", SnackbarKind.Warning)
            return
        }
        val cards = if (!cardsOn) {
            emptyList()
        } else {
            val cardsController = container.cards
            if (cardsController.state.value !is CardsState.Ready) cardsController.load()
            val state = cardsController.state.value
            if (state !is CardsState.Ready) {
                snackbars.show("Your cards can't be read right now, so nothing was exported.", SnackbarKind.Error)
                return
            }
            state.cards
        }
        if (cards.isEmpty() && passes.isEmpty() && identities.isEmpty()) {
            snackbars.show("There are no saved cards to export.")
            return
        }
        if (container.preferences.state.value.walletLockEnabled && !container.lock.authenticate("Unlock to export your cards")) {
            snackbars.show("Couldn't unlock, so nothing was exported.", SnackbarKind.Error)
            return
        }
        val now = LocalDateTime.now()
        val text = lock(cards, now, passes, identities) ?: return
        val saved = try {
            files.save("normpix-cards-${cardsFileDate.format(now)}.json", "application/json", text.toByteArray(Charsets.UTF_8))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            snackbars.show("Couldn't save the file there. Try another location.", SnackbarKind.Error)
            return
        }
        if (saved) snackbars.show("${countSummary(cards.size, passes.size, identities.size)} exported, locked with your password")
    }

    /** The loyalty and gift cards, to go with the cards; none when there are none or their vault can't be read. */
    private suspend fun readPasses(): List<StoredPass> {
        val passes = container.passes
        if (passes.state.value !is PassesState.Ready) passes.load()
        return (passes.state.value as? PassesState.Ready)?.passes.orEmpty()
    }

    /** The identity cards and scanned documents, to go with the cards; none when there are none or their vault can't be read. */
    private suspend fun readIdentities(): List<StoredIdentity> {
        val identities = container.identities
        if (identities.state.value !is IdentitiesState.Ready) identities.load()
        return (identities.state.value as? IdentitiesState.Ready)?.identities.orEmpty()
    }

    /** "3 cards", or "3 cards and 2 loyalty cards", or including IDs when present (identical to before when [identities] == 0). */
    private fun countSummary(cards: Int, passes: Int, identities: Int): String {
        if (identities == 0) {
            return when {
                passes == 0 -> count(cards)
                cards == 0 -> passCount(passes)
                else -> "${count(cards)} and ${passCount(passes)}"
            }
        }
        val items = listOfNotNull(
            cards.takeIf { it > 0 }?.let { count(it) },
            passes.takeIf { it > 0 }?.let { passCount(it) },
            identityCount(identities),
        )
        return when (items.size) {
            1 -> items.first()
            else -> items.dropLast(1).joinToString(", ") + " and " + items.last()
        }
    }

    private fun passCount(n: Int) = "$n ${if (n == 1) "loyalty or gift card" else "loyalty and gift cards"}"

    private fun identityCount(n: Int) = "$n ${if (n == 1) "ID or document" else "IDs and documents"}"

    suspend fun import() {
        if (container.preferences.state.value.dummyDataEnabled) {
            overlays.alert(
                "Sample data is on",
                "Cards cannot be imported while sample data is showing. Turn it off in Settings > Data & backup first.",
                icon = Icons.Outlined.ErrorOutline,
            )
            return
        }
        val cardsOn = container.preferences.state.value.walletCardsEnabled
        val bytes = try {
            files.open() ?: return
        } catch (e: CancellationException) {
            throw e
        } catch (_: BackupTooLargeException) {
            problem("This file is too large to be a NormPix cards file.")
            return
        } catch (_: Exception) {
            problem("The file couldn't be read.")
            return
        }
        val text = try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
                .removePrefix("\uFEFF")
        } catch (_: CharacterCodingException) {
            problem(NOT_A_CARDS_FILE)
            return
        }
        val version = CardsTransfer.fileVersion(text)
        if (version == null) {
            problem(NOT_A_CARDS_FILE)
            return
        }
        // A version 1 file holds payment cards only; v2/v3 may carry passes or IDs, which open even while Store cards is off.
        if (!cardsOn && version < 2) {
            overlays.alert(
                "NormPix isn't storing cards",
                "Nothing was imported. Turn on Store cards in Settings > Wallet & Cards first, then import the file.",
                icon = Icons.Outlined.ErrorOutline,
            )
            return
        }
        val found = unlock(text) ?: return
        if (found.cards.isEmpty() && found.passes.isEmpty() && found.identities.isEmpty()) {
            snackbars.show("The file has no cards in it.")
            return
        }
        // Loyalty/gift cards (v2+) and identity records (v3+) are added beside the cards, skipping any already kept.
        val passesAdded = if (found.passes.isEmpty()) null else container.passes.addAll(found.passes)
        val passesSaid = when {
            found.passes.isEmpty() -> ""
            passesAdded == null -> ". The loyalty and gift cards couldn't be saved"
            passesAdded.first == 0 -> ". Its loyalty and gift cards are already in Wallet"
            else -> ". ${passCount(passesAdded.first)} added"
        }
        val identitiesAdded = if (found.identities.isEmpty()) null else container.identities.addAll(found.identities)
        val identitiesSaid = when {
            found.identities.isEmpty() -> ""
            identitiesAdded == null -> ". The IDs and documents couldn't be saved"
            identitiesAdded.first == 0 -> ". Its IDs and documents are already in Wallet"
            else -> ". ${identityCount(identitiesAdded.first)} added"
        }
        val extrasSaid = passesSaid + identitiesSaid
        if (found.cards.isEmpty()) {
            if (found.identities.isEmpty()) {
                val onlyPasses = when {
                    passesAdded == null -> "The loyalty and gift cards couldn't be saved."
                    passesAdded.first == 0 -> "Every loyalty and gift card in the file is already in Wallet."
                    else -> "${passCount(passesAdded.first)} added to Wallet."
                }
                snackbars.show(onlyPasses, if (passesAdded == null) SnackbarKind.Error else SnackbarKind.Done)
                return
            }
            if (found.passes.isEmpty()) {
                val onlyIds = when {
                    identitiesAdded == null -> "The IDs and documents couldn't be saved."
                    identitiesAdded.first == 0 -> "Every ID and document in the file is already in Wallet."
                    else -> "${identityCount(identitiesAdded.first)} added to Wallet."
                }
                snackbars.show(onlyIds, if (identitiesAdded == null) SnackbarKind.Error else SnackbarKind.Done)
                return
            }
            val failed = passesAdded == null || identitiesAdded == null
            val parts = listOfNotNull(
                when {
                    passesAdded == null -> "The loyalty and gift cards couldn't be saved"
                    passesAdded.first == 0 -> "Every loyalty and gift card is already in Wallet"
                    else -> "${passCount(passesAdded.first)} added to Wallet"
                },
                when {
                    identitiesAdded == null -> "The IDs and documents couldn't be saved"
                    identitiesAdded.first == 0 -> "Every ID and document is already in Wallet"
                    else -> "${identityCount(identitiesAdded.first)} added to Wallet"
                },
            )
            snackbars.show(parts.joinToString(". ") + ".", if (failed) SnackbarKind.Error else SnackbarKind.Done)
            return
        }
        // The controller holds the import to the card settings: refused while Store cards is off (it may have been turned off
        // while the password was being typed), and CVVs left out while Save CVV is off.
        val merge = container.cards.addAll(found.cards)
        if (merge == null) {
            snackbars.show(if (extrasSaid.isEmpty()) "The cards couldn't be saved, so nothing was added." else "The cards couldn't be saved$extrasSaid", SnackbarKind.Error)
            return
        }
        if (merge.refused) {
            snackbars.show(if (extrasSaid.isEmpty()) "NormPix isn't storing cards, so nothing was added." else "NormPix isn't storing cards, so no cards were added$extrasSaid", SnackbarKind.Warning)
            return
        }
        val cvvLeftOut = merge.added.isNotEmpty() && !container.preferences.state.value.cardCvvEnabled && found.cards.any { it.hasCvv }
        val said = when {
            merge.added.isEmpty() -> "Every card in the file is already in Wallet"
            merge.alreadyThere == 0 -> "${count(merge.added.size)} added to Wallet"
            else -> "${count(merge.added.size)} added. ${merge.alreadyThere} already in Wallet, kept as they were"
        } + extrasSaid
        snackbars.show(if (cvvLeftOut) "$said. CVVs weren't kept, because Save CVV is off" else said)
    }

    /**
     * Asks for a password and locks [cards], [passes], and [identities] with it: the text of a cards file. Null if the
     * user closed the sheet. Building the key takes a moment, so a sheet says so meanwhile.
     */
    private suspend fun lock(
        cards: List<StoredCard>,
        now: LocalDateTime,
        passes: List<StoredPass> = emptyList(),
        identities: List<StoredIdentity> = emptyList(),
    ): String? = lockWithVault(cards, now, passes, identities, emptyList())?.first

    private suspend fun lockWithVault(
        cards: List<StoredCard>,
        now: LocalDateTime,
        passes: List<StoredPass>,
        identities: List<StoredIdentity>,
        mediaNames: List<String>,
    ): Pair<String, LockedFile.Locker?>? {
        val password = overlays.sheet<String> { dismiss ->
            // Worked out in the sheet, not before it: a Boolean held by the sheet's lambda trips the build's Compose stack
            // trace mapping ("Failed to tokenize ... lock").
            CardsPasswordSheet(
                forExport = true,
                cardCount = cards.size,
                passCount = passes.size,
                identityCount = identities.size,
                onDone = dismiss,
                withCvv = cards.any { it.hasCvv },
            )
        } ?: return null
        return overlays.loading("Locking the file") {
            withContext(Dispatchers.Default) {
                val chars = password.toCharArray()
                try {
                    val encoded = CardsTransfer.encode(cards, chars, exportedAt = now, passes = passes, identities = identities)
                    val locker = if (mediaNames.isNotEmpty()) LockedFile.locker(chars) else null
                    encoded to locker
                } finally {
                    chars.fill('\u0000')
                }
            }
        }
    }

    /**
     * Opens the cards file [text] with the password the user enters, asked again - with a word on why - until it opens or they give
     * up. Null when they gave up, or when the file turned out to be unusable (which is said). [alone]: the file is being imported
     * by itself, so "Nothing was changed" is true to say of it. [password], when known (the one a locked backup around the file
     * opened with), is tried first without asking.
     */
    suspend fun unlock(text: String, alone: Boolean = true, password: String? = null): CardsTransfer.Result.Cards? {
        val unlocked = unlockWithPassword(text, alone = alone, password = password) ?: return null
        return try {
            unlocked.result
        } finally {
            unlocked.wipe()
        }
    }

    /** Like [unlock], but also returns a copy of the password that opened [text] (caller MUST call [UnlockedCards.wipe]). */
    internal suspend fun unlockWithPassword(
        text: String,
        alone: Boolean = true,
        password: String? = null,
    ): UnlockedCards? {
        if (password != null) {
            val chars = password.toCharArray()
            val result = overlays.loading("Opening the saved cards") {
                withContext(Dispatchers.Default) { CardsTransfer.decode(text, chars) }
            }
            if (result == null) {
                chars.fill('\u0000')
                return null
            }
            when (result) {
                is CardsTransfer.Result.Cards -> return UnlockedCards(result, chars)
                CardsTransfer.Result.WrongPassword -> chars.fill('\u0000')
                is CardsTransfer.Result.Invalid -> {
                    chars.fill('\u0000')
                    problem(result.reason, nothingChanged = alone)
                    return null
                }
            }
        }
        var error: String? = null
        while (true) {
            val shownError = error
            val typed = overlays.sheet<String> { dismiss ->
                CardsPasswordSheet(forExport = false, cardCount = 0, onDone = dismiss, error = shownError)
            } ?: return null
            val chars = typed.toCharArray()
            val result = overlays.loading("Opening the file") {
                withContext(Dispatchers.Default) { CardsTransfer.decode(text, chars) }
            }
            if (result == null) {
                chars.fill('\u0000')
                return null
            }
            when (result) {
                is CardsTransfer.Result.Cards -> return UnlockedCards(result, chars)
                CardsTransfer.Result.WrongPassword -> {
                    chars.fill('\u0000')
                    error = "That password doesn't open this file. Try again."
                }
                is CardsTransfer.Result.Invalid -> {
                    chars.fill('\u0000')
                    problem(result.reason, nothingChanged = alone)
                    return null
                }
            }
        }
    }

    /**
     * Settles what an app backup does with the saved cards, passes, and IDs, before anything is written: asks "Include saved cards?"
     * (cards are a lot to put in a file, so they are only there when the user says so), unlocks with the biometric prompt while Wallet
     * lock is on, and has the user set the password they are locked with - or, in a backup locked with [backupPassword], locks them
     * with that one. Nothing is asked where there is nothing to ask - Wallet keeps no cards, or has none. Null if the user backed
     * out of the whole backup (closed a sheet, or couldn't unlock).
     */
    suspend fun forBackup(now: LocalDateTime, backupPassword: String? = null): CardsForBackup? {
        // Loyalty/gift cards and identity records go in the same locked file; with none, all below is as it always was.
        val passes = readPasses()
        val identities = readIdentities()
        val cardsOn = container.preferences.state.value.walletCardsEnabled
        if (!cardsOn && passes.isEmpty() && identities.isEmpty()) return CardsForBackup.LeftOut
        val cards = if (!cardsOn) {
            emptyList()
        } else {
            val cardsController = container.cards
            if (cardsController.state.value !is CardsState.Ready) cardsController.load()
            val state = cardsController.state.value
            if (state !is CardsState.Ready) {
                val goOn = overlays.confirm(
                    title = "Back up without your cards?",
                    message = "Your saved cards can't be read right now, so they can't go into the backup. Everything else can.",
                    confirmLabel = "Back up without them",
                    icon = Icons.Outlined.CreditCard,
                )
                return if (goOn) CardsForBackup.LeftOut else null
            }
            state.cards
        }
        if (cards.isEmpty() && passes.isEmpty() && identities.isEmpty()) return CardsForBackup.LeftOut
        val mediaNames = identities.flatMap { it.allMediaNames }.distinct()
        val what = if (identities.isEmpty()) {
            when {
                passes.isEmpty() -> "${count(cards.size)} with their full numbers, expiry and CVV where one is kept. "
                cards.isEmpty() -> "${passCount(passes.size)} with their numbers and PINs. "
                else -> "${count(cards.size)} with their full numbers, expiry and CVV where one is kept, and ${passCount(passes.size)}. "
            }
        } else {
            val items = listOfNotNull(
                cards.takeIf { it.isNotEmpty() }?.let { "${count(it.size)} with their full numbers, expiry and CVV where one is kept" },
                passes.takeIf { it.isNotEmpty() }?.let { passCount(it.size) },
                identityCount(identities.size) + if (mediaNames.isNotEmpty()) " with encrypted photos and scans" else "",
            )
            val joined = if (items.size == 1) items.first() else items.dropLast(1).joinToString(", ") + " and " + items.last()
            "$joined. "
        }
        val include = overlays.sheet<Boolean> { dismiss ->
            ConfirmSheetContent(
                title = "Include saved cards?",
                message = what + if (backupPassword != null) {
                    "They are locked with the backup's password."
                } else {
                    "They are locked with a password you set next, and nothing else in the backup is."
                },
                confirmLabel = "Include",
                cancelLabel = "Leave out",
                destructive = false,
                icon = Icons.Outlined.CreditCard,
                onConfirm = { dismiss(true) },
                onCancel = { dismiss(false) },
            )
        } ?: return null
        if (!include) return CardsForBackup.LeftOut
        if (container.preferences.state.value.walletLockEnabled && !container.lock.authenticate("Unlock to back up your cards")) {
            snackbars.show("Couldn't unlock, so nothing was backed up.", SnackbarKind.Error)
            return null
        }
        val (file, vaultLocker) = if (backupPassword != null) {
            overlays.loading("Locking your cards") {
                withContext(Dispatchers.Default) {
                    val chars = backupPassword.toCharArray()
                    try {
                        val encoded = CardsTransfer.encode(cards, chars, exportedAt = now, passes = passes, identities = identities)
                        val locker = if (mediaNames.isNotEmpty()) LockedFile.locker(chars) else null
                        encoded to locker
                    } finally {
                        chars.fill('\u0000')
                    }
                }
            }
        } else {
            lockWithVault(cards, now, passes, identities, mediaNames)
        } ?: return null
        return CardsForBackup.Locked(file, cards.size, passes.size, identities.size, mediaNames, vaultLocker)
    }

    private suspend fun problem(reason: String, nothingChanged: Boolean = true) {
        if (nothingChanged) {
            overlays.alert("Can't use this file", "Nothing was changed.\n\n$reason", icon = Icons.Outlined.ErrorOutline)
        } else {
            overlays.alert("Can't open the saved cards", reason, icon = Icons.Outlined.ErrorOutline)
        }
    }

    private fun count(n: Int) = "$n ${if (n == 1) "card" else "cards"}"

    private companion object {
        const val NOT_A_CARDS_FILE = "This file isn't a NormPix cards file. Cards files are made with Export cards, in Settings > Wallet & Cards."
    }
}

/**
 * Asks for the cards file's password. Exporting sets one - at least [CardsTransfer.MIN_PASSWORD] characters, typed twice -
 * and says it can't be recovered; importing asks for the one it was locked with. Calls [onDone] with it, or null if closed.
 */
@Composable
internal fun CardsPasswordSheet(
    forExport: Boolean,
    cardCount: Int,
    onDone: (String?) -> Unit,
    error: String? = null,
    /** Whether any card being exported has a CVV, so the sheet says what the file holds. */
    withCvv: Boolean = true,
    /** How many loyalty and gift cards go in the file beside [cardCount]. */
    passCount: Int = 0,
    /** How many identity cards and scanned documents go in the file beside [cardCount] and [passCount]. */
    identityCount: Int = 0,
) {
    var password by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf(error) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    fun submit() {
        problem = when {
            password.isEmpty() -> "Enter the password"
            forExport && password.length < CardsTransfer.MIN_PASSWORD -> "Use at least ${CardsTransfer.MIN_PASSWORD} characters"
            forExport && again != password -> "The two passwords don't match"
            else -> null
        }
        if (problem == null) onDone(password)
    }

    val transformation = if (visible) VisualTransformation.None else PasswordVisualTransformation()
    val eye: @Composable () -> Unit = {
        IconButton(onClick = { visible = !visible }) {
            Icon(
                if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                contentDescription = if (visible) "Hide password" else "Show password",
            )
        }
    }
    val exportSubtitle = when {
        identityCount > 0 -> {
            val parts = listOfNotNull(
                cardCount.takeIf { it > 0 }?.let {
                    "$it ${if (it == 1) "card" else "cards"}, with their full numbers and expiry" +
                        if (withCvv) " and CVV where one is saved" else ""
                },
                passCount.takeIf { it > 0 }?.let {
                    "$it ${if (it == 1) "loyalty or gift card" else "loyalty and gift cards"}"
                },
                "$identityCount ${if (identityCount == 1) "ID or document" else "IDs and documents"}",
            )
            if (parts.size == 1) parts.first() else parts.dropLast(1).joinToString(", ") + ", and " + parts.last()
        }
        cardCount == 0 && passCount > 0 ->
            "$passCount ${if (passCount == 1) "loyalty or gift card" else "loyalty and gift cards"}, with their numbers and PINs"
        passCount > 0 ->
            "$cardCount ${if (cardCount == 1) "card" else "cards"}, with their full numbers and expiry" +
                (if (withCvv) " and CVV where one is saved" else "") +
                ", and $passCount ${if (passCount == 1) "loyalty or gift card" else "loyalty and gift cards"}"
        else ->
            "$cardCount ${if (cardCount == 1) "card" else "cards"}, with their full numbers and expiry" +
                if (withCvv) " and CVV where one is saved" else ""
    }
    EditorSheet(
        title = if (forExport) "Lock the cards file" else "Open the cards file",
        subtitle = if (forExport) exportSubtitle else "Enter the password it was locked with",
        saveLabel = if (forExport) "Export" else "Open",
        onSave = ::submit,
        errorText = problem,
    ) {
        TonalPasswordField(
            value = password,
            onValueChange = {
                password = it
                problem = null
            },
            modifier = Modifier.focusRequester(focus),
            label = "Password",
            visible = visible,
            onToggleVisible = { visible = !visible },
            imeAction = if (forExport) ImeAction.Next else ImeAction.Done,
            isError = problem != null && !forExport,
        )
        if (forExport) {
            Spacer(Modifier.height(AppSpacing.md))
            TonalPasswordField(
                value = again,
                onValueChange = {
                    again = it
                    problem = null
                },
                label = "Password again",
                visible = visible,
                onToggleVisible = { visible = !visible },
                imeAction = ImeAction.Done,
                isError = problem != null,
            )
            Spacer(Modifier.height(AppSpacing.md))
            Text(
                "Anyone with the file and this password can see your cards in full. NormPix can't recover a forgotten password, " +
                    "so keep it somewhere safe.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
