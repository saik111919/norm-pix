package com.example.normpix.reminders

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import java.time.Duration
import java.time.LocalDateTime
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What [RemindersController] needs from a notification backend. */
interface ReminderScheduler {
    suspend fun schedule(reminder: Reminder)

    /** An alarm for [reminder] at [at] (a time other than its own due time): the next time of one that is not being dealt with. */
    suspend fun scheduleAt(reminder: Reminder, at: LocalDateTime) = Unit

    suspend fun cancel(id: Long)
}

/** A scheduler that does nothing (tests, previews). */
object NoOpReminderScheduler : ReminderScheduler {
    override suspend fun schedule(reminder: Reminder) = Unit

    override suspend fun cancel(id: Long) = Unit
}

@Immutable
data class RemindersState(
    val reminders: List<Reminder> = emptyList(),
    val loading: Boolean = true,
    /** Bumped when a due time passes, so lists derived from "now" re-evaluate. */
    val tick: Int = 0,
) {
    fun upcoming(now: LocalDateTime = LocalDateTime.now()): List<Reminder> = reminders
        .filter { it.status != ReminderStatus.Completed && it.effectiveDueAt.isAfter(now) }
        .sortedBy { it.effectiveDueAt }

    fun overdue(now: LocalDateTime = LocalDateTime.now()): List<Reminder> = reminders
        .filter { it.isOverdue(now) }
        .sortedBy { it.effectiveDueAt }

    val completed: List<Reminder>
        get() = reminders.filter { it.status == ReminderStatus.Completed }
            .sortedByDescending { it.completedAt ?: it.updatedAt }

    fun byId(id: Long): Reminder? = reminders.firstOrNull { it.id == id }
}

/**
 * Owns the in-memory [Reminder] list, backed by [ReminderDao]. Scheduling
 * happens only from the mutation methods (and [rearmAll] after a reboot).
 */
