package com.example.normpix.wallet

import com.example.normpix.wallet.passes.StoredPass
import com.example.normpix.wallet.vault.StoredIdentity
import java.security.SecureRandom
import java.time.LocalDateTime
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/**
 * Saved cards as a file of their own, to move them to another phone or keep a copy: separate from the finance backup, which
 * never carries card numbers. A card file carries everything a card has - number, expiry, CVV where one is kept - so it is always encrypted,
 * with a password the user chooses: AES-256-GCM under a key drawn from the password by PBKDF2-HMAC-SHA256.
 *
 * The file is JSON: `{"format": "normpix-cards", "version": 1, "kdf": ..., "iterations": n, "salt": b64, "iv": b64,
 * "data": b64}`, where `data` is the ciphertext (with its tag) of `{"exportedAt": ..., "cards": [card, ...]}`. Only the
 * format, version and key parameters are readable without the password; how many cards there are is not.
 *
 * Version 2 (2026-11-19) also carries the Wallet's loyalty, membership and gift cards: `"passes": [pass, ...]` beside the cards. A
 * file is written as version 2 only when it has any, so a file of cards alone is exactly what it always was and an older NormPix
 * still opens it; one with passes is refused by an older NormPix ("made by a newer NormPix") rather than opened without them.
 *
 * Version 3 also carries the encrypted identity vault's metadata records: `"identities": [identity, ...]` beside the cards and
 * passes. A file is written as version 1 when it has only payment cards, version 2 when it has passes without identities, and
 * version 3 only when it has identities. The header bound into the encryption names the file's own version so downgrade tampering
 * fails authentication cleanly.
 */
object CardsTransfer {
    const val FORMAT = "normpix-cards"
    const val VERSION = 3

    /** The version a file of cards alone is written as: the first one, which every NormPix opens. */
    private const val CARDS_ONLY_VERSION = 1

    /** The version a file with loyalty/gift cards (and no identity records) is written as. */
    private const val PASSES_VERSION = 2

    /** The shortest password a card file may be locked with. */
    const val MIN_PASSWORD = com.example.normpix.storage.PasswordKdf.MIN_PASSWORD

    /** PBKDF2 rounds for a new file: slow enough to make guessing expensive, quick enough on a phone (well under a second). */
    const val ITERATIONS = com.example.normpix.storage.PasswordKdf.ITERATIONS

    /** What a file may ask for: a file is read with the rounds it says, but never so few they protect nothing or so many that reading hangs. */
    private val ITERATIONS_ALLOWED = 10_000..5_000_000

    private const val KDF = "PBKDF2WithHmacSHA256"
    private const val CIPHER = "AES/GCM/NoPadding"
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val KEY_BITS = 256

    /** The cards - plus optional loyalty/gift cards ([passes]) and identity records ([identities]) - locked with [password]. */
    fun encode(
        cards: List<StoredCard>,
        password: CharArray,
        exportedAt: LocalDateTime,
        random: SecureRandom = SecureRandom(),
        iterations: Int = ITERATIONS,
        passes: List<StoredPass> = emptyList(),
        identities: List<StoredIdentity> = emptyList(),
    ): String {
        val version = when {
            identities.isNotEmpty() -> VERSION
            passes.isNotEmpty() -> PASSES_VERSION
            else -> CARDS_ONLY_VERSION
        }
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val clear = Json.encodeToString(
            JsonElement.serializer(),
            buildJsonObject {
                put("exportedAt", exportedAt.toString())
                put("cards", JsonArray(cards.map { it.toJson() }))
                if (passes.isNotEmpty()) put("passes", JsonArray(passes.map { it.toJson() }))
                if (identities.isNotEmpty()) put("identities", JsonArray(identities.map { it.toJson() }))
            },
        ).toByteArray(Charsets.UTF_8)
        val sealed = try {
            val cipher = Cipher.getInstance(CIPHER)
            cipher.init(Cipher.ENCRYPT_MODE, key(password, salt, iterations), GCMParameterSpec(TAG_BITS, iv))
            cipher.updateAAD(header(version, iterations).toByteArray(Charsets.UTF_8))
            cipher.doFinal(clear)
        } finally {
            clear.fill(0)
        }
        val b64 = Base64.getEncoder()
        return Json.encodeToString(
            JsonElement.serializer(),
            buildJsonObject {
                put("format", FORMAT)
                put("version", version)
                put("kdf", KDF)
                put("iterations", iterations)
                put("salt", b64.encodeToString(salt))
                put("iv", b64.encodeToString(iv))
                put("data", b64.encodeToString(sealed))
            },
        )
    }

    /** What reading a card file came to. */
    sealed interface Result {
        data class Cards(
            val cards: List<StoredCard>,
            val exportedAt: LocalDateTime?,
            val passes: List<StoredPass> = emptyList(),
            val identities: List<StoredIdentity> = emptyList(),
        ) : Result

        /** The password doesn't open it (or the file was changed since it was written: the two can't be told apart). */
        data object WrongPassword : Result

        /** Not a card file NormPix can read; [reason] says why, for the user. */
        data class Invalid(val reason: String) : Result
    }

    /** True when [text] looks like a card file at all, before any password is asked for. */
    fun isCardFile(text: String): Boolean = fileVersion(text) != null

