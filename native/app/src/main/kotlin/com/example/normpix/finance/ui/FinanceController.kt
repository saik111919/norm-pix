package com.example.normpix.finance.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.example.normpix.banks.BankCatalog
import com.example.normpix.finance.data.FinanceRepository
import com.example.normpix.finance.data.FinanceSnapshot
import com.example.normpix.finance.data.ForecloseLoanRequest
import com.example.normpix.finance.data.LedgerCheckResult
import com.example.normpix.finance.data.PurchaseEmiRequest
import com.example.normpix.finance.data.PurchaseEmiResult
import com.example.normpix.finance.data.TransactionPictures
import com.example.normpix.finance.domain.Account
import com.example.normpix.finance.domain.CardBillExpense
import com.example.normpix.finance.domain.Category
import com.example.normpix.finance.domain.CategoryType
import com.example.normpix.finance.domain.CurrencySpec
import com.example.normpix.finance.domain.CustomBank
import com.example.normpix.finance.domain.FinanceTransaction
import com.example.normpix.finance.domain.LoanEmi
import com.example.normpix.finance.domain.MoneyFormatter
import com.example.normpix.finance.domain.MonthKey
import com.example.normpix.finance.domain.Person
import com.example.normpix.finance.domain.RecurringRule
import com.example.normpix.finance.domain.RepeatSchedule
import com.example.normpix.finance.domain.SavingsGoal
import com.example.normpix.finance.domain.DebtEntry
import com.example.normpix.finance.share.ImportContext
import com.example.normpix.finance.domain.SelfTransferPair
import com.example.normpix.finance.domain.SplitPart
import com.example.normpix.finance.domain.Tag
import com.example.normpix.finance.domain.asTransfer
import com.example.normpix.navigation.LocalAppPreferences
import com.example.normpix.settings.AppPrefsState
import com.example.normpix.settings.collectPreference
import java.io.File
import java.time.LocalDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class FinanceStatus { Loading, Ready, Failed }

/**
 * The small, always-needed reference data (accounts, categories, balances,
 * currency). Everything else - history pages, totals, budgets, charts - is
 * queried from the repository by the screen that shows it.
 */
