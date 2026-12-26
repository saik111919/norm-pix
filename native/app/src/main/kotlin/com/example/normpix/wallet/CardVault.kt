package com.example.normpix.wallet

import com.example.normpix.storage.SealedFile
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** The vault could not be read or written (corrupt file, or its key is gone). */
class CardVaultException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Local-only encrypted storage for [StoredCard]s. */
interface CardVault {
    /** Every stored card, or an empty list on first run. Throws [CardVaultException] if unreadable. */
    suspend fun loadCards(): List<StoredCard>

    /** Replaces the stored cards. */
    suspend fun saveCards(cards: List<StoredCard>)

    /** Erases every stored card, without reading any. Throws [CardVaultException] if it couldn't be erased. */
    suspend fun clear() {
        saveCards(emptyList())
    }
}

/** Source-compatible alias; canonical definition lives in [com.example.normpix.storage.VaultKeyProvider]. */
typealias VaultKeyProvider = com.example.normpix.storage.VaultKeyProvider

/** Source-compatible alias; canonical definition lives in [com.example.normpix.storage.KeystoreKeyProvider]. */
typealias KeystoreKeyProvider = com.example.normpix.storage.KeystoreKeyProvider

/**
 * Cards as one AES-256-GCM encrypted file backed by [SealedFile] (atomic `.tmp` + `fd.sync()` + rename, v1 AAD domain
 * separation with seamless v0 legacy read).
 */
class FileCardVault(
    private val file: File,
    private val keys: VaultKeyProvider = KeystoreKeyProvider(),
) : CardVault {
    private val lock = Mutex()
    private val store = SealedFile(file, keys, purpose = PURPOSE)

    override suspend fun loadCards(): List<StoredCard> = withContext(Dispatchers.IO) {
        lock.withLock {
            if (!store.exists) return@withLock emptyList()
            try {
                val clear = store.open() ?: return@withLock emptyList()
                val array = try {
                    Json.parseToJsonElement(clear.toString(Charsets.UTF_8)) as JsonArray
                } finally {
                    clear.fill(0)
                }
                array.map { StoredCard.fromJson(it as JsonObject) }
            } catch (e: Exception) {
                throw CardVaultException("The card vault can't be read on this device.", e)
            }
        }
    }

    override suspend fun saveCards(cards: List<StoredCard>) = withContext(Dispatchers.IO) {
        lock.withLock {
            try {
                val clear = Json.encodeToString(JsonElement.serializer(), JsonArray(cards.map { it.toJson() }))
                    .toByteArray(Charsets.UTF_8)
                try {
                    store.seal(clear)
                } finally {
                    clear.fill(0)
                }
            } catch (e: Exception) {
                throw CardVaultException("The card vault couldn't be saved.", e)
            }
        }
    }

    /** Deletes the vault file (and a half-written one a crash may have left): no card is read, so an unreadable vault goes too. */
    override suspend fun clear() = withContext(Dispatchers.IO) {
        lock.withLock {
            try {
                check(store.delete()) { "could not delete the vault file" }
            } catch (e: Exception) {
                throw CardVaultException("The card vault couldn't be erased.", e)
            }
        }
    }

    private companion object {
        const val PURPOSE = "card_vault"
    }
}
