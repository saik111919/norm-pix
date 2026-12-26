package com.example.normpix.storage

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.io.FileOutputStream
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Supplies the AES key a sealed file encrypts with. */
fun interface VaultKeyProvider {
    fun key(): SecretKey
}

/**
 * An AES-256 key that lives in the Android Keystore and never leaves it: even with the sealed file in hand, the key cannot be
 * extracted from the device.
 */
class KeystoreKeyProvider(private val alias: String = DEFAULT_ALIAS) : VaultKeyProvider {
    override fun key(): SecretKey {
        val store = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
        generator.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    companion object {
        const val DEFAULT_ALIAS = "normpix_card_vault_key_v1"
        private const val PROVIDER = "AndroidKeyStore"
    }
}

/**
 * Small payload kept encrypted on this device with AES-256-GCM under a Keystore key ([keys]), written atomically via a `.tmp`
 * file + `fd.sync()` + rename so a crash mid-write never leaves a half-written file.
 *
 * Wire format:
 * - **v1** (written for new saves when [purpose] is set): `["NPX1" (4B)][12B IV][ciphertext + 16B tag]` authenticated with
 *   `AAD = "NPX1" || purpose`, providing strict domain separation across vaults that share a Keystore alias.
 * - **v0** (legacy files created by NormPix <= v1.6.x): raw `[12B IV][ciphertext + 16B tag]` with no AAD.
 *
 * [open] dispatches strictly on the `"NPX1"` magic prefix: a v1 file never falls back to no-AAD (preventing downgrade), while
 * existing v0 files on upgraded devices continue to open seamlessly.
 */
class SealedFile(
    val file: File,
    private val keys: VaultKeyProvider,
    private val purpose: String? = null,
) {
    private val temp: File get() = File(file.parentFile, file.name + ".tmp")

    val exists: Boolean get() = file.isFile && file.length() > 0

    /**
     * Encrypts and writes [plain] atomically. [plain] is owned by the caller to zero. When [verifyReadBack] is true, reads the
     * file back immediately and verifies it matches [plain].
     */
    @Synchronized
    fun seal(plain: ByteArray, verifyReadBack: Boolean = false) {
        var sealed: ByteArray? = null
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, keys.key())
            val aad = aadFor(purpose)
            if (aad != null) cipher.updateAAD(aad)
            val body = cipher.doFinal(plain)
            val iv = cipher.iv
            sealed = if (aad != null) {
                ByteArray(MAGIC_V1.size + iv.size + body.size).apply {
                    MAGIC_V1.copyInto(this, 0)
                    iv.copyInto(this, MAGIC_V1.size)
                    body.copyInto(this, MAGIC_V1.size + iv.size)
                }
            } else {
                ByteArray(iv.size + body.size).apply {
                    iv.copyInto(this, 0)
                    body.copyInto(this, iv.size)
                }
            }
            body.fill(0)
            file.parentFile?.mkdirs()
            FileOutputStream(temp).use { out ->
                out.write(sealed)
                out.fd.sync()
            }
            if (!temp.renameTo(file)) {
                file.delete()
                check(temp.renameTo(file)) { "could not replace sealed file ${file.name}" }
            }
        } catch (e: Exception) {
            temp.delete()
            throw e
        } finally {
            sealed?.fill(0)
        }
        if (verifyReadBack) {
            val back = open() ?: error("sealed file missing after write")
            try {
                check(back.contentEquals(plain)) { "sealed file did not read back as written" }
            } finally {
                back.fill(0)
            }
        }
    }

    /**
     * Decrypts [file], returning null if absent or empty, or a freshly allocated plaintext array the caller should zero when done.
     */
    @Synchronized
    fun open(): ByteArray? {
        if (!exists) return null
        val raw = file.readBytes()
        return try {
            val isV1 = hasMagicV1(raw)
            val offset = if (isV1) MAGIC_V1.size else 0
            require(raw.size > offset + IV_BYTES + TAG_BYTES) { "sealed file too short" }
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, keys.key(), GCMParameterSpec(TAG_BYTES * 8, raw, offset, IV_BYTES))
            if (isV1) {
                val aad = requireNotNull(aadFor(purpose)) { "v1 sealed file requires a purpose tag" }
                cipher.updateAAD(aad)
            }
            cipher.doFinal(raw, offset + IV_BYTES, raw.size - offset - IV_BYTES)
        } finally {
            raw.fill(0)
        }
    }

    /** Deletes [file] and any leftover `.tmp` file. Returns true when neither remains on disk. */
    @Synchronized
    fun delete(): Boolean {
        temp.delete()
        return !file.exists() || file.delete()
    }

    companion object {
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_BYTES = 12
        private const val TAG_BYTES = 16
        internal val MAGIC_V1 = byteArrayOf('N'.code.toByte(), 'P'.code.toByte(), 'X'.code.toByte(), '1'.code.toByte())

        private fun hasMagicV1(raw: ByteArray): Boolean =
            raw.size > MAGIC_V1.size + IV_BYTES + TAG_BYTES &&
                raw[0] == MAGIC_V1[0] &&
                raw[1] == MAGIC_V1[1] &&
                raw[2] == MAGIC_V1[2] &&
                raw[3] == MAGIC_V1[3]

        private fun aadFor(purpose: String?): ByteArray? =
            purpose?.let { MAGIC_V1 + it.toByteArray(Charsets.UTF_8) }
    }
}