@Immutable
data class FinanceState(
    val status: FinanceStatus = FinanceStatus.Loading,
    /** Increments after every change to finance data. */
    val revision: Int = 0,
    val accounts: List<Account> = emptyList(),
    val categories: List<Category> = emptyList(),
    val balances: Map<Long, Long> = emptyMap(),
    val currency: CurrencySpec = CurrencySpec.INR,
    val defaultAccountId: Long? = null,
    /** The banks the user added; see [catalog] for every bank. */
    val customBanks: List<CustomBank> = emptyList(),
    /** Everyone expenses can be spent on, archived ones last. */
    val people: List<Person> = emptyList(),
    /** Amounts are kept off the screen (see [MoneyFormatter.hidden]); set by [rememberFinanceState] from the user's choice. */
    val amountsHidden: Boolean = false,
    /**
     * The moment [balances] are worked out as of: the end of the day they were read on (see `settledCutoff`). What is dated
     * from it on is upcoming and not in them yet. Null before the first load.
     */
    val asOf: LocalDateTime? = null,
    /** How many transactions are dated after [asOf]'s day: entered ahead, they count from their own day. */
    val upcomingCount: Int = 0,
    /** The tags the user named, by name (what is on each transaction is read with it). */
    val tags: List<Tag> = emptyList(),
    /** The savings goals, in the order the user keeps them (what each has saved is worked out from [balances] and the goal: `goalSaved`). */
    val goals: List<SavingsGoal> = emptyList(),
    /** Every record of money lent and borrowed with the people, oldest first (see `finance/domain/Debts.kt`). */
    val debts: List<DebtEntry> = emptyList(),
) {
    /** What each person owes the user (positive) or is owed by them (negative), by person id; settled people are left out. */
    val debtBalances: Map<Long, Long> by lazy(LazyThreadSafetyMode.PUBLICATION) { com.example.normpix.finance.domain.debtBalances(debts) }

    /** The records with person [personId], newest first. */
    fun debtsWith(personId: Long): List<DebtEntry> =
        debts.filter { it.personId == personId }.sortedWith(compareByDescending<DebtEntry> { it.occurredAt }.thenByDescending { it.id ?: 0L })

    val money: MoneyFormatter = MoneyFormatter(currency, hidden = amountsHidden)

    /** Every bank accounts and cards can belong to: the built-in directory plus the user's own. */
    val catalog: BankCatalog by lazy(LazyThreadSafetyMode.PUBLICATION) { BankCatalog(customBanks) }

    private val accountsById: Map<Long, Account> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        buildMap(accounts.size) { for (a in accounts) a.id?.let { put(it, a) } }
    }

    private val categoriesById: Map<Long, Category> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        buildMap(categories.size) { for (c in categories) c.id?.let { put(it, c) } }
    }

    private val peopleById: Map<Long, Person> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        buildMap(people.size) { for (p in people) p.id?.let { put(it, p) } }
    }

    private val tagsById: Map<Long, Tag> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        buildMap(tags.size) { for (t in tags) t.id?.let { put(it, t) } }
    }

    private val goalsById: Map<Long, SavingsGoal> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        buildMap(goals.size) { for (g in goals) g.id?.let { put(it, g) } }
    }

    val activeAccounts: List<Account> by lazy(LazyThreadSafetyMode.PUBLICATION) { accounts.filter { !it.archived } }

    /** Top-level accounts shown in Wallet and pickers (excludes hidden child EMI sub-loans). */
    val visibleAccounts: List<Account> by lazy(LazyThreadSafetyMode.PUBLICATION) { accounts.filter { !it.isSubLoan } }

    /** Active top-level accounts shown in Wallet and pickers (excludes archived accounts and child EMI sub-loans). */
    val visibleActiveAccounts: List<Account> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        accounts.filter { !it.archived && !it.isSubLoan }
    }

    /** Child EMI sub-loans tied to [parentId]. */
    fun subLoansOf(parentId: Long): List<Account> = accounts.filter { it.loan?.parentAccountId == parentId }

    /** Outstanding principal across all child EMI sub-loans, as a positive minor-unit amount. */
    val activeEmiTotal: Long by lazy(LazyThreadSafetyMode.PUBLICATION) {
        var sum = 0L
        for (a in accounts) {
            if (a.isSubLoan) {
                val id = a.id ?: continue
                val b = balances[id] ?: 0L
                if (b < 0L) sum -= b
            }
        }
        sum
    }

    /** Effective balance of [cardId] including unbilled principal on its child EMI sub-loans. */
    fun effectiveCardBalance(cardId: Long): Long =
        com.example.normpix.finance.domain.effectiveCardBalance(cardId, balances, accounts)

    /** Pure ledger slice consumed by [com.example.normpix.finance.share.SharedTransactionImport.prefill]. */
    fun toImportContext(): ImportContext = ImportContext(
        activeAccounts = activeAccounts,
        categories = categories,
        catalog = catalog,
        money = money,
    )

    fun account(id: Long?): Account? = id?.let(accountsById::get)

    fun category(id: Long?): Category? = id?.let(categoriesById::get)

    /** "Food & dining › Groceries" for a sub-category; just the name for a top-level one. O(1) via [categoriesById]. */
    fun categoryPath(category: Category): String {
        val parent = category.parentId?.let(categoriesById::get) ?: return category.name
        return "${parent.name} › ${category.name}"
    }

    fun person(id: Long?): Person? = id?.let(peopleById::get)

    fun tag(id: Long?): Tag? = id?.let(tagsById::get)

    fun goal(id: Long?): SavingsGoal? = id?.let(goalsById::get)

    /** The tags of [ids] that exist, by name: what a transaction's chips show. */
    fun tagsOf(ids: Set<Long>): List<Tag> = if (ids.isEmpty()) emptyList() else tags.filter { it.id in ids }

    /** The people a new expense can be spent on. */
    val activePeople: List<Person> by lazy(LazyThreadSafetyMode.PUBLICATION) { people.filter { !it.archived } }

    fun categoriesOf(type: CategoryType, includeArchived: Boolean = false): List<Category> =
        categories.filter { it.type == type && (includeArchived || !it.archived) }

    fun balanceOf(accountId: Long): Long = balances[accountId] ?: 0

    /** Sum of every account's balance (archived accounts still hold money). What is owed counts against it. */
    val totalBalance: Long by lazy(LazyThreadSafetyMode.PUBLICATION) { balances.values.sum() }

    /** What the accounts hold: the balances above zero, added up. */
    val heldBalance: Long by lazy(LazyThreadSafetyMode.PUBLICATION) {
        var sum = 0L
        for (v in balances.values) if (v > 0) sum += v
        sum
    }

    /** What is owed - a card's bill, a loan: the balances below zero, added up, as a positive amount. */
    val owedBalance: Long by lazy(LazyThreadSafetyMode.PUBLICATION) {
        var sum = 0L
        for (v in balances.values) if (v < 0) sum -= v
        sum
    }

    /**
     * The account new transactions start with: the chosen default if it's
     * still active and not a hidden sub-loan, otherwise the first active
     * non-loan account (falling back to any visible active account).
     */
    val defaultAccount: Account?
        get() {
            val chosen = account(defaultAccountId)
            if (chosen != null && !chosen.archived && !chosen.isSubLoan) return chosen
            return visibleActiveAccounts.firstOrNull { !it.isLoan } ?: visibleActiveAccounts.firstOrNull()
        }
}

