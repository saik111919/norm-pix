package com.example.normpix.finance.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.EventRepeat
import androidx.compose.material.icons.outlined.NotificationAdd
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material.icons.outlined.ViewWeek
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.ButtonDefaults
import com.example.normpix.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.normpix.finance.domain.Category
import com.example.normpix.finance.domain.CategoryType
import com.example.normpix.finance.domain.FinanceValidationException
import com.example.normpix.finance.domain.Person
import com.example.normpix.finance.domain.RecurrenceFrequency
import com.example.normpix.finance.domain.RecurringRule
import com.example.normpix.finance.domain.RepeatEnd
import com.example.normpix.finance.domain.RepeatSuggestion
import com.example.normpix.finance.domain.TransactionType
import com.example.normpix.finance.domain.dueOccurrences
import com.example.normpix.finance.domain.firstOccurrenceAfter
import com.example.normpix.finance.domain.minorToInputText
import com.example.normpix.finance.domain.notBefore
import com.example.normpix.finance.domain.parseMinorUnits
import com.example.normpix.finance.domain.recurrenceStep
import com.example.normpix.finance.domain.resolve
import com.example.normpix.finance.domain.startOnOrAfter
import com.example.normpix.finance.domain.startOfDay
import com.example.normpix.finance.domain.upcomingOccurrences
import com.example.normpix.ui.components.AppLoadingState
import com.example.normpix.ui.components.DiscardChangesGuard
import com.example.normpix.ui.components.EditorSheet
import com.example.normpix.ui.components.LocalAppScope
import com.example.normpix.ui.components.LocalOverlays
import com.example.normpix.ui.components.LocalSnackbars
import com.example.normpix.ui.components.ProvideArtworkSeed
import com.example.normpix.ui.components.RevealVisibility
import com.example.normpix.ui.components.SnackbarKind
import com.example.normpix.ui.components.rememberAppHaptics
import com.example.normpix.ui.theme.AppIconSizes
import com.example.normpix.ui.theme.AppMotion
import com.example.normpix.ui.theme.AppRadius
import com.example.normpix.ui.theme.AppSpacing
import com.example.normpix.ui.theme.rememberReducedMotion
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal const val MAX_INTERVAL = 99

/**
 * A transaction that repeats: what it is (same fields as a transaction) and when it happens.
 * Occurrences are recorded on this device when they come due.
 *
 * The transaction editor's layout and controls (see [TransactionEditorSheet]), shown as a bottom
 * sheet: type, amount, category and account first, then the schedule. Calls [onDone] with true once
 * saved or deleted, or null when closed without saving. A new one can start from a [suggestion] - a payee that looks like it
 * repeats (see `suggestRepeats`) - with what the payments so far say already filled in; nothing is saved until the user saves.
 */
@Composable
fun RecurringEditorSheet(
    existingId: Long?,
    onDone: (Boolean?) -> Unit,
    onRemind: ((RecurringRule) -> Unit)? = null,
    suggestion: RepeatSuggestion? = null,
) {
    if (existingId == null) {
        RecurringEditor(existing = null, onDone = onDone, onRemind = null, suggestion = suggestion)
        return
    }
    val controller = LocalFinance.current
    val loaded by produceState<AsyncValue<RecurringRule?>>(AsyncValue.Loading, existingId) {
        value = try {
            AsyncValue.Data(controller.repository.recurringRule(existingId))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AsyncValue.Failure(e)
        }
    }
    when (val state = loaded) {
        is AsyncValue.Data -> {
            val rule = state.value
            if (rule == null) LaunchedEffect(Unit) { onDone(null) } else RecurringEditor(existing = rule, onDone = onDone, onRemind = onRemind)
        }
        else -> AppLoadingState(Modifier.fillMaxWidth().height(280.dp))
    }
}

