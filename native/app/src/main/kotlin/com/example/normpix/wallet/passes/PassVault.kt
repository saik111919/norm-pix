package com.example.normpix.wallet.passes

import com.example.normpix.storage.KeystoreKeyProvider
import com.example.normpix.storage.SealedFile
import com.example.normpix.storage.VaultKeyProvider
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** The pass vault could not be read or written (a damaged file, or its key is gone). */
class PassVaultException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Local-only encrypted storage for [StoredPass]es. */
interface PassVault {
    /** Every stored pass, or none on first run. Throws [PassVaultException] if unreadable. */
    suspend fun load(): List<StoredPass>

    /** Replaces the stored passes. */
    suspend fun save(passes: List<StoredPass>)

    /** Erases every stored pass without reading any. */
    suspend fun clear() {
        save(emptyList())
    }
}

/**
 * Passes as one AES-256-GCM encrypted file of their own, backed by [SealedFile] (atomic `.tmp` + `fd.sync()` + rename,
 * v1 `"pass_vault"` AAD domain separation with seamless v0 legacy read).
 */
class FilePassVault(
    private val file: File,
    private val keys: VaultKeyProvider = KeystoreKeyProvider(),
) : PassVault {
    private val lock = Mutex()
    private val store = SealedFile(file, keys, purpose = PURPOSE)

    override suspend fun load(): List<StoredPass> = withContext(Dispatchers.IO) {
        lock.withLock {
            if (!store.exists) return@withLock emptyList()
            try {
                val clear = store.open() ?: return@withLock emptyList()
                try {
                    (Json.parseToJsonElement(clear.toString(Charsets.UTF_8)) as JsonArray).map { StoredPass.fromJson(it as JsonObject) }
                } finally {
                    clear.fill(0)
                }
            } catch (e: Exception) {
                throw PassVaultException("Your loyalty and gift cards can't be read on this device.", e)
            }
        }
    }

    override suspend fun save(passes: List<StoredPass>) = withContext(Dispatchers.IO) {
        lock.withLock {
            try {
                val clear = Json.encodeToString(JsonElement.serializer(), JsonArray(passes.map { it.toJson() })).toByteArray(Charsets.UTF_8)
                try {
                    store.seal(clear)
                } finally {
                    clear.fill(0)
                }
            } catch (e: Exception) {
                throw PassVaultException("Your loyalty and gift cards couldn't be saved.", e)
            }
        }
    }

    override suspend fun clear() = withContext(Dispatchers.IO) {
        lock.withLock {
            try {
                check(store.delete()) { "could not delete the pass vault file" }
            } catch (e: Exception) {
                throw PassVaultException("Your loyalty and gift cards couldn't be erased.", e)
            }
        }
    }

    private companion object {
        const val PURPOSE = "pass_vault"
    }
}

/** Passes kept in memory only: the sample data's, and tests'. */
class InMemoryPassVault(initial: List<StoredPass> = emptyList()) : PassVault {
    @Volatile private var passes = initial

    override suspend fun load(): List<StoredPass> = passes

    override suspend fun save(passes: List<StoredPass>) {
        this.passes = passes
    }
}