/**
 * Presentation-side entry point to the ledger. Every mutation goes through
 * here and bumps [FinanceState.revision], which makes every visible query
 * re-read from the database: one source of truth, no hand-synchronized
 * derived state.
 */
class FinanceController(
    val repository: FinanceRepository,
    /** Where pictures attached to transactions are kept; null where pictures can't be attached (tests that leave them out). */
    val pictures: TransactionPictures? = null,
) {
    private val _state = MutableStateFlow(FinanceState())
    val state: StateFlow<FinanceState> = _state.asStateFlow()

    // Keeping a picture and saving the row that names it are one step as far as the sweep is concerned, which would
    // otherwise find the file before its row and delete it.
    private val pictureLock = Mutex()

    // One [ensureLoaded] at a time, so two screens asking at once (the overlay and the app) load once, not twice.
    private val loadLock = Mutex()

    /**
     * Loads the ledger unless it is loaded already: for a screen that may be the first in the process (the quick add overlay, where
     * the main screen never ran). A ledger that failed to load is tried again. [load] itself always loads - it also catches repeating
     * payments up - so the main screen keeps calling that.
     */
    suspend fun ensureLoaded() {
        if (_state.value.status == FinanceStatus.Ready) return
        loadLock.withLock { if (_state.value.status != FinanceStatus.Ready) load() }
    }

    /** Records due recurring transactions, then loads reference data. */
    suspend fun load() {
        try {
            repository.processRecurring()
            reload(FinanceStatus.Ready)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            _state.value = _state.value.copy(status = FinanceStatus.Failed)
        }
        sweepPictures()
    }

    /** Deletes the pictures no transaction names any longer (see [TransactionPictures.sweep]). Never fails a load. */
    private suspend fun sweepPictures() {
        val store = pictures ?: return
        try {
            pictureLock.withLock { store.sweep(repository.pictureNames()) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Left for the next start.
        }
    }

    /**
     * Catches recurring transactions up (e.g. when the app resumes) - and, on a new day, works everything out again: an entry
     * dated today, entered ahead, counts from today (see [FinanceState.asOf]).
     */
    suspend fun refreshRecurring() {
        if (_state.value.status != FinanceStatus.Ready) return load()
        val newDay = _state.value.asOf != repository.settledCutoff()
        if (repository.processRecurring() > 0 || newDay) reload(FinanceStatus.Ready)
    }

    private suspend fun reload(status: FinanceStatus) {
        val ref = repository.referenceData()
        val previous = _state.value
        _state.value = previous.copy(
            status = status,
            revision = previous.revision + 1,
            accounts = ref.accounts,
            categories = ref.categories,
            balances = ref.balances,
            defaultAccountId = ref.defaultAccountId,
            customBanks = ref.customBanks,
            people = ref.people,
            currency = if (ref.currencyCode != previous.currency.code) CurrencySpec.byCode(ref.currencyCode) else previous.currency,
            asOf = ref.asOf,
            upcomingCount = ref.upcomingCount,
            tags = ref.tags,
            goals = ref.goals,
            debts = ref.debts,
        )
    }

    private suspend fun <T> mutate(op: suspend (FinanceRepository) -> T): T {
        val result = op(repository)
        reload(FinanceStatus.Ready)
        return result
    }

    // ---------------------------------------------------------------- writes

    /** Saves [t], doing to its picture what [picture] says ([t]'s own `picture` is what it has now). */
    suspend fun saveTransaction(t: FinanceTransaction, picture: PictureEdit = PictureEdit.Unchanged): FinanceTransaction =
        withPicture(t, picture) { toSave -> mutate { it.saveTransaction(toSave) } }

    /**
     * Saves [t] (with its [picture] change) so that it can be taken back for a few moments (see [undoable]).
     * Any replaced picture is kept until [settle] so Undo restores it too, and a newly kept picture is cleaned
     * up on [settle] if the save is undone.
     */
    suspend fun saveTransactionUndoably(
        t: FinanceTransaction,
        picture: PictureEdit = PictureEdit.Unchanged,
    ): FinanceUndo {
        val store = pictures
        if (store == null || picture == PictureEdit.Unchanged) {
            return undoable {
                mutate { it.saveTransaction(t) }
                emptyList()
            }
        }
        return pictureLock.withLock {
            val before = t.id?.let { repository.transactionById(it)?.picture }
            val name = (picture as? PictureEdit.Attach)?.let { store.keep(it.draft) }
            try {
                undoable {
                    mutate { it.saveTransaction(t.copy(picture = name)) }
                    listOfNotNull(before, name).distinct()
                }
            } catch (e: Throwable) {
                withContext(NonCancellable) { store.delete(name) }
                throw e
            }
        }
    }

    /**
     * Saves [t] by [save] with its picture changed as [edit] says. A new picture is kept first, so the row can name it,
     * and deleted again if the row isn't saved; the picture it replaces or loses is deleted only once the row is saved.
     */
    private suspend fun withPicture(
        t: FinanceTransaction,
        edit: PictureEdit,
        save: suspend (FinanceTransaction) -> FinanceTransaction,
    ): FinanceTransaction {
        val store = pictures
        if (store == null || edit == PictureEdit.Unchanged) return save(t)
        return pictureLock.withLock {
            val before = t.id?.let { repository.transactionById(it)?.picture }
            val name = (edit as? PictureEdit.Attach)?.let { store.keep(it.draft) }
            val saved = try {
                save(t.copy(picture = name))
            } catch (e: Throwable) {
                withContext(NonCancellable) { store.delete(name) }
                throw e
            }
            if (before != null && before != name) store.delete(before)
            saved
        }
    }

    /**
     * Saves one payment as a split into [parts] (see [FinanceRepository.saveSplit]: all of it or none), doing to the picture every part
     * names what [picture] says ([payment]'s own `picture` is what the parts have now). A new picture is kept first, so the rows can
     * name it, and deleted again if the split isn't saved; the picture it replaces or loses is deleted only once the rows are saved.
     * Every part names the same file, and [TransactionPictures.sweep] keeps a file while any row does.
     */
    suspend fun saveSplit(
        payment: FinanceTransaction,
        parts: List<SplitPart>,
        group: String? = null,
        picture: PictureEdit = PictureEdit.Unchanged,
    ): List<FinanceTransaction> {
        val store = pictures
        if (store == null || picture == PictureEdit.Unchanged) return mutate { it.saveSplit(payment, parts, group) }
        return pictureLock.withLock {
            val rows = group?.let { repository.splitParts(it) } ?: parts.mapNotNull { it.id }.mapNotNull { repository.transactionById(it) }
            val before = rows.mapNotNull { it.picture }.toSet()
            val name = (picture as? PictureEdit.Attach)?.let { store.keep(it.draft) }
            val saved = try {
                mutate { it.saveSplit(payment.copy(picture = name), parts, group) }
            } catch (e: Throwable) {
                withContext(NonCancellable) { store.delete(name) }
                throw e
            }
            for (old in before) if (old != name) store.delete(old)
            saved
        }
    }

    /** Makes the split payment [group] one payment again (see [FinanceRepository.unsplit]). */
    suspend fun unsplit(group: String, categoryId: Long? = null): FinanceTransaction = mutate { it.unsplit(group, categoryId) }

    /** [unsplit], so that it can be taken back for a few moments (see [undoable]). */
    suspend fun unsplitUndoably(group: String, categoryId: Long? = null): FinanceUndo = undoable {
        mutate { it.unsplit(group, categoryId) }
        emptyList()
    }

    /** Takes the split mark off the rows of [group] (see [FinanceRepository.releaseSplit]): what Check and recalculate's "Unsplit" does. */
    suspend fun releaseSplit(group: String): Int = mutate { it.releaseSplit(group) }

    /** Deletes the transaction - the whole payment, every part, when it is one part of a split - and the picture attached to it. */
    suspend fun deleteTransaction(id: Long): Int {
        val picture = if (pictures != null) repository.transactionById(id)?.picture else null
        val deleted = mutate { it.deleteTransaction(id) }
        pictures?.delete(picture)
        return deleted
    }

    suspend fun saveAccount(a: Account): Account = mutate { it.saveAccount(a) }

    /** The key of the bank called [name] - an existing one if it matches, otherwise a new one the user adds. */
    suspend fun bankKeyFor(name: String): String = mutate { it.bankKeyFor(name) }

    suspend fun renameBank(key: String, name: String) = mutate { it.renameBank(key, name) }

    suspend fun deleteBank(key: String) = mutate { it.deleteBank(key) }

    suspend fun setAccountArchived(id: Long, archived: Boolean) = mutate { it.setAccountArchived(id, archived) }

    suspend fun deleteAccount(id: Long) = mutate { it.deleteAccount(id) }

    suspend fun savePerson(p: Person): Person = mutate { it.savePerson(p) }

    suspend fun setPersonArchived(id: Long, archived: Boolean) = mutate { it.setPersonArchived(id, archived) }

    /** Deletes the person; their expenses stay and name no one. Returns how many that was. */
    suspend fun deletePerson(id: Long): Int = mutate { it.deletePerson(id) }

    suspend fun saveCategory(c: Category): Category = mutate { it.saveCategory(c) }

    /** Saves a tag, new or renamed (see [FinanceRepository.saveTag]). */
    suspend fun saveTag(tag: Tag): Tag = mutate { it.saveTag(tag) }

    /** Deletes a tag: it comes off every transaction, which stay as they are. Returns how many transactions it was on. */
    suspend fun deleteTag(id: Long): Int = mutate { it.deleteTag(id) }

    /** Saves a savings goal, new or edited (see [FinanceRepository.saveGoal]). */
    suspend fun saveGoal(goal: SavingsGoal): SavingsGoal = mutate { it.saveGoal(goal) }

    /**
     * Keeps a record of money lent or borrowed with a person, and - when [moved] is given - the transaction that moved its money through
     * an account, in one step (see [FinanceRepository.saveDebt]).
     */
    suspend fun saveDebt(debt: DebtEntry, moved: FinanceTransaction? = null): DebtEntry = mutate { it.saveDebt(debt, moved) }

    /** Deletes a record of money owed; the transaction it recorded, if any, stays. */
    suspend fun deleteDebt(id: Long) = mutate { it.deleteDebt(id) }

    /** Deletes a goal: only a target, so no account or balance changes. */
    suspend fun deleteGoal(id: Long) = mutate { it.deleteGoal(id) }

    /** Adds to (a positive [delta]) or takes from (a negative one) what a goal on its own has saved; no ledger entry is made. */
    suspend fun adjustGoalSaved(id: Long, delta: Long): SavingsGoal = mutate { it.adjustGoalSaved(id, delta) }

    /** Adds the ready-made sub-categories that are missing; returns how many. */
    suspend fun addSuggestedSubCategories(): Int = mutate { it.addSuggestedSubCategories() }

    suspend fun setCategoryArchived(id: Long, archived: Boolean) = mutate { it.setCategoryArchived(id, archived) }

    suspend fun deleteCategory(id: Long) = mutate { it.deleteCategory(id) }

    suspend fun setBudget(categoryId: Long? = null, from: MonthKey, amount: Long?) =
        mutate { it.setBudget(categoryId, from, amount) }

    /**
     * Saves the rule, then immediately records any occurrences already due
     * (e.g. a rule that started last month). Returns the rule as it is stored after that: one whose first payment was today is
     * already on to its next date (or finished, a single payment), and its reminder is made from that, not from the day just recorded.
     */
    suspend fun saveRecurringRule(rule: RecurringRule): RecurringRule = mutate {
        val saved = it.saveRecurringRule(rule)
        it.processRecurring()
        saved.id?.let { id -> it.recurringRule(id) } ?: saved
    }

    /** Saves [t] as the first of a new repeating payment (see [FinanceRepository.saveTransactionAndRepeat]), recording any repeats already due. */
    suspend fun saveTransactionAndRepeat(
        t: FinanceTransaction,
        schedule: RepeatSchedule,
        picture: PictureEdit = PictureEdit.Unchanged,
    ): FinanceTransaction = withPicture(t, picture) { toSave ->
        mutate {
            val (saved, _) = it.saveTransactionAndRepeat(toSave, schedule)
            it.processRecurring()
            saved
        }
    }

    suspend fun deleteRecurringRule(id: Long) = mutate { it.deleteRecurringRule(id) }

    /** "Not this one": the payee [key] (a `payeeKey`) is not offered as a repeating payment again. */
    suspend fun dismissRepeatPayee(key: String) = mutate { it.dismissRepeatPayee(key) }

    suspend fun setCurrency(code: String) = mutate { it.setCurrency(code) }

    suspend fun setDefaultAccountId(id: Long?) = mutate { it.setDefaultAccountId(id) }

    /**
     * Replaces everything with [snapshot]. Pictures aren't in a backup, only their names: one this phone doesn't have (a
     * backup from another phone, or from before the picture was deleted) is left off its transaction.
     */
    suspend fun restore(snapshot: FinanceSnapshot) {
        val store = pictures
        val restorable = if (store == null) {
            snapshot
        } else {
            withContext(Dispatchers.IO) {
                snapshot.copy(transactions = snapshot.transactions.map { if (store.exists(it.picture)) it else it.copy(picture = null) })
            }
        }
        mutate { it.restore(restorable) }
        sweepPictures()
    }

    /** Erases everything, pictures too, and starts again from the defaults. */
    suspend fun resetAll() {
        mutate { it.resetAll() }
        pictures?.deleteAll()
    }

    // ---------------------------------------------------------------- check

    /**
     * Checks the whole ledger and puts right what has one right answer (see [FinanceRepository.checkAndRepair]), then works every
     * figure out again. What it changed can be undone for a few moments: the [FinanceUndo] given back is null when it changed
     * nothing.
     */
    suspend fun checkAndRepair(): Pair<LedgerCheckResult, FinanceUndo?> {
        val before = repository.snapshot()
        val result = mutate { it.checkAndRepair() }
        val changed = result.issues.repairCount > 0 || result.recordedRepeats > 0
        return result to if (changed) FinanceUndo(before, _state.value.revision, emptyList()) else null
    }

    /** Records [pair] as the one transfer between the user's accounts it is (see [FinanceRepository.combineSelfTransfer]). */
    suspend fun combineSelfTransfer(pair: SelfTransferPair): FinanceUndo = undoable {
        mutate { it.combineSelfTransfer(pair) }
        emptyList()
    }

    /**
     * Records one EMI on a loan: the principal as a transfer onto it and the interest as an expense, in one transaction - both are in
     * the ledger or neither (see [FinanceRepository.recordLoanEmi]).
     */
    suspend fun recordLoanEmi(emi: LoanEmi): List<FinanceTransaction> = mutate { it.recordLoanEmi(emi) }

    /**
     * Starts recording the loan [loanId]'s EMIs each month, paid from [fromAccountId] (see [FinanceRepository.startLoanEmis]), and
     * records one that is already due today. Returns the repeating payment as stored after that (on to its next EMI, if one was due).
     */
    suspend fun startLoanEmis(loanId: Long, fromAccountId: Long): RecurringRule = mutate {
        val rule = it.startLoanEmis(loanId, fromAccountId)
        it.processRecurring()
        rule.id?.let { id -> it.recurringRule(id) } ?: rule
    }

    /** Stops recording the loan [loanId]'s EMIs each month; gives back the repeating payment that did it (what Undo starts again from). */
    suspend fun stopLoanEmis(loanId: Long): RecurringRule? = mutate { it.stopLoanEmis(loanId) }

    /**
     * Creates a bulk-purchase or credit-card EMI plan (see [FinanceRepository.createPurchaseEmi]), handling any attached receipt
     * [picture] under [pictureLock] just like [saveTransaction].
     */
    suspend fun createPurchaseEmi(
        request: PurchaseEmiRequest,
        picture: PictureEdit = PictureEdit.Unchanged,
    ): PurchaseEmiResult {
        val store = pictures
        if (store == null || picture == PictureEdit.Unchanged) return mutate { it.createPurchaseEmi(request) }
        return pictureLock.withLock {
            val name = (picture as? PictureEdit.Attach)?.let { store.keep(it.draft) }
            try {
                mutate { it.createPurchaseEmi(request.copy(picture = name)) }
            } catch (e: Throwable) {
                withContext(NonCancellable) { store.delete(name) }
                throw e
            }
        }
    }

    /**
     * Creates a bulk-purchase or credit-card EMI plan so that it can be taken back for a few moments (see [undoable]), keeping
     * any attached receipt [picture] until [settle] cleans up orphaned files if undone.
     */
    suspend fun createPurchaseEmiUndoably(
        request: PurchaseEmiRequest,
        picture: PictureEdit = PictureEdit.Unchanged,
    ): Pair<PurchaseEmiResult, FinanceUndo> {
        val store = pictures
        if (store == null || picture == PictureEdit.Unchanged) {
            lateinit var result: PurchaseEmiResult
            val undo = undoable {
                result = mutate { it.createPurchaseEmi(request) }
                emptyList()
            }
            return result to undo
        }
        return pictureLock.withLock {
            val name = (picture as? PictureEdit.Attach)?.let { store.keep(it.draft) }
            try {
                lateinit var result: PurchaseEmiResult
                val undo = undoable {
                    result = mutate { it.createPurchaseEmi(request.copy(picture = name)) }
                    listOfNotNull(name)
                }
                result to undo
            } catch (e: Throwable) {
                withContext(NonCancellable) { store.delete(name) }
                throw e
            }
        }
    }

    /** Closes a loan or bulk-purchase EMI early in one SQL transaction (see [FinanceRepository.forecloseLoan]). */
    suspend fun forecloseLoan(request: ForecloseLoanRequest): List<FinanceTransaction> =
        mutate { it.forecloseLoan(request) }

    /** [forecloseLoan], so that it can be taken back for a few moments (see [undoable]). */
    suspend fun forecloseLoanUndoably(request: ForecloseLoanRequest): Pair<List<FinanceTransaction>, FinanceUndo> {
        lateinit var result: List<FinanceTransaction>
        val undo = undoable {
            result = mutate { it.forecloseLoan(request) }
            emptyList()
        }
        return result to undo
    }

    /**
     * Saves [transactions] together - a bank statement's rows - all of them or none, each checked as a single save is (see
     * [FinanceRepository.saveTransactions]). What it saved can be taken back for a few moments (see [undoable]).
     */
    suspend fun saveTransactionsUndoably(transactions: List<FinanceTransaction>): FinanceUndo = undoable {
        mutate { it.saveTransactions(transactions) }
        emptyList()
    }

    /** Records [bill] as the payment onto its card that it is: a transfer, not spending (see [cardBillTarget]). */
    suspend fun recordCardBill(bill: CardBillExpense): FinanceUndo = undoable {
        mutate { it.saveTransaction(bill.asTransfer(LocalDateTime.now())) }
        emptyList()
    }

    // ----------------------------------------------------------------- undo

    /**
     * Runs [change] so that it can be taken back for a few moments (see [undo]): the ledger is read as it is just before,
     * and given back as it was if the user asks. The pictures [change] says it no longer needs (what it returns) are kept
     * until [settle], so an undone delete gets its picture back too.
     */
    suspend fun undoable(change: suspend FinanceController.() -> List<String>): FinanceUndo {
        val before = repository.snapshot()
        val released = change()
        return FinanceUndo(before, _state.value.revision, released)
    }

    /** Deletes a transaction, keeping its picture until the delete is settled (see [undoable]). */
    suspend fun deleteTransactionUndoably(id: Long): FinanceUndo = undoable {
        val picture = repository.transactionById(id)?.picture
        mutate { it.deleteTransaction(id) }
        listOfNotNull(picture)
    }

    /** Erases everything as [resetAll] does, but so it can be undone: the pictures wait until it is settled. */
    suspend fun resetAllUndoably(): FinanceUndo = undoable {
        val names = repository.pictureNames().toList()
        mutate { it.resetAll() }
        names
    }

    /**
     * Puts the ledger back as it was before [undo]'s change. Only while nothing else has changed since - otherwise putting it
     * back would also take away what came after - so it says false then, and changes nothing.
     */
    suspend fun undo(undo: FinanceUndo): Boolean {
        if (_state.value.revision != undo.revision) return false
        restore(undo.before)
        return true
    }

    /** The change is final (its moment to undo has passed): the pictures it let go of are deleted now. */
    suspend fun settle(undo: FinanceUndo) {
        val store = pictures ?: return
        if (undo.pictures.isEmpty()) return
        // Restored since (undone after all, or a backup brought them back): only the ones no transaction names any more go.
        pictureLock.withLock {
            val named = repository.pictureNames()
            for (name in undo.pictures) if (name !in named) store.delete(name)
        }
    }
}

/** A change to the ledger that can still be undone (see [FinanceController.undoable]). */
class FinanceUndo internal constructor(
    internal val before: FinanceSnapshot,
    /** The ledger's revision right after the change: undoing is only safe while it is still this. */
    internal val revision: Int,
    internal val pictures: List<String>,
)

/** What saving a transaction does to its attached picture. */
sealed interface PictureEdit {
    /** Leaves it as the transaction has it. */
    data object Unchanged : PictureEdit

    /** Attaches [draft] (see [TransactionPictures.stage]) in place of any picture it had. */
    data class Attach(val draft: File) : PictureEdit

    /** Takes off the picture it had. */
    data object Remove : PictureEdit
}

val LocalFinance = compositionLocalOf<FinanceController> { error("No FinanceController provided") }

/**
 * The current finance reference data, recomposing when it changes, as screens show it: with every amount hidden while the user has asked for that (the eye button). Work
 * done outside the screens - reminders, notifications, exports - reads the controller's own state, where nothing is hidden.
 */
@Composable
fun rememberFinanceState(): FinanceState {
    val state = LocalFinance.current.state.collectAsState().value
    val hidden = LocalAppPreferences.current?.collectPreference(AppPrefsState::amountsHidden)?.value == true
    return remember(state, hidden) { if (hidden) state.copy(amountsHidden = true) else state }
}

/** Explicit async state (instead of isLoading/hasError/hasData flags). */
sealed interface AsyncValue<out T> {
    data object Loading : AsyncValue<Nothing>

    data class Data<T>(val value: T) : AsyncValue<T>

    data class Failure(val error: Throwable) : AsyncValue<Nothing>
}

/**
 * Collects a derived slice of [FinanceState], recomposing only when that slice changes (e.g. [FinanceState.status]
 * or [FinanceState.revision]) rather than on every unrelated state field. [selector] must be stateless.
 */
@Composable
internal fun <T> FinanceController.collectState(selector: (FinanceState) -> T): State<T> {
    val initial = remember(this) { selector(state.value) }
    val flow = remember(this) { state.map(selector).distinctUntilChanged() }
    return flow.collectAsState(initial = initial)
}

/**
 * Runs [query] against the finance repository and exposes its result. Re-runs
 * automatically whenever finance data changes ([FinanceState.revision]) or
 * [key] changes, keeping the previous result available while refreshing so
 * updates don't flash a spinner.
 */
@Composable
fun <T> rememberFinanceQuery(key: Any?, query: suspend FinanceRepository.() -> T): State<AsyncValue<T>> {
    val finance = LocalFinance.current
    val revision by finance.collectState(FinanceState::revision)
    val result = remember { mutableStateOf<AsyncValue<T>>(AsyncValue.Loading) }
    val retry = remember { mutableIntStateOf(0) }
    LaunchedEffect(revision, key, retry.intValue) {
        try {
            result.value = AsyncValue.Data(finance.repository.query())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            result.value = AsyncValue.Failure(e)
        }
    }
    return result
}
