package com.example.normpix.wallet.vault

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The identities and documents as the Wallet sees them: still loading, ready, or the vault could not be read. */
@Immutable
sealed interface IdentitiesState {
    data object Loading : IdentitiesState

    data class Ready(val identities: List<StoredIdentity>) : IdentitiesState

    data class Failed(val error: Throwable) : IdentitiesState
}

/**
 * The one shared list of IDs and scanned documents, backed by the encrypted [IdentityVault] and its [VaultMediaStore]:
 * every change is written to the vault, and a write that fails puts the list back to what is stored. Like the cards and
 * passes, a change always starts from a vault that was read: one that can't be is never overwritten with a new list
 * (that would erase every identity in it), and [sweepUnusedMedia] refuses to sweep unless [state] is [IdentitiesState.Ready].
 */
class IdentitiesController(
    private val vault: IdentityVault,
    val media: VaultMediaStore = InMemoryVaultMediaStore(),
) {
    private val _state = MutableStateFlow<IdentitiesState>(IdentitiesState.Loading)
    val state: StateFlow<IdentitiesState> = _state.asStateFlow()

    val identities: List<StoredIdentity> get() = (_state.value as? IdentitiesState.Ready)?.identities.orEmpty()

    private val mutex = Mutex()

    suspend fun load() {
        _state.value = try {
            IdentitiesState.Ready(vault.load())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            IdentitiesState.Failed(e)
        }
    }

    /** False when the vault couldn't be read or written; nothing was added then. */
    suspend fun add(identity: StoredIdentity): Boolean = mutate { it + identity }

    suspend fun update(identity: StoredIdentity): Boolean = mutate { list ->
        list.map { if (it.id == identity.id) identity else it }
    }

    suspend fun delete(id: String): Boolean = mutate { list -> list.filter { it.id != id } }

    /** Puts a deleted [identity] back where it was ([index]), unless one with its id is there already (Undo). */
    suspend fun restore(identity: StoredIdentity, index: Int): Boolean = mutate { list ->
        if (list.any { it.id == identity.id }) {
            list
        } else {
            list.toMutableList().apply { add(index.coerceIn(0, size), identity) }
        }
    }

    /**
     * Adds identities read from an encrypted backup, skipping any already kept (see [mergeIdentities]). Gives how many
     * were added and how many were there already, or null when the vault couldn't be read or written (nothing was added).
     */
    suspend fun addAll(incoming: List<StoredIdentity>): Pair<Int, Int>? = mutex.withLock {
        if (_state.value !is IdentitiesState.Ready) load()
        val stored = (_state.value as? IdentitiesState.Ready)?.identities ?: return@withLock null
        val (added, already) = mergeIdentities(stored, incoming)
        when {
            added.isEmpty() -> 0 to already
            persist(stored + added) -> added.size to already
            else -> null
        }
    }

    /**
     * Sweeps encrypted media files not referenced by any stored identity. Only runs when [state] is [IdentitiesState.Ready]
     * so an unloaded or unreadable vault never causes valid media files to be deleted.
     */
    suspend fun sweepUnusedMedia() {
        mutex.withLock {
            val ready = _state.value as? IdentitiesState.Ready ?: return@withLock
            val keep = ready.identities.flatMapTo(HashSet()) { it.allMediaNames }
            media.sweep(keep)
        }
    }

    private suspend fun mutate(change: (List<StoredIdentity>) -> List<StoredIdentity>): Boolean = mutex.withLock {
        if (_state.value !is IdentitiesState.Ready) load()
        val stored = (_state.value as? IdentitiesState.Ready)?.identities ?: return@withLock false
        persist(change(stored))
    }

    private suspend fun persist(next: List<StoredIdentity>): Boolean {
        _state.value = IdentitiesState.Ready(next)
        return try {
            vault.save(next)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            load()
            false
        }
    }
}
