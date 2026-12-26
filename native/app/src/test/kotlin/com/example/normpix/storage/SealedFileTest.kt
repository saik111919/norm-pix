package com.example.normpix.storage

import com.example.normpix.backup.SealedSecret
import com.example.normpix.wallet.CardKind
import com.example.normpix.wallet.FileCardVault
import com.example.normpix.wallet.StoredCard
import com.example.normpix.wallet.passes.FilePassVault
import com.example.normpix.wallet.passes.PassCodeFormat
import com.example.normpix.wallet.passes.PassKind
import com.example.normpix.wallet.passes.StoredPass
import java.io.File
import java.time.LocalDateTime
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement

class SealedFileTest {
    private fun freshKey(): SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    private fun writeLegacyV0(file: File, key: SecretKey, plain: ByteArray) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        file.parentFile?.mkdirs()
        file.writeBytes(cipher.iv + cipher.doFinal(plain))
    }

    @Test
    fun `v1 sealed file round-trips with AAD and rejects wrong purpose`() {
        val dir = kotlin.io.path.createTempDirectory("sealed-v1").toFile()
        try {
            val key = freshKey()
            val provider = VaultKeyProvider { key }
            val file = File(dir, "secret.bin")
            val writer = SealedFile(file, provider, purpose = "card_vault")
            val payload = "hello-normpix".toByteArray(Charsets.UTF_8)
            writer.seal(payload, verifyReadBack = true)

            assertTrue(file.readBytes().copyOfRange(0, 4).contentEquals(SealedFile.MAGIC_V1))
            val opened = assertNotNull(writer.open())
            assertContentEquals(payload, opened)

            // Same key, different purpose tag must fail authentication (no downgrade to no-AAD).
            val wrongPurpose = SealedFile(file, provider, purpose = "pass_vault")
            assertFails { wrongPurpose.open() }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `legacy v0 files from NormPix 1_6_x open seamlessly across all four stores`() = runBlocking<Unit> {
        val dir = kotlin.io.path.createTempDirectory("sealed-v0").toFile()
        try {
            val key = freshKey()
            val provider = VaultKeyProvider { key }

            // 1. DatabaseKey (60-byte raw v0 file)
            val dbKeyFile = File(dir, DatabaseKey.FILE_NAME)
            val rawDbKey = ByteArray(DatabaseKey.KEY_BYTES) { (it + 1).toByte() }
            writeLegacyV0(dbKeyFile, key, rawDbKey)
            val loadedDbKey = DatabaseKey(dbKeyFile, provider).get(mayCreate = false)
            assertContentEquals(rawDbKey, loadedDbKey)

            // 2. SealedSecret (auto_backup.key)
            val secretFile = File(dir, "auto_backup.key")
            val rawSecret = "super-secret-passphrase".toByteArray(Charsets.UTF_8)
            writeLegacyV0(secretFile, key, rawSecret)
            assertContentEquals(rawSecret, SealedSecret(secretFile, provider).open())

            // 3. FileCardVault (card_vault.bin)
            val card = StoredCard(
                id = "c1",
                bankName = "HDFC Bank",
                cardholderName = "ASHA RAO",
                cardNumber = "4111111111111111",
                expiryMonth = "08",
                expiryYear = "29",
                cvv = "123",
                kind = CardKind.Credit,
                createdAt = LocalDateTime.of(2026, 11, 1, 10, 0),
            )
            val cardFile = File(dir, "card_vault.bin")
            val cardJson = Json.encodeToString(JsonElement.serializer(), JsonArray(listOf(card.toJson()))).toByteArray(Charsets.UTF_8)
            writeLegacyV0(cardFile, key, cardJson)
            val loadedCards = FileCardVault(cardFile, provider).loadCards()
            assertEquals(listOf(card), loadedCards)

            // 4. FilePassVault (pass_vault.bin)
            val pass = StoredPass(
                id = "p1",
                kind = PassKind.Loyalty,
                name = "DMart",
                number = "9876543210",
                format = PassCodeFormat.Code128,
                colorIndex = 0,
                createdAt = LocalDateTime.of(2026, 11, 1, 10, 0),
                updatedAt = LocalDateTime.of(2026, 11, 1, 10, 0),
            )
            val passFile = File(dir, "pass_vault.bin")
            val passJson = Json.encodeToString(JsonElement.serializer(), JsonArray(listOf(pass.toJson()))).toByteArray(Charsets.UTF_8)
            writeLegacyV0(passFile, key, passJson)
            val passVault = FilePassVault(passFile, provider)
            assertEquals(listOf(pass), passVault.load())

            // Saving upgrades to v1 and clear() removes the file cleanly.
            passVault.save(listOf(pass))
            assertTrue(passFile.readBytes().copyOfRange(0, 4).contentEquals(SealedFile.MAGIC_V1))
            assertEquals(listOf(pass), passVault.load())
            passVault.clear()
            assertNull(SealedFile(passFile, provider, purpose = "pass_vault").open())
        } finally {
            dir.deleteRecursively()
        }
    }
}