    /** The version declared by [text] when it is a NormPix cards file, or null otherwise (readable without the password). */
    fun fileVersion(text: String): Int? = runCatching {
        val root = Json.parseToJsonElement(text) as? JsonObject ?: return null
        if ((root["format"] as? JsonPrimitive)?.takeIf { it.isString }?.content != FORMAT) return null
        (root["version"] as? JsonPrimitive)?.intOrNull
    }.getOrNull()

    fun decode(text: String, password: CharArray): Result {
        val root = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull()
            ?: return Result.Invalid("This file isn't a NormPix cards file.")
        fun field(name: String) = (root[name] as? JsonPrimitive)?.takeIf { it.isString }?.content
        if (field("format") != FORMAT) return Result.Invalid("This file isn't a NormPix cards file.")
        val version = (root["version"] as? JsonPrimitive)?.intOrNull
        if (version == null || version < 1 || version > VERSION) return Result.Invalid("This cards file was made by a newer NormPix. Update the app to open it.")
        if (field("kdf") != KDF) return Result.Invalid("This cards file is locked in a way NormPix can't open.")
        val iterations = (root["iterations"] as? JsonPrimitive)?.intOrNull?.takeIf { it in ITERATIONS_ALLOWED }
            ?: return Result.Invalid("This cards file is damaged.")
        val b64 = Base64.getDecoder()
        val salt = field("salt")?.let { runCatching { b64.decode(it) }.getOrNull() }
        val iv = field("iv")?.let { runCatching { b64.decode(it) }.getOrNull() }
        val data = field("data")?.let { runCatching { b64.decode(it) }.getOrNull() }
        if (salt == null || salt.size < 8 || iv == null || iv.size != IV_BYTES || data == null || data.size <= TAG_BITS / 8) {
            return Result.Invalid("This cards file is damaged.")
        }
        val clear = try {
            val cipher = Cipher.getInstance(CIPHER)
            cipher.init(Cipher.DECRYPT_MODE, key(password, salt, iterations), GCMParameterSpec(TAG_BITS, iv))
            cipher.updateAAD(header(version, iterations).toByteArray(Charsets.UTF_8))
            cipher.doFinal(data)
        } catch (_: AEADBadTagException) {
            return Result.WrongPassword
        } catch (_: Exception) {
            return Result.Invalid("This cards file is damaged.")
        }
        return try {
            val content = Json.parseToJsonElement(clear.toString(Charsets.UTF_8)) as JsonObject
            val cards = (content["cards"] as JsonArray).map { StoredCard.fromJson(it as JsonObject) }
            val exportedAt = (content["exportedAt"] as? JsonPrimitive)?.content?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }
            // Only in a version 2+ file, and only when it has any.
            val passes = (content["passes"] as? JsonArray)?.map { StoredPass.fromJson(it as JsonObject) }.orEmpty()
            // Only in a version 3+ file, and only when it has any.
            val identities = (content["identities"] as? JsonArray)?.map { StoredIdentity.fromJson(it as JsonObject) }.orEmpty()
            Result.Cards(cards, exportedAt, passes, identities)
        } catch (_: Exception) {
            Result.Invalid("This cards file is damaged.")
        } finally {
            clear.fill(0)
        }
    }

    /**
     * What the cards file says about how it is locked, bound into the encryption: a file whose rounds were changed after it
     * was written fails to open rather than open with weaker protection than it was made with.
     */
    private fun header(version: Int, iterations: Int) = "$FORMAT/$version/$KDF/$iterations"

    private fun key(password: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec =
        com.example.normpix.storage.PasswordKdf.deriveAesKey(password, salt, iterations)

    /**
     * What adding [incoming] to [existing] does: the cards that are new, and how many were already there. [refused]: nothing
     * was added because "Store cards" is off (Settings > Wallet & Cards); the file is not looked at.
     */
    data class Merge(val added: List<StoredCard>, val alreadyThere: Int, val refused: Boolean = false) {
        fun applyTo(existing: List<StoredCard>): List<StoredCard> = existing + added
    }

    /**
     * Adds [incoming] to [existing] without ever replacing or duplicating a card: one already saved - the same card (by id),
     * or the same number with the same expiry - is left as it is, and counted in [Merge.alreadyThere].
     *
     * Under [policy] (the card settings): with cards not stored nothing is added and the result is [Merge.refused]; with CVVs
     * not kept every card added comes without its CVV. Both apply whatever the file holds, so a file made on a phone that
     * keeps CVVs can't put them on one that doesn't.
     */
    fun merge(existing: List<StoredCard>, incoming: List<StoredCard>, policy: CardsPolicy = CardsPolicy.Unrestricted): Merge {
        if (!policy.storeCards) return Merge(emptyList(), 0, refused = true)
        val ids = existing.mapTo(HashSet()) { it.id }
        val numbers = existing.mapTo(HashSet()) { sameCardKey(it) }
        val added = mutableListOf<StoredCard>()
        var already = 0
        for (card in incoming) {
            val key = sameCardKey(card)
            if (card.id in ids || key in numbers) {
                already++
            } else {
                added += policy.shape(card)
                ids += card.id
                numbers += key
            }
        }
        return Merge(added, already)
    }

    private fun sameCardKey(card: StoredCard) =
        card.cardNumber.filter(Char::isDigit) + "|" + card.expiryMonth.trim().trimStart('0') + "/" + card.expiryYear.trim().takeLast(2)
}
