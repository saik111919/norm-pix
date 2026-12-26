package com.example.normpix.storage

import java.io.File
import java.security.SecureRandom

/** The databases' key can't be had: it is gone, or there is none and none may be made. */
class DatabaseKeyException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * The key the databases are encrypted with: [KEY_BYTES] random bytes made once on this phone and kept in [file], sealed by a key of
 * the Android Keystore with AES-256-GCM via [SealedFile] (atomic `.tmp` + `fd.sync()` + rename + read-back verification, seamlessly
 * reading both legacy v0 and v1 AAD-tagged key files).
 */
class DatabaseKey(
    private val file: File,
    private val keys: VaultKeyProvider = KeystoreKeyProvider(alias = ALIAS),
    private val random: SecureRandom = SecureRandom(),
) {
    private val store = SealedFile(file, keys)

    /** Whether a key has been made on this phone (whether or not it can still be opened). */
    val exists: Boolean get() = store.exists

    /**
     * The key. The first time, when [mayCreate], it is made, written and read back before it is given out, so nothing is ever
     * encrypted with a key that wasn't kept. Throws [DatabaseKeyException] when there is none and it may not be made, or when the
     * file can't be opened (its Keystore key is gone).
     */
    @Synchronized
    fun get(mayCreate: Boolean): ByteArray {
        if (exists) return open()
        if (!mayCreate) throw DatabaseKeyException("There is no database key.")
        val key = ByteArray(KEY_BYTES).also(random::nextBytes)
        try {
            store.seal(key, verifyReadBack = true)
        } catch (e: Exception) {
            key.fill(0)
            throw DatabaseKeyException("The database key couldn't be kept.", e)
        }
        return key
    }

    /** Forgets the key, so that a new one is made next. Only for a key nothing is encrypted with. */
    @Synchronized
    fun discard() {
        store.delete()
    }

    private fun open(): ByteArray = try {
        val key = store.open() ?: throw IllegalStateException("key file missing")
        if (key.size != KEY_BYTES) {
            key.fill(0)
            throw IllegalArgumentException("key of the wrong size")
        }
        key
    } catch (e: Exception) {
        throw DatabaseKeyException("The database key can't be opened on this phone.", e)
    }

    companion object {
        const val ALIAS = "normpix_database_key_v1"
        const val FILE_NAME = "database.key"
        const val KEY_BYTES = 32
        private const val PURPOSE = "database_key"
    }
}
