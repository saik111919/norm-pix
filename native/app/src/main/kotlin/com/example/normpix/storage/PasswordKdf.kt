package com.example.normpix.storage

import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Shared password-based AES-256 key derivation (`PBKDF2WithHmacSHA256`) used by password-locked backups ([com.example.normpix.backup.LockedFile])
 * and cards files ([com.example.normpix.wallet.CardsTransfer]). Always zeroes the [PBEKeySpec] password copy in `finally`.
 */
object PasswordKdf {
    const val ALGORITHM = "PBKDF2WithHmacSHA256"
    const val MIN_PASSWORD = 8
    const val ITERATIONS = 310_000
    val ITERATIONS_ALLOWED = 10_000..5_000_000
    const val KEY_BITS = 256

    fun deriveAesKey(password: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, iterations, KEY_BITS)
        return try {
            SecretKeySpec(SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).encoded, "AES")
        } finally {
            spec.clearPassword()
        }
    }
}
