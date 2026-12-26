package com.example.normpix.finance.ui

import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.ButtonDefaults
import com.example.normpix.ui.components.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import com.example.normpix.banks.ui.AccountBadge
import com.example.normpix.finance.domain.Account
import com.example.normpix.navigation.LocalAppContainer

import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.normpix.finance.domain.Category
import com.example.normpix.finance.domain.CategoryType
import com.example.normpix.finance.domain.FinanceConflictException
import com.example.normpix.finance.domain.FinanceTransaction
import com.example.normpix.finance.domain.FinanceValidationException
import com.example.normpix.finance.domain.FREQUENT_DAYS
import com.example.normpix.finance.domain.FrequentEntry
import com.example.normpix.finance.domain.frequentEntries
import com.example.normpix.finance.domain.Person
import com.example.normpix.finance.domain.RepeatPlan
import com.example.normpix.finance.domain.SplitPart
import com.example.normpix.finance.domain.TransactionType
import com.example.normpix.finance.domain.cardBillTarget
import com.example.normpix.finance.domain.creditRoom
import com.example.normpix.finance.domain.minorToInputText
import com.example.normpix.finance.domain.parseMinorUnits
import com.example.normpix.finance.share.ExistingEntryActionCard
import com.example.normpix.finance.share.ExistingEntryMatch
import com.example.normpix.finance.share.ExistingEntryPlan
import com.example.normpix.finance.share.PaymentAppReceipts
import com.example.normpix.finance.share.PictureText
import com.example.normpix.finance.share.ShareNotice
import com.example.normpix.finance.share.SharedDraftNotice
import com.example.normpix.finance.share.SharedTextReading
import com.example.normpix.finance.share.SharedTransactionImport
import com.example.normpix.finance.share.SharedTransactionPrefill
import com.example.normpix.ui.components.AppLoadingState
import com.example.normpix.ui.components.LocalAppScope
import com.example.normpix.ui.components.LocalOverlays
import com.example.normpix.ui.components.LocalSnackbars
import com.example.normpix.ui.components.DiscardChangesGuard
import com.example.normpix.ui.components.EditorSheet
import com.example.normpix.ui.components.ProvideArtworkSeed
import com.example.normpix.ui.components.RevealVisibility
import com.example.normpix.ui.components.politeLiveRegion
import com.example.normpix.ui.components.rememberAppHaptics
import com.example.normpix.ui.theme.AppIconSizes
import com.example.normpix.ui.theme.AppMotion
import com.example.normpix.ui.theme.AppRadius
import com.example.normpix.ui.theme.AppSpacing
import com.example.normpix.ui.theme.rememberReducedMotion
import java.io.File
import java.time.LocalDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * The add / edit transaction editor, shown as a bottom sheet (see `AppOverlays.sheet`): pull the
 * handle down, tap the scrim or press back to leave - with a question first when there are unsaved
 * changes. Calls [onDone] with true once saved, or null when closed without saving.
 *
 * Ordered by what matters for fast entry - type, amount, category, account, date - with payee and
 * note tucked behind a disclosure until wanted. When [existingId] is set, the transaction is loaded
 * first and edited in place (same id and creation time).
 */
@Composable
fun TransactionEditorSheet(
    initialType: TransactionType,
    existingId: Long?,
    onDone: (Boolean?) -> Unit,
    /** The account a new transaction starts on, instead of the default one (a card's "Add expense"). */
    initialAccountId: Long? = null,
    /** The person a new expense starts on (a person's "Add expense"). */
    initialPersonId: Long? = null,
    /** What a new transaction starts with when it comes from text shared by another app (see `SharedTransactionImport`). */
    prefill: SharedTransactionPrefill? = null,
    /**
     * "Add again" (a transaction's details; 2026-11-18): a new transaction that starts as a copy of this one - its type, amount,
     * category, account, payee, note, person and tags - dated now, with no picture and not repeating. What has been archived or
     * deleted since is left for the user to pick.
     */
    copyOf: FinanceTransaction? = null,
    /** Switches a new expense into the EMI setup flow pre-filled with whatever has been typed so far. */
    onPayInEmis: ((PurchaseEmiSeed) -> Unit)? = null,
) {
    if (existingId == null) {
        TransactionEditor(
            initialType = initialType,
            existing = null,
            onDone = onDone,
            initialAccountId = initialAccountId,
            initialPersonId = initialPersonId,
            prefill = prefill,
            copyOf = copyOf,
            onPayInEmis = onPayInEmis,
        )
        return
    }
    val controller = LocalFinance.current
    val loaded by produceState<AsyncValue<FinanceTransaction?>>(AsyncValue.Loading, existingId) {
        value = try {
            AsyncValue.Data(controller.repository.transactionById(existingId))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AsyncValue.Failure(e)
        }
    }
    when (val state = loaded) {
        is AsyncValue.Data -> {
            val existing = state.value
            if (existing == null) {
                LaunchedEffect(Unit) { onDone(null) }
            } else {
                TransactionEditor(initialType = existing.type, existing = existing, onDone = onDone)
            }
        }
        else -> AppLoadingState(Modifier.fillMaxWidth().height(280.dp))
    }
}