@Composable
private fun RecurringEditor(
    existing: RecurringRule?,
    onDone: (Boolean?) -> Unit,
    onRemind: ((RecurringRule) -> Unit)?,
    suggestion: RepeatSuggestion? = null,
) {
    val controller = LocalFinance.current
    val finance = rememberFinanceState()
    val overlays = LocalOverlays.current
    val snackbars = LocalSnackbars.current
    val haptics = rememberAppHaptics()
    val scope = rememberCoroutineScope()
    val appScope = LocalAppScope.current
    val reminderLauncher = LocalReminderLauncher.current
    val isEditing = existing != null

    var type by remember { mutableStateOf(existing?.type ?: TransactionType.Expense) }
    var amount by remember {
        mutableStateOf((existing?.amount ?: suggestion?.amount)?.let { minorToInputText(it, finance.currency.decimals) }.orEmpty())
    }
    var payee by remember { mutableStateOf(existing?.payee ?: suggestion?.payee.orEmpty()) }
    var note by remember { mutableStateOf(existing?.note.orEmpty()) }
    var categoryId by remember { mutableStateOf(existing?.categoryId ?: suggestion?.categoryId) }
    var accountId by remember { mutableStateOf(existing?.accountId ?: suggestion?.accountId ?: finance.defaultAccount?.id) }
    var toAccountId by remember { mutableStateOf(existing?.toAccountId) }
    // Who the expenses it records are spent on; only an expense has someone.
    var personId by remember { mutableStateOf(existing?.personId) }
    var frequency by remember { mutableStateOf(existing?.frequency ?: suggestion?.frequency ?: RecurrenceFrequency.Monthly) }
    var interval by remember { mutableIntStateOf(existing?.interval ?: 1) }
    // A suggestion starts on the day the next payment is expected (or the next one after it, when that has gone by).
    var start by remember {
        mutableStateOf(existing?.startDate ?: suggestion?.startOnOrAfter(LocalDate.now())?.atStartOfDay() ?: startOfDay(LocalDateTime.now()))
    }
    // How it stops. A rule keeps only the day of its last payment, so a saved one reads back as "On a date" (the form then says
    // how many payments that is); "After 12 payments" is worked out into that day when the rule is saved.
    var ends by remember { mutableStateOf(RepeatEnd.of(existing?.endDate)) }
    var active by remember { mutableStateOf(existing?.active ?: true) }
    var saving by remember { mutableStateOf(false) }
    var pickingStart by remember { mutableStateOf(false) }

    var amountError by remember { mutableStateOf<String?>(null) }
    val amountFocus = remember { FocusRequester() }
    var categoryError by remember { mutableStateOf<String?>(null) }
    var accountError by remember { mutableStateOf<String?>(null) }
    var formError by remember { mutableStateOf<String?>(null) }

    val isTransfer = type == TransactionType.Transfer
    val role = type.role()

    fun snapshot() = listOf(type, amount, payee, note, categoryId, accountId, toAccountId, frequency, interval, start, ends, active, personId)
        .joinToString("|")
    val initialSnapshot = remember { snapshot() }
    val dirty = snapshot() != initialSnapshot

    DiscardChangesGuard(dirty = dirty, saving = saving, isEditing = isEditing, keptMessage = "The recurring payment stays as it was.")

    fun setType(next: TransactionType) {
        type = next
        categoryError = null
        accountError = null
        if (next != TransactionType.Expense) personId = null
        if (next == TransactionType.Transfer) {
            categoryId = null
            if (toAccountId == null || toAccountId == accountId) toAccountId = finance.visibleActiveAccounts.firstOrNull { it.id != accountId }?.id
        } else {
            toAccountId = null
            if (finance.category(categoryId)?.type != CategoryType.forTransaction(next)) categoryId = null
        }
    }

    /**
     * The rule as currently entered, with the next date it would record.
     *
     * New rules start at their start date (so a start in the past records
     * those payments on save - the form says so first). Edits never
     * back-fill: if the schedule changed, or the rule was paused or ended,
     * the next date moves to the first occurrence after now.
     */
    fun draft(amountMinor: Long = 1): RecurringRule {
        val now = LocalDateTime.now()
        val isLoanEmiTransfer = isTransfer && finance.account(toAccountId)?.isLoan == true
        val base = RecurringRule(
            id = existing?.id,
            type = type,
            amount = amountMinor,
            accountId = accountId ?: 0,
            toAccountId = if (isTransfer) toAccountId else null,
            categoryId = if (isTransfer) null else categoryId,
            payee = if (isTransfer && !isLoanEmiTransfer) null else payee,
            note = note,
            frequency = frequency,
            interval = interval,
            startDate = start,
            endDate = ends.resolve(start, recurrenceStep(start, frequency, interval)),
            nextDate = start,
            active = active,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            personId = if (type == TransactionType.Expense) personId else null,
        )
        if (existing == null) return base
        val scheduleChanged = existing.frequency != frequency || existing.interval != interval || existing.startDate != start
        val stale = existing.nextDate.isBefore(now) || !existing.active
        return base.copy(nextDate = if (scheduleChanged || stale) firstOccurrenceAfter(base, now) else existing.nextDate)
    }

    fun save() {
        val parsed = parseMinorUnits(amount, finance.currency.decimals)
        formError = null
        amountError = if (parsed == null || parsed <= 0) "Enter an amount greater than zero" else null
        categoryError = if (!isTransfer && categoryId == null) "Choose a category" else null
        accountError = when {
            accountId == null -> "Choose an account"
            isTransfer && toAccountId == null -> "Choose where the money goes"
            isTransfer && toAccountId == accountId -> "Choose two different accounts"
            else -> null
        }
        // The amount is the one thing typed: a missing one takes the cursor (and the keyboard) back to it.
        if (amountError != null) runCatching { amountFocus.requestFocus() }
        if (amountError != null || categoryError != null || accountError != null || parsed == null) return
        // No shortcut for "nothing changed" here, unlike the transaction form: saving a rule again writes it the way the rule needs
        // (a last day stored as midnight takes the payment's time of day), so a save with no edits is still a change.
        saving = true
        scope.launch {
            try {
                val saved = controller.saveRecurringRule(draft(parsed))
                haptics.success()
                snackbars.show(if (isEditing) "Recurring payment updated" else "Recurring payment saved")
                // Its reminder follows it: a new payment gets one at once, an edited one's is edited, a paused or ended one's goes.
                reminderLauncher?.follow(saved, existing)
                onDone(true)
            } catch (e: FinanceValidationException) {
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

    fun delete() {
        scope.launch {
            val confirmed = overlays.confirm(
                title = "Delete this recurring payment?",
                message = "Future payments won't be recorded. Payments already recorded stay in your history.",
                confirmLabel = "Delete",
                destructive = true,
                icon = Icons.Outlined.DeleteOutline,
            )
            if (!confirmed) return@launch
            val undo = controller.undoable {
                deleteRecurringRule(existing!!.id!!)
                emptyList()
            }
            // The app's scope, not this sheet's: the Undo has to work after the sheet has closed. Its reminders go once the Undo
            // is let go - taken back, the payment keeps them.
            val ruleId = existing!!.id!!
            snackbars.offerUndo("Recurring payment deleted", controller, undo, appScope, onSettled = { reminderLauncher?.forget(ruleId) })
            onDone(true)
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

    val accounts = finance.accounts.filter {
        (!it.archived && !it.isSubLoan) || it.id == accountId || it.id == toAccountId
    }
    val categories = finance.categories.filter { it.type == CategoryType.forTransaction(type) && (!it.archived || it.id == categoryId) }
    // The sheet wears the colour of the category chosen; with none (or a transfer), of the account's card; else the app's own.
    ProvideArtworkSeed(artworkSeedOf(finance.category(categoryId), null, accountArtworkSeed(accountId)))
    val now = LocalDateTime.now()
    val preview = draft()
    val upcoming = if (active) upcomingOccurrences(preview, 3) else emptyList()
    val backfill = if (!isEditing && active) dueOccurrences(preview, now).dates.size else 0
    LaunchedEffect(Unit) { if (!isEditing) runCatching { amountFocus.requestFocus() } }
    val reduced = rememberReducedMotion()
    val frequencies = remember { RecurrenceFrequency.entries.map { ChoiceOption(it, it.label, it.icon) } }
    val step = remember(start, frequency, interval) { recurrenceStep(start, frequency, interval) }

    EditorSheet(
        // Named by its type as the transaction form is ("New expense"), and changing with it.
        title = "${if (isEditing) "Edit" else "New"} recurring ${type.label.lowercase()}",
        saveLabel = if (isEditing) "Save changes" else "Save recurring ${type.label.lowercase()}",
        onSave = ::save,
        saving = saving,
        errorText = formError,
        saveColors = ButtonDefaults.buttonColors(containerColor = role.color, contentColor = role.onColor),
        actions = {
            if (isEditing) {
                // A reminder about this payment: attached to it, due when it next is, repeating the way it does.
                if (onRemind != null) {
                    com.example.normpix.ui.components.FloatingActionIconButton(
                        icon = Icons.Outlined.NotificationAdd,
                        contentDescription = "Remind me about this payment",
                        onClick = { onRemind(existing) },
                    )
                }
                com.example.normpix.ui.components.FloatingActionIconButton(
                    icon = Icons.Outlined.DeleteOutline,
                    contentDescription = "Delete",
                    onClick = ::delete,
                )
            }
        },
    ) {
        TransactionTypeSelector(type = type, onSelect = ::setType)
        Spacer(Modifier.height(AppSpacing.xxl))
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
                    if (accounts.isEmpty()) {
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
                                accountError = null
                            },
                            errorText = accountError,
                        )
                    }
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
                    Spacer(Modifier.height(AppSpacing.lg))
                    OutlinedTextField(
                        value = payee,
                        onValueChange = { payee = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(if (type == TransactionType.Income) "Received from" else "Paid to") },
                        placeholder = { Text(if (type == TransactionType.Income) "e.g. Employer" else "e.g. Landlord, Netflix") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                        colors = typedFieldColors(),
                        shape = TonalFieldShape,
                    )
                }
            }
        }
        Spacer(Modifier.height(AppSpacing.xxl))
        Text("Repeats", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(AppSpacing.md))
        ConnectedChoiceRow(frequencies, selected = frequency, onSelect = { frequency = it })
        Spacer(Modifier.height(AppSpacing.md))
        IntervalStepper(
            interval = interval,
            unit = frequency.unit(interval),
            max = MAX_INTERVAL,
            onChanged = {
                haptics.selection()
                interval = it
            },
        )
        Spacer(Modifier.height(AppSpacing.lg))
        PickerFieldRow(PickerField(if (isEditing) "Schedule starts" else "First payment", shortDate(start)) { pickingStart = true })
        Spacer(Modifier.height(AppSpacing.lg))
        RepeatEndField(ends = ends, onChange = { ends = it }, start = start, next = step, noun = PaymentNoun)
        Spacer(Modifier.height(AppSpacing.sm))
        if (isEditing) {
            SwitchRow(
                title = "Active",
                subtitle = "Paused payments aren't recorded and don't remind you. Missed ones are skipped when you resume.",
                checked = active,
                onChange = {
                    haptics.selection()
                    active = it
                },
            )
        }
        Spacer(Modifier.height(AppSpacing.lg))
        SchedulePreview(upcoming = upcoming, active = active, backfill = backfill, since = start, isEditing = isEditing)
        Spacer(Modifier.height(AppSpacing.lg))
        OutlinedTextField(
            value = note,
            onValueChange = { note = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Note") },
            minLines = 1,
            maxLines = 3,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            colors = typedFieldColors(),
            shape = TonalFieldShape,
        )
    }

    if (pickingStart) {
        DatePickerDialogFor(
            initial = start.toLocalDate(),
            onPicked = { date ->
                pickingStart = false
                // Preserve the time of day (e.g. 09:00 for auto-EMI rules) instead of resetting it to midnight.
                start = LocalDateTime.of(date, start.toLocalTime())
                // An end can't come before the first payment.
                ends = ends.notBefore(date)
            },
            onDismiss = { pickingStart = false },
        )
    }
}

/** Icon for a repeat frequency in the connected choice row. */
internal val RecurrenceFrequency.icon: ImageVector
    get() = when (this) {
        RecurrenceFrequency.Daily -> Icons.Outlined.Today
        RecurrenceFrequency.Weekly -> Icons.Outlined.ViewWeek
        RecurrenceFrequency.Monthly -> Icons.Outlined.CalendarMonth
        RecurrenceFrequency.Yearly -> Icons.Outlined.Event
    }

/** "Every [-] 2 [+] months". */
@Composable
internal fun IntervalStepper(interval: Int, unit: String, max: Int, onChanged: (Int) -> Unit) {
    val text = MaterialTheme.typography
    Row(
        Modifier.semantics(mergeDescendants = true) { contentDescription = "Every $interval $unit" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Every", style = text.bodyLarge, modifier = Modifier.clearAndSetSemantics {})
        Spacer(Modifier.width(AppSpacing.sm))
        OutlinedIconButton(onClick = { onChanged(interval - 1) }, enabled = interval > 1) {
            Icon(Icons.Rounded.Remove, contentDescription = "Less often")
        }
        Text(
            "$interval",
            modifier = Modifier.width(40.dp).clearAndSetSemantics {},
            textAlign = TextAlign.Center,
            style = text.titleMedium.copy(fontFeatureSettings = TABULAR_FIGURES),
        )
        OutlinedIconButton(onClick = { onChanged(interval + 1) }, enabled = interval < max) {
            Icon(Icons.Rounded.Add, contentDescription = "More apart")
        }
        Spacer(Modifier.width(AppSpacing.sm))
        Text(unit, style = text.bodyLarge, modifier = Modifier.clearAndSetSemantics {})
    }
}

/** What will happen when the rule is saved: the next few dates, and any past payments a new rule will record right away. */
@Composable
private fun SchedulePreview(upcoming: List<LocalDateTime>, active: Boolean, backfill: Int, since: LocalDateTime, isEditing: Boolean) {
    val text = MaterialTheme.typography
    val scheme = MaterialTheme.colorScheme
    val lines = buildList {
        add(
            when {
                !active -> "Paused. Nothing will be recorded until you turn it back on."
                upcoming.isEmpty() -> "No payments left before the end date."
                else -> "Next: ${upcoming.joinToString(" · ") { shortDate(it) }}"
            },
        )
        if (backfill > 0) {
            add(
                if (backfill == 1) {
                    "The payment on ${shortDate(since)} is already due and will be recorded when you save."
                } else {
                    "$backfill payments since ${shortDate(since)} are already due and will be recorded when you save."
                },
            )
        }
        if (isEditing) add("Changes apply to future payments. Ones already recorded stay as they are.")
    }
    Surface(
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        color = scheme.surfaceContainerHigh,
        shape = RoundedCornerShape(AppRadius.lg),
    ) {
        Row(Modifier.padding(AppSpacing.lg), verticalAlignment = Alignment.Top) {
            Icon(Icons.Outlined.EventRepeat, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(AppIconSizes.md))
            Spacer(Modifier.width(AppSpacing.md))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                lines.forEachIndexed { i, line ->
                    Text(
                        line,
                        style = if (i == 0) text.bodyLarge else text.bodyMedium,
                        color = if (i == 0) scheme.onSurface else scheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
