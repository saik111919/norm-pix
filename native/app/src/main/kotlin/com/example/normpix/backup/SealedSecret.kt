package com.example.normpix.backup

import com.example.normpix.storage.SealedFile
import com.example.normpix.storage.VaultKeyProvider
import java.io.File
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CodingErrorAction

/** A sealed secret can't be had: there is none, its file is damaged, or the Keystore key that sealed it is gone. */
class SealedSecretException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * A small secret kept on this phone only sealed: AES-256-GCM under a key of the Android Keystore ([keys]) via [SealedFile]
 * (atomic `.tmp` + `fd.sync()` + rename + read-back verification, supporting both legacy v0 and v1 AAD-tagged files).
 */
class SealedSecret(private val file: File, private val keys: VaultKeyProvider) {
    private val store = SealedFile(file, keys)

    /** Whether a secret is kept (whether or not it can still be opened). */
    val exists: Boolean get() = store.exists

    /**
     * Seals [secret] into the file, in place of any kept before, and checks it reads back as it was. Throws [SealedSecretException]
     * if it couldn't be kept; the secret before it may then be gone too. [secret] is the caller's to zero.
     */
    @Synchronized
    fun seal(secret: ByteArray) {
        require(secret.isNotEmpty()) { "nothing to seal" }
        try {
            store.seal(secret, verifyReadBack = true)
        } catch (e: Exception) {
            throw SealedSecretException("The secret couldn't be kept.", e)
        }
    }

    /**
     * The secret, opened: a new array the caller must zero when done. Throws [SealedSecretException] when there is none, the file
     * is damaged or cut short, or it can't be opened on this phone (its Keystore key is gone, or another key sealed it).
     */
    @Synchronized
    fun open(): ByteArray {
        if (!exists) throw SealedSecretException("There is no secret kept.")
        return try {
            store.open() ?: throw IllegalStateException("secret missing")
        } catch (e: Exception) {
            throw SealedSecretException("The secret can't be opened on this phone.", e)
        }
    }

    /** Forgets the secret: the file (and a half-written one) deleted. True when none is left. */
    @Synchronized
    fun delete(): Boolean = store.delete()

    companion object {
        private const val PURPOSE = "auto_backup_secret"
    }
}

/**
 * [chars] as UTF-8 bytes, in a new array the caller zeroes; the encoder's own buffer is zeroed here. [chars] is left as it was.
 * Throws [java.nio.charset.CharacterCodingException] for text that isn't valid (a lone surrogate).
 */
internal fun utf8Bytes(chars: CharArray): ByteArray {
    val encoder = Charsets.UTF_8.newEncoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
    val buffer = encoder.encode(CharBuffer.wrap(chars))
    return try {
        ByteArray(buffer.remaining()).also { buffer.get(it) }
    } finally {
        if (buffer.hasArray()) buffer.array().fill(0)
    }
}

/** [bytes] (UTF-8) as characters, in a new array the caller zeroes; the decoder's own buffer is zeroed here. [bytes] is left as it was. */
internal fun utf8Chars(bytes: ByteArray): CharArray {
    val decoder = Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
    val buffer = decoder.decode(ByteBuffer.wrap(bytes))
    return try {
        CharArray(buffer.remaining()).also { buffer.get(it) }
    } finally {
        if (buffer.hasArray()) buffer.array().fill('\u0000')
    }
}