class RemindersController(
    private val dao: ReminderDao,
    private val scheduler: ReminderScheduler,
    private val clock: () -> LocalDateTime = { LocalDateTime.now() },
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {
    private val _state = MutableStateFlow(RemindersState())
    val state: StateFlow<RemindersState> = _state.asStateFlow()

    /** Where the reminders database work runs (see [ReminderDao.dispatcher]); a sample set opened from these runs there too. */
    internal val databaseDispatcher: CoroutineDispatcher get() = dao.dispatcher

    private val _due = MutableSharedFlow<Reminder>(extraBufferCapacity = 8)

    /**
     * Fires when a reminder's due moment arrives while the app is in the
     * foreground, so the alert screen can open. Never fires for reminders that
     * were already overdue when the list loaded - those show up in the list.
     */
    val onDue: SharedFlow<Reminder> = _due.asSharedFlow()

    private val mutex = Mutex()
    private var dueTimer: Job? = null
    private var loaded = false

    suspend fun load() = mutex.withLock { loadLocked() }

    private suspend fun loadLocked() {
        val all = dao.getAll()
        _state.update { it.copy(reminders = all, loading = false) }
        loaded = true
        armDueTimer()
    }

    /** Loads on first use - the notification receivers can run before the UI ever did. */
    suspend fun ensureLoaded() = mutex.withLock { if (!loaded) loadLocked() }

    fun findById(id: Long): Reminder? = _state.value.byId(id)

    suspend fun addReminder(draft: Reminder): Reminder = mutex.withLock {
        // A notification's Undo or a receiver can come before the list was ever loaded; loading after the insert would list it twice.
        if (!loaded) loadLocked()
        val id = dao.insert(draft)
        val saved = draft.copy(id = id)
        _state.update { it.copy(reminders = it.reminders + saved) }
        // One that has alerted before (a deleted reminder taken back with Undo) gets its next time armed if it is overdue; a new one
        // that is overdue is left for its own alarm to deliver, as it always was.
        scheduleIfNeeded(saved, armOverdueRepeat = saved.lastFiredAt != null)
        armDueTimer()
        saved
    }

    suspend fun updateReminder(updated: Reminder) = mutex.withLock {
        if (!loaded) loadLocked()
        dao.update(updated)
        replace(updated)
        scheduler.cancel(updated.id!!)
        // Cancelling took away the alarm for its next time too: an overdue repeating one gets it back.
        scheduleIfNeeded(updated, armOverdueRepeat = true)
        armDueTimer()
    }

    suspend fun deleteReminder(id: Long) = mutex.withLock {
        if (!loaded) loadLocked()
        dao.delete(id)
        scheduler.cancel(id)
        _state.update { s -> s.copy(reminders = s.reminders.filter { it.id != id }) }
        armDueTimer()
    }

    /**
     * Replaces every reminder with [reminders] - a restored backup, or one taken back: the alarms and notifications of the ones
     * going are cancelled, and the new ones are scheduled as any added reminder is. All or nothing: if the new ones can't be
     * stored, the old ones stay as they were. Returns the reminders as stored (a reminder without an id gets one).
     */
    suspend fun replaceAll(reminders: List<Reminder>): List<Reminder> = mutex.withLock {
        if (!loaded) loadLocked()
        val going = _state.value.reminders
        val stored = dao.replaceAll(reminders)
        for (reminder in going) reminder.id?.let { scheduler.cancel(it) }
        _state.update { it.copy(reminders = stored, loading = false) }
        for (reminder in stored) scheduleIfNeeded(reminder, armOverdueRepeat = true)
        armDueTimer()
        stored
    }

    suspend fun completeReminder(id: Long) = applyAndPersist(id) { ReminderActions.complete(it, clock()) }

    suspend fun snoozeReminder(id: Long, by: Duration) = applyAndPersist(id) { ReminderActions.snooze(it, by, clock()) }

    suspend fun rescheduleReminder(id: Long, newDueAt: LocalDateTime) =
        applyAndPersist(id) { ReminderActions.reschedule(it, newDueAt, clock()) }

    /**
     * Re-registers every pending alarm (after a reboot or app update, when the OS has dropped them, or after the clock or the time
     * zone moved). With [deliverMissed] it also returns the reminders that came due while no alarm could ring - the phone was off,
     * or NormPix was being updated - and were never alerted, so the caller can deliver them now instead of leaving them silent.
     * Each is returned once: [alerted] records it.
     *
     * A repeating reminder that is overdue - it alerted and was left alone, or its time passed unseen - gets an alarm for its next
     * time, or it would never ring again. "Alerted" is about its latest time ([Reminder.wasAlertedAt]): one that rang yesterday and
     * missed today's time while the phone was off is handed back for today.
     */
    suspend fun rearmAll(deliverMissed: Boolean = false): List<Reminder> = mutex.withLock {
        if (!loaded) loadLocked()
        val now = clock()
        val missed = mutableListOf<Reminder>()
        for (reminder in _state.value.reminders) {
            if (reminder.status == ReminderStatus.Completed) continue
            if (reminder.effectiveDueAt.isAfter(now)) {
                scheduler.schedule(reminder)
                continue
            }
            val latest = ReminderActions.latestDueAt(reminder, now)
            val alerted = reminder.wasAlertedAt(now)
            when {
                deliverMissed && !alerted -> missed += reminder
                // Came due a moment ago and has not rung: Android may still be holding its alarm back (an idle phone, an alarm that
                // is not exact). An alarm for the next time would take that one's place, so it is left to ring.
                !alerted && latest != null && latest.isAfter(now.minus(ALARM_ON_ITS_WAY)) -> Unit
                else -> ReminderActions.nextCycle(reminder, now)?.let { scheduler.scheduleAt(reminder, it) }
            }
        }
        // Back from the background, or the clock moved: what came due meanwhile moves to the overdue list now.
        _state.update { it.copy(tick = it.tick + 1) }
        armDueTimer()
        missed
    }

    /**
     * A reminder has just alerted (a notification, and a card where one was shown): that is recorded, and a repeating one that is
     * still not dealt with gets an alarm for its next time, so leaving one occurrence alone does not silence all the others.
     *
     * An alarm Android rang a little early ([ReminderActions.EARLY_FIRE_TOLERANCE]) is stamped with the time it was for: the
     * reminder counts as alerted for it, and the next alarm is the time after it - not the same time again a few seconds later.
     */
    suspend fun alerted(id: Long) = mutex.withLock {
        if (!loaded) loadLocked()
        val current = _state.value.byId(id) ?: return@withLock
        if (current.status == ReminderStatus.Completed) return@withLock
        val now = clock()
        val due = ReminderActions.latestDueAt(current, now.plus(ReminderActions.EARLY_FIRE_TOLERANCE))
        val firedAt = if (due != null && due.isAfter(now)) due else now
        val updated = current.copy(lastFiredAt = firedAt)
        dao.update(updated)
        replace(updated)
        ReminderActions.nextCycle(current, firedAt)?.let { scheduler.scheduleAt(current, it) }
        armDueTimer()
    }

    private suspend fun applyAndPersist(id: Long, transform: (Reminder) -> Reminder) = mutex.withLock {
        if (!loaded) loadLocked()
        val current = _state.value.byId(id) ?: dao.getById(id) ?: error("No reminder with id $id")
        val updated = transform(current)
        dao.update(updated)
        replace(updated)
        scheduler.cancel(id)
        scheduleIfNeeded(updated, armOverdueRepeat = true)
        armDueTimer()
    }

    private fun replace(updated: Reminder) {
        _state.update { s -> s.copy(reminders = s.reminders.map { if (it.id == updated.id) updated else it }) }
    }

    /**
     * Arms [reminder]'s alarm for its time (the scheduler leaves out a time already gone by). With [armOverdueRepeat], a repeating one
     * that is already overdue gets an alarm for its next time instead - its alarm was just cancelled, or never set again - so it is
     * not left silent for good.
     */
    private suspend fun scheduleIfNeeded(reminder: Reminder, armOverdueRepeat: Boolean) {
        if (reminder.status == ReminderStatus.Completed) return
        scheduler.schedule(reminder)
        val now = clock()
        if (armOverdueRepeat && !reminder.effectiveDueAt.isAfter(now)) {
            ReminderActions.nextCycle(reminder, now)?.let { scheduler.scheduleAt(reminder, it) }
        }
    }

    /**
     * Re-arms a single timer to the soonest due time across active/snoozed reminders - one shared timer, not one per reminder. Must
     * follow every mutation (it is called holding [mutex]), or [onDue] silently stops firing after the first one comes due.
     *
     * Every reminder due at that same moment is told, not just one of them (two payments at 9:00 are two alerts). The wait lasts until
     * the clock really is there - a delay can end a moment early, and a gap under a millisecond rounds to none, which spun this round
     * telling the same reminder again and again - and what it tells is looked at again under the lock, as it is then.
     */
    private fun armDueTimer() {
        dueTimer?.cancel()
        dueTimer = null
        val now = clock()
        val pending = _state.value.reminders.filter { it.status != ReminderStatus.Completed && it.effectiveDueAt.isAfter(now) }
        val soonest = pending.minOfOrNull { it.effectiveDueAt } ?: return
        val ids = pending.filter { it.effectiveDueAt == soonest }.mapNotNull { it.id }.toSet()
        dueTimer = scope.launch {
            while (true) {
                val left = Duration.between(clock(), soonest)
                if (left.isNegative || left.isZero) break
                delay(left.toMillis().coerceAtLeast(1L))
            }
            mutex.withLock {
                // A change made while this waited for the lock has set a timer of its own.
                currentCoroutineContext().ensureActive()
                val at = clock()
                for (id in ids) {
                    val current = _state.value.byId(id) ?: continue
                    if (current.status != ReminderStatus.Completed && !current.effectiveDueAt.isAfter(at)) _due.emit(current)
                }
                _state.update { it.copy(tick = it.tick + 1) }
                // This timer is done: the next is set without cancelling the one still running here.
                dueTimer = null
                armDueTimer()
            }
        }
    }

    fun close() {
        dueTimer?.cancel()
    }

    private companion object {
        /**
         * How long after its time an alarm that has not rung yet is taken to be still on its way (Android holds alarms back while the
         * phone is idle, and an alarm that is not exact rings within a window) rather than lost; [rearmAll] leaves it alone till then.
         */
        val ALARM_ON_ITS_WAY: Duration = Duration.ofMinutes(15)
    }
}

val LocalReminders = compositionLocalOf<RemindersController> { error("No RemindersController provided") }