@Composable
private fun TransactionEditor(
    initialType: TransactionType,
    existing: FinanceTransaction?,
    onDone: (Boolean?) -> Unit,
    initialAccountId: Long? = null,
    initialPersonId: Long? = null,
    prefill: SharedTransactionPrefill? = null,
    copyOf: FinanceTransaction? = null,
    onPayInEmis: ((PurchaseEmiSeed) -> Unit)? = null,
) {
    val controller = LocalFinance.current
    val finance = rememberFinanceState()
    val overlays = LocalOverlays.current
    val snackbars = LocalSnackbars.current
    val haptics = rememberAppHaptics()
    val scope = rememberCoroutineScope()
    val appScope = LocalAppScope.current
    // Starts from [existing], or switches to an already-recorded entry when the user chooses to update it from a shared receipt.
    var activeExisting by remember { mutableStateOf(existing) }
    val isEditing = activeExisting != null
    val isFinanced = activeExisting?.financedByAccountId != null

    var type by remember { mutableStateOf(prefill?.type ?: initialType) }
    // A shared message that doesn't say which way the money went leaves the type unchosen: the user picks it.
    var typeChosen by remember { mutableStateOf(prefill == null || prefill.type != null) }
    var amount by remember {
        mutableStateOf(
            (existing?.amount ?: copyOf?.amount ?: prefill?.amount)?.let { minorToInputText(it, finance.currency.decimals) }.orEmpty(),
        )
    }
    var payee by remember { mutableStateOf((existing?.payee ?: copyOf?.payee ?: prefill?.payee).orEmpty()) }
    var note by remember { mutableStateOf((existing?.note ?: copyOf?.note ?: prefill?.note).orEmpty()) }
    var categoryId by remember {
        mutableStateOf(
            existing?.categoryId
                ?: (copyOf?.categoryId ?: prefill?.categoryId)?.takeIf { id -> finance.category(id)?.archived == false },
        )
    }
    // Who an expense was spent on; an archived person stays on an expense that already has them, but is not offered to a new one.
    var personId by remember {
        mutableStateOf(
            existing?.personId
                ?: (copyOf?.personId ?: initialPersonId)?.takeIf { id -> initialType == TransactionType.Expense && finance.activePeople.any { it.id == id } },
        )
    }
    // A shared receipt that shows an account's number, which none of the user's accounts is known by, starts with no account
    // chosen: the default one would be a guess about which account the money moved through.
    val startAccountId = existing?.accountId
        ?: (copyOf?.accountId ?: prefill?.accountId ?: initialAccountId)?.takeIf { id -> finance.visibleActiveAccounts.any { it.id == id } }
        ?: finance.defaultAccount?.id?.takeIf { prefill?.accountNeedsChoice != true }
    var accountId by remember { mutableStateOf(startAccountId) }
    val walletCards = LocalWalletCards.current
    val reminders = LocalReminderLauncher.current
    var toAccountId by remember {
        mutableStateOf(
            existing?.toAccountId
                ?: copyOf?.toAccountId?.takeIf { id -> id != startAccountId && finance.visibleActiveAccounts.any { it.id == id } }
                // A shared payment to the user's own credit card arrives as that card's bill: a transfer onto it; one to another of
                // their accounts, as a transfer to that account. Where that account couldn't be told, none is picked for them.
                ?: prefill?.toAccountId?.takeIf { id -> finance.visibleActiveAccounts.any { it.id == id } }
                ?: if (initialType == TransactionType.Transfer && prefill?.toAccountNeedsChoice != true) {
                    finance.visibleActiveAccounts.firstOrNull { it.id != startAccountId }?.id
                } else {
                    null
                },
        )
    }
    var occurredAt by remember {
        mutableStateOf(existing?.occurredAt ?: prefill?.occurredAt ?: LocalDateTime.now().withSecond(0).withNano(0))
    }
    // A shared message's date that couldn't be read is never quietly replaced by today: it has to be picked.
    var dateUnset by remember { mutableStateOf(prefill?.dateNeedsChoice == true) }
    // How it repeats, if it does: saving then records it as the first of a repeating payment. Not offered to one that already belongs to one.
    // Never set from a shared receipt or picture: a bill says what was paid, not that it repeats or when that stops.
    var repeat by remember { mutableStateOf<RepeatPlan?>(null) }
    // Its tags (an expense's or income's: a transfer has none, so they are kept here while it is one, and not saved).
    var tagIds by remember { mutableStateOf(existing?.tagIds ?: copyOf?.tagIds?.filterTo(LinkedHashSet()) { finance.tag(it) != null }.orEmpty()) }
    // One part of a split payment: every part, as stored, so the Split field can say how many there are and open them. Such a part is
    // saved on its own (what the parts share changes in every part with it), can't change kind and can't repeat.
    val isSplitPart = activeExisting?.splitGroup != null
    val splitRows by produceState(emptyList<FinanceTransaction>(), activeExisting?.splitGroup, finance.revision) {
        value = try {
            activeExisting?.splitGroup?.let { controller.repository.splitParts(it) }.orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }
    var showDetails by remember {
        mutableStateOf(
            existing?.payee != null || existing?.note != null || prefill?.payee != null || prefill?.note != null ||
                !copyOf?.payee.isNullOrEmpty() || !copyOf?.note.isNullOrEmpty(),
        )
    }
    var saving by remember { mutableStateOf(false) }
    var pickingDate by remember { mutableStateOf(false) }
    var pickingTime by remember { mutableStateOf(false) }

    // The picture: the one saved on the transaction (until it is removed or replaced), and a new one not saved yet.
    val pictureStore = controller.pictures
    val pictureReader = LocalAppContainer.current.sharedPictures
    val is24Hour = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
    var keptPicture by remember { mutableStateOf(existing?.picture) }
    var draftPicture by remember { mutableStateOf(prefill?.picture) }
    val keptFile = remember(keptPicture) { pictureStore?.file(keptPicture) }
    val shownPicture = draftPicture ?: keptFile
    // The sheet wears the colour of the category chosen; with none, of the picture attached to it (read once, off the main thread, and
    // kept while the next is read), else of the card of the account it is on, else the app's own (see artworkSeedOf).
    ProvideArtworkSeed(artworkSeedOf(finance.category(categoryId), rememberPictureSeed(shownPicture), accountArtworkSeed(accountId)))
    var viewingPicture by remember { mutableStateOf(false) }
    // A payment read from an attached picture is looked for among those already recorded, as a shared one is.
    var readFromPicture by remember { mutableStateOf(false) }
    var pictureReference by remember { mutableStateOf<String?>(null) }
    // An existing entry matched by this share (or by reading a receipt attached here), and state if the user switches to update it.
    var liveMatch by remember { mutableStateOf(prefill?.existingMatch) }
    var matchSourcePrefill by remember { mutableStateOf(prefill) }
    var updatingExisting by remember { mutableStateOf<ExistingEntryPlan?>(null) }
    var savedNewDraft by remember { mutableStateOf<NewDraftSnapshot?>(null) }
    // What reading a picture attached here came to, said at the top of the form (kept while it hides, to ease it out),
    // and what went wrong getting one, said under the picture field: a snackbar would sit under this sheet.
    var pictureNote by remember { mutableStateOf<PictureNote?>(null) }
    var pictureNoteShown by remember { mutableStateOf(false) }
    var picturesRead by remember { mutableIntStateOf(0) }
    var pictureProblem by remember { mutableStateOf<String?>(null) }
    // What the user set themselves, which a picture read later never changes.
    var typeTouched by remember { mutableStateOf(false) }
    var dateTouched by remember { mutableStateOf(false) }
    var accountTouched by remember { mutableStateOf(false) }
    // A draft the form didn't save goes with it (a save files its own copy), unless handed off to "Pay in EMIs".
    var pictureHandedOff by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { if (!pictureHandedOff) pictureStore?.discard(draftPicture) } }

    var amountError by remember { mutableStateOf<String?>(null) }
    val amountFocus = remember { FocusRequester() }
    var typeError by remember { mutableStateOf<String?>(null) }
    var categoryError by remember { mutableStateOf<String?>(null) }
    var accountError by remember { mutableStateOf<String?>(null) }
    var dateError by remember { mutableStateOf<String?>(null) }
    var formError by remember { mutableStateOf<String?>(null) }

    val isTransfer = type == TransactionType.Transfer
    val role = type.role()

    fun snapshot() = listOf(
        activeExisting?.id, type, amount, payee, note, categoryId, accountId, toAccountId, occurredAt, personId, repeat,
        keptPicture, draftPicture?.path, tagIds.sorted(),
    ).joinToString("|")
    val initialSnapshot = remember { snapshot() }
    // A draft filled in from shared text is the user's to keep or throw away, so leaving it asks first, edited or not.
    val dirty = snapshot() != initialSnapshot || prefill != null || updatingExisting != null

    DiscardChangesGuard(dirty = dirty, saving = saving, isEditing = isEditing, keptMessage = "The transaction stays as it was.")

    fun pickDefaultDestination() {
        toAccountId = finance.visibleActiveAccounts.firstOrNull { it.id != accountId }?.id
    }

    fun setType(next: TransactionType) {
        type = next
        categoryError = null
        accountError = null
        // Only an expense is spent on someone.
        if (next != TransactionType.Expense) personId = null
        if (next == TransactionType.Transfer) {
            categoryId = null
            if (toAccountId == null || toAccountId == accountId) pickDefaultDestination()
        } else {
            toAccountId = null
            if (finance.category(categoryId)?.type != CategoryType.forTransaction(next)) categoryId = null
        }
    }

    fun newCategory() {
        scope.launch {
            val created = overlays.sheet<Category> { dismiss ->
                CategoryFormSheet(type = CategoryType.forTransaction(type), existing = null, onDone = dismiss)
            }
            if (created != null) {
                categoryId = created.id
                categoryError = null
            }
        }
    }

    fun newPerson() {
        scope.launch {
            val created = overlays.sheet<Person> { dismiss -> PersonFormSheet(existing = null, onDone = dismiss) }
            if (created != null) personId = created.id
        }
    }

    /**
     * False when the user would rather not save what looks like a payment already recorded. Only asked for a new one read
     * from a share or a picture: those are the ones that may well have been entered before.
     */
    suspend fun notADuplicate(draft: FinanceTransaction): Boolean {
        if (isEditing || (prefill == null && !readFromPicture)) return true
        val reference = prefill?.reference ?: pictureReference
        val source = matchSourcePrefill
        val found = try {
            ExistingEntryMatch.findMatch(
                repository = controller.repository,
                type = draft.type,
                amount = draft.amount,
                grossAmount = source?.grossAmount,
                occurredAt = draft.occurredAt,
                payee = if (draft.type == TransactionType.Transfer) null else draft.payee,
                reference = reference,
                categoryId = draft.categoryId,
                toAccountId = draft.toAccountId,
                timeKnown = if (dateTouched) true else source?.timeRead ?: true,
                allowRecurringWindow = !dateUnset,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } ?: return true
        val match = found.transaction
        if (liveMatch?.id != match.id) liveMatch = match
        val described = SharedTransactionImport.describe(match, finance.money, LocalDateTime.now(), is24Hour)
            .replaceFirstChar { it.uppercase() }
        val message = if (draftPicture != null && match.picture == null) {
            "$described looks like the same payment, and has no receipt attached. Go back to attach this receipt to it, or save this one as well?"
        } else {
            "$described looks like the same payment. Save this one as well?"
        }
        return overlays.confirm(
            title = "Already recorded?",
            message = message,
            confirmLabel = "Save anyway",
            cancelLabel = "Go back",
        )
    }

    /**
     * Attaches the shared receipt directly to [plan]'s existing transaction (with optional merged note/time when
     * [pictureOnly] is false), shows an Undo snackbar, and closes the sheet.
     */
    fun attachToExistingNow(plan: ExistingEntryPlan, pictureOnly: Boolean) {
        if (saving) return
        val draftFile = draftPicture ?: return
        saving = true
        formError = null
        val target = if (pictureOnly) plan.existing else plan.updated
        scope.launch {
            try {
                val undo = controller.saveTransactionUndoably(target, PictureEdit.Attach(draftFile))
                haptics.success()
                val label = target.payee?.takeIf { it.isNotBlank() }?.let { " to $it" }.orEmpty()
                val message = if (plan.isSplit) "Receipt attached to split payment" else "Receipt attached$label"
                snackbars.offerUndo(message, controller, undo, appScope)
                onDone(true)
            } catch (e: FinanceValidationException) {
                formError = e.message
            } catch (e: FinanceConflictException) {
                formError = e.message
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                formError = "Couldn't attach the receipt. Your other data is unchanged."
            } finally {
                saving = false
            }
        }
    }

    /** Switches this sheet into editing [plan]'s existing transaction with the receipt and merged updates pre-filled. */
    fun reviewExisting(plan: ExistingEntryPlan) {
        if (saving) return
        haptics.selection()
        savedNewDraft = NewDraftSnapshot(
            type = type,
            typeChosen = typeChosen,
            amount = amount,
            payee = payee,
            note = note,
            categoryId = categoryId,
            personId = personId,
            accountId = accountId,
            toAccountId = toAccountId,
            occurredAt = occurredAt,
            dateUnset = dateUnset,
            repeat = repeat,
            tagIds = tagIds,
            showDetails = showDetails,
        )
        activeExisting = plan.existing
        updatingExisting = plan
        type = plan.updated.type
        typeChosen = true
        amount = minorToInputText(plan.updated.amount, finance.currency.decimals)
        payee = plan.updated.payee.orEmpty()
        note = plan.updated.note.orEmpty()
        categoryId = plan.updated.categoryId
        personId = plan.updated.personId
        accountId = plan.updated.accountId
        toAccountId = plan.updated.toAccountId
        occurredAt = plan.updated.occurredAt
        dateUnset = false
        repeat = null
        tagIds = plan.updated.tagIds
        keptPicture = plan.existing.picture
        showDetails = plan.updated.payee != null || plan.updated.note != null
        amountError = null
        typeError = null
        categoryError = null
        accountError = null
        dateError = null
        formError = null
        pictureNoteShown = false
        picturesRead++
    }

    /** Restores the original new-transaction draft after [reviewExisting]. */
    fun switchBackToNew() {
        if (saving) return
        val back = savedNewDraft ?: return
        haptics.selection()
        activeExisting = null
        updatingExisting = null
        savedNewDraft = null
        type = back.type
        typeChosen = back.typeChosen
        amount = back.amount
        payee = back.payee
        note = back.note
        categoryId = back.categoryId
        personId = back.personId
        accountId = back.accountId
        toAccountId = back.toAccountId
        occurredAt = back.occurredAt
        dateUnset = back.dateUnset
        repeat = back.repeat
        tagIds = back.tagIds
        keptPicture = null
        showDetails = back.showDetails
        amountError = null
        typeError = null
        categoryError = null
        accountError = null
        dateError = null
        formError = null
        picturesRead++
    }

    fun save() {
        if (saving) return
        val parsed = parseMinorUnits(amount, finance.currency.decimals)
        formError = null
        amountError = if (parsed == null || parsed <= 0) "Enter an amount greater than zero" else null
        typeError = if (!typeChosen) "Choose expense or income" else null
        categoryError = if (typeChosen && !isTransfer && categoryId == null) "Choose a category" else null
        accountError = when {
            accountId == null -> "Choose an account"
            isTransfer && toAccountId == null -> "Choose where the money goes"
            isTransfer && toAccountId == accountId -> "Choose two different accounts"
            else -> null
        }
        dateError = if (dateUnset) "Choose the date" else null
        // The amount is the one thing typed: a missing one takes the cursor (and the keyboard) back to it.
        if (amountError != null) runCatching { amountFocus.requestFocus() }
        if (amountError != null || typeError != null || categoryError != null || accountError != null || dateError != null || parsed == null) return
        // Saving what is already saved changes nothing: the sheet closes without announcing a change that never happened.
        if (isEditing && !dirty) {
            onDone(false)
            return
        }

        saving = true
        val now = LocalDateTime.now()
        val lockedExisting = activeExisting?.takeIf { it.financedByAccountId != null }
        val draft = FinanceTransaction(
            id = activeExisting?.id,
            type = lockedExisting?.type ?: type,
            amount = lockedExisting?.amount ?: parsed,
            accountId = lockedExisting?.accountId ?: accountId!!,
            toAccountId = if (lockedExisting != null) lockedExisting.toAccountId else if (isTransfer) toAccountId else null,
            categoryId = if (isTransfer) null else categoryId,
            occurredAt = occurredAt,
            payee = if (isTransfer) null else payee,
            note = note,
            recurringId = activeExisting?.recurringId,
            createdAt = activeExisting?.createdAt ?: now,
            updatedAt = now,
            personId = if (type == TransactionType.Expense) personId else null,
            picture = activeExisting?.picture,
            // A transfer has no tags; a tag deleted while the form was open is not one to save.
            tagIds = if (isTransfer) emptySet() else tagIds.filterTo(LinkedHashSet()) { finance.tag(it) != null },
        )
        val pictureEdit = draftPicture?.let { PictureEdit.Attach(it) }
            ?: if (keptPicture != activeExisting?.picture) PictureEdit.Remove else PictureEdit.Unchanged
        scope.launch {
            try {
                if (!notADuplicate(draft)) return@launch
                // The end is worked out from the date as it is now, so "after 12 payments" is 12 from the date that is saved.
                val schedule = repeat?.takeIf { activeExisting?.recurringId == null && !isSplitPart && !isFinanced }?.schedule(draft.occurredAt)
                val saved = if (schedule != null) {
                    controller.saveTransactionAndRepeat(draft, schedule, pictureEdit)
                } else {
                    controller.saveTransaction(draft, pictureEdit)
                }
                haptics.success()
                // A payment set to repeat gets a reminder of its own at once, linked to the repeating payment.
                if (schedule != null) {
                    saved.recurringId?.let { ruleId -> controller.repository.recurringRules().firstOrNull { it.id == ruleId } }
                        ?.let { rule -> reminders?.linkAutomatically(rule) }
                }
                val repeating = schedule?.let { " · ${describeRepeat(it).replaceFirstChar { c -> c.lowercase() }}" }.orEmpty()
                val updating = updatingExisting
                val message = when {
                    updating != null && pictureEdit is PictureEdit.Attach && updating.replacesPicture -> "Receipt replaced"
                    updating != null && pictureEdit is PictureEdit.Attach -> {
                        val label = saved.payee?.takeIf { it.isNotBlank() }?.let { " to $it" }.orEmpty()
                        "Receipt attached$label"
                    }
                    isEditing -> "${saved.type.label} updated$repeating"
                    else -> "${saved.type.label} of ${finance.money.format(saved.amount)} saved$repeating"
                }
                snackbars.show(message)
                onDone(true)
            } catch (e: FinanceValidationException) {
                formError = e.message
            } catch (e: FinanceConflictException) {
                formError = e.message
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                formError = "Couldn't save. Your other data is unchanged."
            } finally {
                saving = false
            }
        }
    }

    /**
     * Opens the split editor over this form: what the parts share (account, date and time, payee, who it was for, tags, the picture) is
     * what the form says now. A new split starts with this payment's category and amount as its first part and an empty second;
     * a part of a split already starts from all its parts, this one as the form has it. Saved there, the form closes with it.
     */
    fun openSplit() {
        if (saving) return
        formError = null
        val decimals = finance.currency.decimals
        val parsed = parseMinorUnits(amount, decimals)?.takeIf { it > 0 }
        val storedParts = splitRows.takeIf { isSplitPart && it.size >= 2 }
        // What the parts share has to be settled first, as a save needs it: an account, a date and, for a new split, an amount to share.
        accountError = if (accountId == null) "Choose an account" else null
        dateError = if (dateUnset) "Choose the date" else null
        amountError = if (storedParts == null && parsed == null) "Enter the amount to split" else null
        if (amountError != null) runCatching { amountFocus.requestFocus() }
        if (accountError != null || dateError != null || amountError != null) return
        if (repeat != null) {
            formError = "A split payment can't repeat. Turn the repeat off first."
            return
        }
        val now = LocalDateTime.now()
        val parts = if (storedParts != null) {
            storedParts.map { row ->
                // This part as the form has it now; the others as they are stored.
                if (row.id == activeExisting?.id) SplitPart(categoryId ?: row.categoryId, parsed ?: row.amount, note.trim().ifEmpty { null }, row.id)
                else SplitPart(row.categoryId, row.amount, row.note, row.id)
            }
        } else {
            listOf(SplitPart(categoryId, parsed ?: 0L, note.trim().ifEmpty { null }, activeExisting?.id), SplitPart(null, 0L))
        }
        val payment = FinanceTransaction(
            id = activeExisting?.id,
            type = type,
            amount = parts.sumOf { it.amount },
            accountId = accountId!!,
            categoryId = categoryId,
            occurredAt = occurredAt,
            payee = payee,
            recurringId = activeExisting?.recurringId,
            createdAt = activeExisting?.createdAt ?: now,
            updatedAt = now,
            personId = if (type == TransactionType.Expense) personId else null,
            picture = activeExisting?.picture,
            tagIds = tagIds.filterTo(LinkedHashSet()) { finance.tag(it) != null },
        )
        val group = storedParts?.firstOrNull()?.splitGroup
        val pictureEdit = draftPicture?.let { PictureEdit.Attach(it) }
            ?: if (keptPicture != activeExisting?.picture) PictureEdit.Remove else PictureEdit.Unchanged
        scope.launch {
            val done = overlays.sheet<Boolean> { dismiss -> SplitEditorSheet(payment, group, parts, onDone = dismiss, picture = pictureEdit) }
            if (done == true) onDone(true)
        }
    }

    /** Says at the top of the form what reading a picture came to, in place of what the last picture said, if anything. */
    fun sayAboutPicture(note: PictureNote) {
        pictureNote = note
        pictureNoteShown = true
        picturesRead++
    }

    /** Puts [fill] in the form: what a picture says, field by field. */
    fun applyFill(fill: PictureFill) {
        fill.type?.let {
            typeChosen = true
            typeError = null
            setType(it)
        }
        fill.amount?.let {
            amount = minorToInputText(it, finance.currency.decimals)
            amountError = null
        }
        fill.payee?.let {
            payee = it
            showDetails = true
        }
        fill.note?.let {
            note = it
            showDetails = true
        }
        fill.categoryId?.let {
            categoryId = it
            categoryError = null
        }
        fill.occurredAt?.let {
            occurredAt = it
            dateUnset = false
            dateError = null
        }
        fill.accountId?.let {
            accountId = it
            accountError = null
        }
        // A number nothing matches: the account the form started with is a guess; it is the user's to choose.
        if (fill.chooseAccount) {
            accountId = null
            accountError = null
        }
        // Where a transfer went: the card or account the picture shows, or - when it couldn't tell - none, not the one the form
        // picked when it became a transfer.
        fill.toAccountId?.takeIf { it != accountId }?.let {
            toAccountId = it
            accountError = null
        }
        if (fill.chooseToAccount) toAccountId = null
    }

    /**
     * Fills in from what a picture says ([found], read from [readText]) whatever the form doesn't have yet, and says what
     * it filled in.
     */
    fun fillFromPicture(found: SharedTransactionPrefill, readText: String) {
        val fill = pictureFill(
            found,
            FormGaps(
                type = type,
                typeOpen = !typeChosen ||
                    (!isEditing && !typeTouched && amount.isBlank() && type != TransactionType.Transfer),
                amountEmpty = amount.isBlank(),
                payeeEmpty = payee.isBlank(),
                noteEmpty = note.isBlank(),
                categoryEmpty = categoryId == null,
                dateOpen = dateUnset || (!isEditing && !dateTouched && prefill?.occurredAt == null),
                accountOpen = !isEditing && !accountTouched && initialAccountId == null && prefill?.accountId == null,
            ),
        )
        applyFill(fill)
        readFromPicture = true
        pictureReference = found.reference
        if (!isEditing && found.existingMatch != null) {
            liveMatch = found.existingMatch
            matchSourcePrefill = found.copy(readText = readText)
        }
        val summary = fill.summary
        // Why it became a transfer, when the picture made it one, and which of its accounts are the user's to choose.
        val accountNotices = listOfNotNull(
            found.transferNotice.takeIf { fill.type == TransactionType.Transfer },
            found.accountNotice.takeIf { fill.chooseAccount },
            found.toAccountNotice.takeIf { fill.chooseToAccount },
        )
        sayAboutPicture(
            if (summary != null) {
                PictureNote(
                    "Filled in from the picture",
                    "Read on this phone${found.app?.let { " as a $it receipt" }.orEmpty()}, which can get things wrong. " +
                        "Check each detail, then save.",
                    notices = listOfNotNull(
                        ShareNotice("Filled in $summary."),
                        ShareNotice("Anything already filled in stays as it was.").takeIf { fill.kept },
                    ) + accountNotices,
                    readText = readText,
                )
            } else {
                PictureNote(
                    "Picture attached",
                    "What it shows is already filled in.",
                    notices = accountNotices,
                    readText = readText,
                )
            },
        )
    }

    /** What [read] says as a payment, read the way a shared picture is; null when it doesn't look like one. */
    suspend fun paymentIn(read: PictureText): SharedTransactionPrefill? {
        val now = LocalDateTime.now()
        val reading = PaymentAppReceipts.readAsync("", read, finance.currency, now.toLocalDate())
        if (reading !is SharedTextReading.Draft) return null
        return SharedTransactionImport.prefill(reading.draft, read.text, finance.toImportContext(), controller.repository, now, walletCards?.cards.orEmpty())
    }

    /**
     * Reads the attached picture again, under the loading sheet, and puts what it says in place of what the form has (see
     * [pictureRefill]): a picture an earlier NormPix read wrongly is read by this one's readers. Nothing changes until it
     * is read, so a cancelled reading leaves the form as it was; and nothing is saved until the form is.
     */
    fun readPictureAgain() {
        val picture = shownPicture ?: return
        scope.launch {
            val again = overlays.loading(READING_PICTURE, "NormPix is reading it again on this phone, to put what it says in the form.") {
                val read = pictureReader.read(Uri.fromFile(picture))
                PictureReading(read?.text, read?.let { paymentIn(it) })
            } ?: return@launch
            pictureProblem = null
            val found = again.found
            when {
                again.text == null -> sayAboutPicture(PictureNote("Read again", "No text could be read from it, so nothing changed."))
                found == null -> sayAboutPicture(
                    PictureNote("Read again", "It doesn't look like a payment, so nothing changed.", readText = again.text),
                )
                else -> {
                    val fill = pictureRefill(
                        found,
                        FormValues(
                            type = type.takeIf { typeChosen },
                            amount = parseMinorUnits(amount, finance.currency.decimals),
                            payee = payee,
                            note = note,
                            categoryId = categoryId,
                            occurredAt = occurredAt.takeIf { !dateUnset },
                            accountId = accountId,
                            toAccountId = toAccountId,
                        ),
                    )
                    applyFill(fill)
                    readFromPicture = true
                    pictureReference = found.reference
                    val changed = fill.summary
                    sayAboutPicture(
                        PictureNote(
                            "Read again",
                            if (changed != null) {
                                "Read on this phone${found.app?.let { " as a $it receipt" }.orEmpty()}, which can get things wrong. " +
                                    "Check each detail, then save."
                            } else {
                                "The form already says what the picture shows."
                            },
                            notices = listOfNotNull(changed?.let { ShareNotice("Changed $it.") }),
                            readText = again.text,
                        ),
                    )
                }
            }
        }
    }

    /**
     * Reads [draft] while the loading sheet is up ([rememberPictureInput]) and gives back what attaching it does: put it in
     * place of any picture, then fill in from what it says whatever the form doesn't have yet. The form doesn't change until
     * then, so a cancelled reading leaves it as it was. The text is read from the [original] picture when there is one: the
     * draft is scaled down, and small print reads worse.
     */
    suspend fun readPicture(draft: File, original: Uri?): () -> Unit {
        val read = original?.let { pictureReader.read(it) } ?: pictureReader.read(Uri.fromFile(draft))
        val found = read?.let { paymentIn(it) }
        return {
            pictureStore?.discard(draftPicture)
            draftPicture = draft
            pictureProblem = null
            when {
                read == null -> sayAboutPicture(PictureNote("Picture attached", "No text could be read from it, so nothing was filled in."))
                found == null -> sayAboutPicture(
                    PictureNote("Picture attached", "It doesn't look like a payment, so nothing was filled in.", readText = read.text),
                )
                else -> fillFromPicture(found, read.text)
            }
        }
    }

    val noun = if (typeChosen) type.label.lowercase() else "transaction"
    val accounts = finance.accounts.filter { (!it.isSubLoan && !it.archived) || it.id == accountId || it.id == toAccountId }
    val categories = finance.categories.filter {
        it.type == CategoryType.forTransaction(type) && (!it.archived || it.id == categoryId)
    }
    // How far this expense would take a credit card past its limit (null when it would not, or it is not a card with one).
    val chosenAccount = finance.account(accountId)
    val liveAmount = parseMinorUnits(amount, finance.currency.decimals)?.takeIf { it > 0 }
    val overLimitBy = if (!isFinanced && type == TransactionType.Expense && liveAmount != null && chosenAccount?.id != null) {
        creditRoom(
            chosenAccount.creditLimit,
            balanceWithout(activeExisting, chosenAccount.id, finance.effectiveCardBalance(chosenAccount.id)) - liveAmount,
        )?.takeIf { it.overLimit }?.let { -it.available }
    } else {
        null
    }
    // An expense that says it went to one of the user's credit cards is that card's bill: offered as a transfer onto it, so the
    // card's balance comes down and the money isn't spent twice (see `cardBillTarget`).
    val categoryName = finance.category(categoryId)?.name.orEmpty()
    val billCard = remember(type, typeChosen, isFinanced, payee, note, categoryName, accountId, finance.accounts) {
        if (!typeChosen || type != TransactionType.Expense || isFinanced) {
            null
        } else {
            cardBillTarget("$payee $note $categoryName", finance.visibleActiveAccounts, paidFrom = accountId) { finance.catalog.resolve(it)?.key }
        }
    }

    fun recordAsBillPayment(card: Account) {
        haptics.selection()
        typeChosen = true
        typeTouched = true
        typeError = null
        setType(TransactionType.Transfer)
        toAccountId = card.id
        if (note.isBlank()) note = "Card bill payment"
        showDetails = true
    }

    // A shared draft that already has its amount opens for reading, without the keyboard covering it.
    // So does a copy ("Add again"), which is often saved as it is.
    LaunchedEffect(Unit) { if (!isEditing && prefill?.amount == null && copyOf == null) runCatching { amountFocus.requestFocus() } }

    // "Frequent": in a new expense or income started from nothing (not an edit, a share or a copy), what is entered again and again,
    // read from the last few months whenever the type or the ledger changes.
    val offersFrequent = !isEditing && prefill == null && copyOf == null
    val frequent by produceState(emptyList<FrequentEntry>(), offersFrequent, type, finance.revision) {
        value = if (!offersFrequent || type == TransactionType.Transfer) {
            emptyList()
        } else {
            try {
                val now = LocalDateTime.now()
                frequentEntries(controller.repository.transactionsBetween(now.minusDays(FREQUENT_DAYS), now.plusMinutes(1)), type, now)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
    // Only picks whose category can still be chosen for this type.
    val frequentShown = frequent.filter { entry ->
        finance.category(entry.categoryId)?.let { !it.archived && it.type == CategoryType.forTransaction(type) } == true
    }

    fun useFrequent(entry: FrequentEntry) {
        haptics.selection()
        categoryId = entry.categoryId
        categoryError = null
        if (entry.payee != null) {
            payee = entry.payee
            showDetails = true
        }
        if (finance.visibleActiveAccounts.any { it.id == entry.accountId }) {
            accountId = entry.accountId
            accountTouched = true
            accountError = null
        }
        // The amount it had last time, only while none is typed: one typed already is the user's.
        if (amount.isBlank()) {
            amount = minorToInputText(entry.amount, finance.currency.decimals)
            amountError = null
        }
    }
    val topOfForm = remember { BringIntoViewRequester() }
    LaunchedEffect(picturesRead) { if (picturesRead > 0) topOfForm.bringIntoView() }
    val reduced = rememberReducedMotion()
    val existingPlan = remember(
        isEditing, liveMatch, matchSourcePrefill, draftPicture, finance.visibleActiveAccounts, finance.money, is24Hour,
    ) {
        val match = liveMatch?.takeIf { !isEditing } ?: return@remember null
        val source = matchSourcePrefill ?: return@remember null
        ExistingEntryMatch.planUpdate(
            existing = match,
            prefill = source,
            hasPicture = draftPicture != null && pictureStore != null,
            activeAccounts = finance.visibleActiveAccounts,
            money = finance.money,
            now = LocalDateTime.now(),
            is24Hour = is24Hour,
        ).takeIf { it.hasAction }
    }

    EditorSheet(
        title = "${if (isEditing) "Edit" else "New"} $noun",
        saveLabel = if (isEditing) "Save changes" else "Save $noun",
        onSave = ::save,
        saving = saving,
        errorText = formError,
        saveColors = ButtonDefaults.buttonColors(containerColor = role.color, contentColor = role.onColor),
    ) {
        // The form's notices sit at its top: a share's, or - in its place - what a picture attached here was read to say,
        // brought into view as it comes, with the top of the form it filled in.
        Column(Modifier.bringIntoViewRequester(topOfForm)) {
            val updating = updatingExisting
            if (updating != null) {
                val attachingNow = draftPicture != null && pictureStore != null
                val replacingNow = attachingNow && updating.existing.picture != null
                val keptLabel = when {
                    updating.existing.type == TransactionType.Transfer && updating.existing.recurringId != null -> "Keeping its recurring link."
                    updating.existing.type == TransactionType.Transfer -> "Updating the existing transfer."
                    updating.existing.recurringId != null -> "Keeping its category and recurring link."
                    else -> "Keeping its category and tags."
                }
                val updateNotices = buildList {
                    if (replacingNow) {
                        add(
                            ShareNotice(
                                if (updating.isSplit) {
                                    "This split payment already has a receipt attached. Saving will replace it on all parts."
                                } else {
                                    "This entry already has a receipt attached. Saving will replace it."
                                },
                                attention = true,
                            ),
                        )
                    }
                    for (change in updating.changes) add(ShareNotice(change))
                    if (attachingNow && !replacingNow) {
                        add(ShareNotice("The shared receipt is attached below."))
                    }
                }
                SharedDraftNotice(
                    notices = updateNotices,
                    Modifier.politeLiveRegion(),
                    readText = matchSourcePrefill?.readText,
                    title = when {
                        replacingNow -> "Replacing receipt on existing entry"
                        attachingNow -> "Attaching receipt to existing entry"
                        else -> "Updating existing entry"
                    },
                    body = "$keptLabel Check the details, then tap Save changes.",
                    icon = if (attachingNow) Icons.Outlined.AttachFile else Icons.Outlined.Edit,
                    actionLabel = "Save as new instead",
                    onAction = ::switchBackToNew,
                )
                Spacer(Modifier.height(AppSpacing.lg))
            } else {
                existingPlan?.let { plan ->
                    ExistingEntryActionCard(
                        plan = plan,
                        money = finance.money,
                        now = LocalDateTime.now(),
                        is24Hour = is24Hour,
                        saving = saving,
                        onQuickAttach = { attachToExistingNow(plan, pictureOnly = false) },
                        onAttachPictureOnly = { attachToExistingNow(plan, pictureOnly = true) },
                        onReviewExisting = { reviewExisting(plan) },
                        modifier = Modifier.politeLiveRegion(),
                    )
                    Spacer(Modifier.height(AppSpacing.md))
                }
                prefill?.let {
                    RevealVisibility(!pictureNoteShown) {
                        Column {
                            SharedDraftNotice(it.notices, fromPicture = it.fromPicture, readText = it.readText)
                            Spacer(Modifier.height(AppSpacing.lg))
                        }
                    }
                }
                pictureNote?.let { note ->
                    RevealVisibility(pictureNoteShown) {
                        Column {
                            SharedDraftNotice(
                                note.notices,
                                Modifier.politeLiveRegion(),
                                readText = note.readText,
                                title = note.title,
                                body = note.body,
                                icon = Icons.Outlined.Image,
                            )
                            Spacer(Modifier.height(AppSpacing.lg))
                        }
                    }
                }
            }
            if (isFinanced) {
                FinancedNoticeCard()
                Spacer(Modifier.height(AppSpacing.md))
                TransactionTypeTag(type)
            } else {
                TransactionTypeSelector(
                    type = if (typeChosen) type else null,
                    onSelect = {
                        typeChosen = true
                        typeTouched = true
                        typeError = null
                        setType(it)
                    },
                )
                FieldError(typeError)
            }
        }
        RevealVisibility(visible = typeChosen && !isTransfer && frequentShown.isNotEmpty()) {
            Column {
                Spacer(Modifier.height(AppSpacing.lg))
                FrequentEntriesRow(frequentShown, onPick = ::useFrequent)
            }
        }
        Spacer(Modifier.height(AppSpacing.xxl))
        val lockedAmount = activeExisting?.takeIf { isFinanced }?.amount
        if (lockedAmount != null) {
            LockedFinancedAmount(
                type = type,
                amount = lockedAmount,
                money = finance.money,
            )
        } else {
            HeroAmountField(
                value = amount,
                onValueChange = {
                    amount = it
                    amountError = null
                },
                currency = finance.currency,
                accent = role,
                errorText = amountError,
                modifier = Modifier.focusRequester(amountFocus),
            )
        }
        Spacer(Modifier.height(AppSpacing.xxl))
        // What changes with the type fades in place rather than snapping.
        AnimatedContent(
            targetState = isTransfer,
            transitionSpec = {
                if (reduced) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else {
                    fadeIn(tween(AppMotion.SHORT_MS, delayMillis = 60, easing = AppMotion.enter)) togetherWith
                        fadeOut(tween(90))
                }
            },
            modifier = Modifier.animateContentSize(AppMotion.spatial()),
            label = "type_fields",
        ) { transfer ->
            Column {
                if (transfer) {
                    AccountSelector(
                        label = "From",
                        accounts = accounts,
                        selected = accountId,
                        onSelect = {
                            accountId = it
                            accountTouched = true
                            if (toAccountId == it) toAccountId = null
                            accountError = null
                        },
                    )
                    Spacer(Modifier.height(AppSpacing.lg))
                    AccountSelector(
                        label = "To",
                        accounts = accounts,
                        selected = toAccountId,
                        exclude = accountId,
                        onSelect = {
                            toAccountId = it
                            accountError = null
                        },
                        errorText = accountError,
                    )
                } else {
                    TransactionCategoryField(
                        categories = categories,
                        selected = categoryId,
                        onSelect = {
                            categoryId = it
                            categoryError = null
                        },
                        onCreate = ::newCategory,
                        errorText = categoryError,
                    )
                    Spacer(Modifier.height(AppSpacing.lg))
                    if (isFinanced) {
                        LockedAccountField(account = chosenAccount)
                    } else if (accounts.isEmpty()) {
                        Text(
                            "Add an account in Wallet first.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    } else {
                        AccountSelector(
                            label = if (type == TransactionType.Income) "Into" else "Paid from",
                            accounts = accounts,
                            selected = accountId,
                            onSelect = {
                                accountId = it
                                accountTouched = true
                                accountError = null
                            },
                            errorText = accountError,
                        )
                        // A card has a limit: say so, before the expense is saved, when this one would go past it.
                        overLimitBy?.let { over ->
                            Spacer(Modifier.height(AppSpacing.sm))
                            Text(
                                "This puts ${chosenAccount?.name.orEmpty()} ${finance.money.format(over)} over its " +
                                    "${finance.money.format(chosenAccount?.creditLimit ?: 0, trimZeroFraction = true)} limit.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        // Paid to one of the user's cards: say what that does to the card, and offer to record it as its bill.
                        billCard?.let { card ->
                            Spacer(Modifier.height(AppSpacing.md))
                            CardBillSuggestion(card = card, onRecord = { recordAsBillPayment(card) })
                        }
                    }
                    // Who it was spent on: only an expense has someone, so the field comes and goes with the type.
                    if (isFinanced || accounts.isNotEmpty()) {
                        RevealVisibility(visible = type == TransactionType.Expense) {
                            Column {
                                Spacer(Modifier.height(AppSpacing.lg))
                                PersonSelector(
                                    people = finance.people.filter { !it.archived || it.id == personId },
                                    selected = personId,
                                    onSelect = { personId = it },
                                    onCreate = ::newPerson,
                                )
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(AppSpacing.lg))
        PickerFieldRow(
            first = PickerField("Date", if (dateUnset) "Choose" else shortDate(occurredAt)) { pickingDate = true },
            second = PickerField("Time", timeLabel(occurredAt, is24Hour), Icons.Outlined.Schedule) { pickingTime = true },
        )
        FieldError(dateError)
        Spacer(Modifier.height(AppSpacing.lg))
        // A part of a split payment or an EMI-financed purchase is not a standalone repeating payment.
        if (!isSplitPart && !isFinanced) RepeatField(repeat = repeat, onChange = { repeat = it }, from = occurredAt, ruleId = activeExisting?.recurringId)
        // Tags label expenses and income; a transfer only moves money between the user's own accounts, so it has no field for them.
        RevealVisibility(visible = !isTransfer) {
            Column {
                Spacer(Modifier.height(AppSpacing.lg))
                TagsField(tagIds = tagIds, onChange = { tagIds = it })
            }
        }
        // Splitting shares one expense or income between categories; transfers and EMI-financed purchases cannot be split here.
        RevealVisibility(visible = !isTransfer && typeChosen && !isFinanced) {
            Column {
                Spacer(Modifier.height(AppSpacing.lg))
                SplitField(parts = splitRows.size.takeIf { isSplitPart && it >= 2 }, onClick = ::openSplit)
            }
        }
        // A new expense can smoothly transition into the bulk-purchase EMI sheet pre-filled with what has been typed so far.
        RevealVisibility(visible = !isEditing && typeChosen && type == TransactionType.Expense && onPayInEmis != null) {
            Column {
                Spacer(Modifier.height(AppSpacing.lg))
                TonalPickerField(
                    label = "EMI",
                    value = "Pay in EMIs",
                    icon = Icons.Outlined.Payments,
                    onClick = {
                        haptics.selection()
                        val parsedAmount = parseMinorUnits(amount, finance.currency.decimals)?.takeIf { it > 0L }
                        val picEdit = draftPicture?.let {
                            pictureHandedOff = true
                            PictureEdit.Attach(it)
                        } ?: PictureEdit.Unchanged
                        onPayInEmis?.invoke(
                            PurchaseEmiSeed(
                                fundingAccountId = accountId,
                                amount = parsedAmount,
                                categoryId = categoryId,
                                payee = payee.trim().ifEmpty { null },
                                note = note.trim().ifEmpty { null },
                                occurredAt = if (dateUnset) null else occurredAt,
                                personId = personId,
                                tagIds = tagIds,
                                pictureEdit = picEdit,
                            ),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        Spacer(Modifier.height(AppSpacing.md))
        if (!showDetails) {
            TextButton(onClick = { showDetails = true }) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Spacer(Modifier.size(AppSpacing.sm))
                Text(if (isTransfer) "Add a note" else "Add payee or note")
            }
        } else {
            if (!isTransfer) {
                OutlinedTextField(
                    value = payee,
                    onValueChange = { payee = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(if (type == TransactionType.Income) "Received from" else "Paid to") },
                    placeholder = { Text(if (type == TransactionType.Income) "e.g. Employer" else "e.g. Store or merchant") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                    colors = typedFieldColors(),
                    shape = TonalFieldShape,
                )
                Spacer(Modifier.height(AppSpacing.sm))
            }
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Note") },
                minLines = 1,
                maxLines = 4,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                colors = typedFieldColors(),
                shape = TonalFieldShape,
            )
        }
        // Where pictures can be kept (the sample data keeps its own): a bill, a receipt or a payment screenshot, read to fill in.
        if (pictureStore != null) {
            Spacer(Modifier.height(AppSpacing.lg))
            TransactionPictureField(
                picture = shownPicture,
                input = rememberPictureInput(
                    pictureStore,
                    onPicked = ::readPicture,
                    onProblem = { pictureProblem = it },
                ),
                onView = { viewingPicture = true },
                onRemove = {
                    pictureStore.discard(draftPicture)
                    draftPicture = null
                    keptPicture = null
                    pictureNoteShown = false
                    pictureProblem = null
                },
                errorText = pictureProblem,
                onReadAgain = ::readPictureAgain,
            )
        }
    }

    if (viewingPicture) {
        shownPicture?.let { PictureViewer(it, onDismiss = { viewingPicture = false }) }
    }
    if (pickingDate) {
        DatePickerDialogFor(
            initial = occurredAt.toLocalDate(),
            onPicked = { date ->
                pickingDate = false
                occurredAt = LocalDateTime.of(date, occurredAt.toLocalTime())
                dateUnset = false
                dateTouched = true
                dateError = null
            },
            onDismiss = { pickingDate = false },
        )
    }
    if (pickingTime) {
        TimePickerDialogFor(
            initial = occurredAt,
            onPicked = { hour, minute ->
                pickingTime = false
                occurredAt = occurredAt.withHour(hour).withMinute(minute)
                dateTouched = true
            },
            onDismiss = { pickingTime = false },
        )
    }
}

/** [balance] of [accountId] as it was before [existing] (the transaction being edited, if any) happened. */
private fun balanceWithout(existing: FinanceTransaction?, accountId: Long, balance: Long): Long {
    if (existing == null) return balance
    val effect = when {
        existing.accountId == accountId -> if (existing.type == TransactionType.Income) existing.amount else -existing.amount
        existing.toAccountId == accountId -> existing.amount
        else -> 0L
    }
    return balance - effect
}

/** What reading a picture again came to: the text read off it (null when none was), and what it says as a payment. */
private class PictureReading(val text: String?, val found: SharedTransactionPrefill?)

/** Snapshot of the new-transaction draft taken before switching the sheet to update a matched existing entry. */
private class NewDraftSnapshot(
    val type: TransactionType,
    val typeChosen: Boolean,
    val amount: String,
    val payee: String,
    val note: String,
    val categoryId: Long?,
    val personId: Long?,
    val accountId: Long?,
    val toAccountId: Long?,
    val occurredAt: LocalDateTime,
    val dateUnset: Boolean,
    val repeat: RepeatPlan?,
    val tagIds: Set<Long>,
    val showDetails: Boolean,
)

/**
 * Said under the account of an expense that looks like a credit card's bill being paid: recorded as an expense, the card
 * keeps showing the bill as owed and the money counts as spent twice. One tap makes it a transfer onto the card instead.
 */
@Composable
private fun CardBillSuggestion(card: Account, onRecord: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .clip(AppRadius.rLg)
            .background(scheme.secondaryContainer)
            .padding(start = AppSpacing.lg, top = AppSpacing.md, end = AppSpacing.sm, bottom = AppSpacing.xs)
            .politeLiveRegion(),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Icon(Icons.Outlined.CreditCard, contentDescription = null, tint = scheme.onSecondaryContainer, modifier = Modifier.padding(top = 2.dp).size(20.dp))
            Spacer(Modifier.size(AppSpacing.md))
            Text(
                "Paying your ${card.name} bill? Record it as a payment to the card: what's owed on it goes down, and the money " +
                    "isn't counted as spending twice - it was counted when you spent it on the card.",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSecondaryContainer,
                modifier = Modifier.padding(end = AppSpacing.sm),
            )
        }
        TextButton(onClick = onRecord, modifier = Modifier.align(Alignment.End)) { Text("Record as card payment") }
    }
}

/** Calm banner shown when editing an expense that is financed by an EMI plan. */
@Composable
private fun FinancedNoticeCard() {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AppRadius.rLg)
            .background(scheme.secondaryContainer)
            .padding(AppSpacing.lg)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            Icons.Outlined.Payments,
            contentDescription = null,
            tint = scheme.onSecondaryContainer,
            modifier = Modifier.padding(top = AppSpacing.xxs).size(AppIconSizes.md),
        )
        Spacer(Modifier.width(AppSpacing.md))
        Text(
            "This purchase is on an EMI plan — edit its notes, tags, category, or receipt here, or manage EMIs on the EMI page.",
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSecondaryContainer,
        )
    }
}

/** Non-editable amount header for an EMI-financed purchase whose principal is tracked by its sub-loan. */
@Composable
private fun LockedFinancedAmount(
    type: TransactionType,
    amount: Long,
    money: com.example.normpix.finance.domain.MoneyFormatter,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AppSpacing.lg, vertical = AppSpacing.md)
            .semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "Amount · locked on EMI",
            style = MaterialTheme.typography.labelLarge,
            color = scheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(AppSpacing.xs))
        HeroTransactionAmount(type = type, amount = amount, money = money)
    }
}

/** Non-editable account row shown while editing an EMI-financed purchase. */
@Composable
private fun LockedAccountField(account: Account?) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(TonalFieldShape)
            .background(scheme.surfaceContainerHighest)
            .padding(horizontal = AppSpacing.md, vertical = AppSpacing.sm)
            .semantics(mergeDescendants = true) {},
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (account != null) {
                AccountBadge(account, size = AppSpacing.x4l)
            } else {
                IconBadge(Icons.Outlined.CreditCard)
            }
            Spacer(Modifier.width(AppSpacing.md))
            Column(Modifier.weight(1f)) {
                Text("Paid from", style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant, maxLines = 1)
                Text(
                    account?.name ?: "Unknown account",
                    style = MaterialTheme.typography.titleMedium,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "Locked while on an EMI plan",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
