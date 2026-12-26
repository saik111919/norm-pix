package com.example.normpix.wallet.vault

import androidx.compose.runtime.Immutable
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID
import java.util.zip.GZIPInputStream
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * What an encrypted vault document or ID card is, as the user picks it. The [key] values are stored in the encrypted vault
 * and backup format, so they never change. [expiryReminderDays] is how many days ahead of expiry the app reminds the user,
 * or null for lifelong IDs that do not expire.
 */
enum class IdentityKind(val key: String, val label: String, val expiryReminderDays: Long?) {
    Pan("pan", "PAN card", null),
    Aadhaar("aadhaar", "Aadhaar", null),
    DrivingLicense("dl", "Driving license", 30L),
    Passport("passport", "Passport", 180L),
    VoterId("voter", "Voter ID", null),
    EmployeeId("employee", "Employee / Student ID", 30L),
    HealthId("health", "Health / Insurance ID", 30L),
    Document("document", "Scanned document", 30L),
    Custom("custom", "Other ID", 30L),
    ;

    companion object {
        fun of(key: String?): IdentityKind = entries.firstOrNull { it.key == key } ?: Custom
    }
}

/**
 * One identity card or scanned document stored in the local encrypted vault ([IdentityVault]), with optional encrypted
 * front/back images and multi-page PDF renders in [VaultMediaStore].
 *
 * Its [toString] deliberately omits [number], [extraFields], [holderName], and [note] so logs and crash reports can never
 * leak sensitive identity details.
 */
@Immutable
data class StoredIdentity(
    val id: String = UUID.randomUUID().toString(),
    val kind: IdentityKind,
    val title: String,
    val holderName: String = "",
    val number: String = "",
    val issuer: String = "",
    val issuedOn: LocalDate? = null,
    val expiry: LocalDate? = null,
    val colorIndex: Int = 0,
    val frontMedia: String? = null,
    val backMedia: String? = null,
    val pageMedia: List<String> = emptyList(),
    val extraFields: Map<String, String> = emptyMap(),
    val note: String = "",
    val createdAt: LocalDateTime,
    val updatedAt: LocalDateTime,
) {
    /** The last four non-whitespace characters of [number], for compact display and accessibility. */
    val ending: String get() = number.filter { !it.isWhitespace() }.takeLast(4)

    /** A masked form of [number] safe to show before the user explicitly reveals the full ID number. */
    val maskedNumber: String
        get() {
            val compact = number.filter { !it.isWhitespace() }
            return when {
                compact.isEmpty() -> ""
                compact.length <= 4 -> "••••"
                compact.length >= 8 -> "•••• •••• ${compact.takeLast(4)}"
                else -> "•••• ${compact.takeLast(4)}"
            }
        }

    /** Every encrypted media blob name referenced by this identity (front, back, and rendered PDF pages). */
    val allMediaNames: List<String> get() = listOfNotNull(frontMedia, backMedia) + pageMedia

    /** True when this entry represents a scanned document rather than a numbered ID card. */
    val isDocumentOnly: Boolean get() = kind == IdentityKind.Document || (pageMedia.isNotEmpty() && number.isBlank())

    override fun toString(): String = "StoredIdentity(id=$id, kind=$kind, title=$title)"

    fun toJson(): JsonObject = buildJsonObject {
        put("id", id)
        put("kind", kind.key)
        put("title", title)
        if (holderName.isNotEmpty()) put("holderName", holderName)
        if (number.isNotEmpty()) put("number", number)
        if (issuer.isNotEmpty()) put("issuer", issuer)
        issuedOn?.let { put("issuedOn", it.toString()) }
        expiry?.let { put("expiry", it.toString()) }
        put("color", colorIndex)
        frontMedia?.takeIf(::isVaultMediaName)?.let { put("frontMedia", it) }
        backMedia?.takeIf(::isVaultMediaName)?.let { put("backMedia", it) }
        val validPages = pageMedia.filter(::isVaultMediaName).take(MAX_PDF_PAGES)
        if (validPages.isNotEmpty()) {
            putJsonArray("pageMedia") { validPages.forEach { add(it) } }
        }
        val validExtras = extraFields.entries
            .filter { it.key.isNotBlank() }
            .take(MAX_EXTRA_FIELDS)
        if (validExtras.isNotEmpty()) {
            putJsonObject("extraFields") { validExtras.forEach { (k, v) -> put(k, v) } }
        }
        if (note.isNotEmpty()) put("note", note)
        put("createdAt", createdAt.toString())
        put("updatedAt", updatedAt.toString())
    }

    companion object {
        const val MAX_TITLE = 50
        const val MAX_HOLDER = 60
        const val MAX_NUMBER = 60
        const val MAX_ISSUER = 50
        const val MAX_NOTE = 250
        const val MAX_PDF_PAGES = 4
        const val MAX_EXTRA_FIELDS = 6

        /** Reads an identity written by the vault or an encrypted backup; unknown future keys are ignored safely. */
        fun fromJson(o: JsonObject): StoredIdentity {
            fun s(key: String) = (o[key] as? JsonPrimitive)?.contentOrNull
            val now = LocalDateTime.now()
            val pages = (o["pageMedia"] as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf(::isVaultMediaName) }
                ?.take(MAX_PDF_PAGES)
                .orEmpty()
            val extras = (o["extraFields"] as? JsonObject)
                ?.entries
                ?.mapNotNull { (k, v) ->
                    val value = (v as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
                    if (k.isBlank()) null else k to value
                }
                ?.take(MAX_EXTRA_FIELDS)
                ?.toMap(LinkedHashMap())
                .orEmpty()
            return StoredIdentity(
                id = s("id") ?: UUID.randomUUID().toString(),
                kind = IdentityKind.of(s("kind")),
                title = s("title").orEmpty(),
                holderName = s("holderName").orEmpty(),
                number = s("number").orEmpty(),
                issuer = s("issuer").orEmpty(),
                issuedOn = s("issuedOn")?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                expiry = s("expiry")?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                colorIndex = (o["color"] as? JsonPrimitive)?.intOrNull ?: 0,
                frontMedia = s("frontMedia")?.takeIf(::isVaultMediaName),
                backMedia = s("backMedia")?.takeIf(::isVaultMediaName),
                pageMedia = pages,
                extraFields = extras,
                note = s("note").orEmpty(),
                createdAt = s("createdAt")?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() } ?: now,
                updatedAt = s("updatedAt")?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() } ?: now,
            )
        }
    }
}

private val vaultMediaNameRegex = Regex("""^vm-[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.bin$""")
private const val VAULT_MEDIA_NAME_LENGTH = 43

/** True only for a strictly formatted lowercase UUID vault media filename (`vm-<uuid>.bin`) with zero path components. */
fun isVaultMediaName(name: String): Boolean = name.length == VAULT_MEDIA_NAME_LENGTH && vaultMediaNameRegex.matches(name)

/** Generates a fresh random encrypted vault media filename matching [isVaultMediaName]. */
fun newVaultMediaName(): String = "vm-${UUID.randomUUID().toString().lowercase()}.bin"

/** What is wrong with an identity entry before saving; null when it is valid. */
fun StoredIdentity.fault(): String? = when {
    title.isBlank() -> "Give this ID or document a title."
    title.trim().length > StoredIdentity.MAX_TITLE -> "Keep the title to ${StoredIdentity.MAX_TITLE} characters."
    holderName.trim().length > StoredIdentity.MAX_HOLDER -> "Keep the holder's name to ${StoredIdentity.MAX_HOLDER} characters."
    number.length > StoredIdentity.MAX_NUMBER -> "Keep the number to ${StoredIdentity.MAX_NUMBER} characters."
    issuer.trim().length > StoredIdentity.MAX_ISSUER -> "Keep the issuer to ${StoredIdentity.MAX_ISSUER} characters."
    note.length > StoredIdentity.MAX_NOTE -> "Keep the note to ${StoredIdentity.MAX_NOTE} characters."
    pageMedia.size > StoredIdentity.MAX_PDF_PAGES -> "Attach at most ${StoredIdentity.MAX_PDF_PAGES} PDF pages."
    extraFields.size > StoredIdentity.MAX_EXTRA_FIELDS -> "Keep at most ${StoredIdentity.MAX_EXTRA_FIELDS} extra fields."
    frontMedia != null && !isVaultMediaName(frontMedia) -> "Front attachment has an invalid media reference."
    backMedia != null && !isVaultMediaName(backMedia) -> "Back attachment has an invalid media reference."
    pageMedia.any { !isVaultMediaName(it) } -> "A PDF page has an invalid media reference."
    else -> null
}

/**
 * Adds [incoming] to [existing] without replacing or duplicating entries already present (matched by [StoredIdentity.id]
 * or by `(kind, title, normalized number)`). Returns the new identities to add paired with the number skipped as duplicates.
 */
fun mergeIdentities(
    existing: List<StoredIdentity>,
    incoming: List<StoredIdentity>,
): Pair<List<StoredIdentity>, Int> {
    val ids = existing.mapTo(HashSet()) { it.id }
    val keys = existing.mapTo(HashSet()) { sameIdentityKey(it) }
    val added = mutableListOf<StoredIdentity>()
    var already = 0
    for (identity in incoming) {
        val key = sameIdentityKey(identity)
        if (identity.id in ids || key in keys) {
            already++
        } else {
            added += identity
            ids += identity.id
            keys += key
        }
    }
    return added to already
}

private fun sameIdentityKey(identity: StoredIdentity): String =
    identity.kind.key + "|" +
        identity.title.trim().lowercase() + "|" +
        identity.number.filter { !it.isWhitespace() }.uppercase()

// ================================================================================================ Indian ID helpers

private val panExactRegex = Regex("""^[A-Z]{5}[0-9]{4}[A-Z]$""")
private val panSearchRegex = Regex("""(?<![A-Z0-9])([A-Z]{5}[0-9]{4}[A-Z])(?![A-Z0-9])""")
private val aadhaarSearchRegex = Regex("""(?<!\d)([2-9]\d{3}[\s-]?\d{4}[\s-]?\d{4})(?!\d)""")
private val dobSearchRegex = Regex("""(?<!\d)(\d{2}[/-]\d{2}[/-]\d{4})(?!\d)""")
private val nameLabelRegex = Regex("""(?i)^(?:name|holder(?:'s)?\s*name)\s*[:\-]?\s*(.*)$""")
private val secureQrVersionRegex = Regex("""^V\d+$""", RegexOption.IGNORE_CASE)

/** Dihedral group D5 multiplication table used by the Verhoeff checksum algorithm. */
private val VERHOEFF_D = arrayOf(
    intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9),
    intArrayOf(1, 2, 3, 4, 0, 6, 7, 8, 9, 5),
    intArrayOf(2, 3, 4, 0, 1, 7, 8, 9, 5, 6),
    intArrayOf(3, 4, 0, 1, 2, 8, 9, 5, 6, 7),
    intArrayOf(4, 0, 1, 2, 3, 9, 5, 6, 7, 8),
    intArrayOf(5, 9, 8, 7, 6, 0, 4, 3, 2, 1),
    intArrayOf(6, 5, 9, 8, 7, 1, 0, 4, 3, 2),
    intArrayOf(7, 6, 5, 9, 8, 2, 1, 0, 4, 3),
    intArrayOf(8, 7, 6, 5, 9, 3, 2, 1, 0, 4),
    intArrayOf(9, 8, 7, 6, 5, 4, 3, 2, 1, 0),
)

/** Position-dependent permutation table (period 8) used by the Verhoeff checksum algorithm. */
private val VERHOEFF_P = arrayOf(
    intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9),
    intArrayOf(1, 5, 7, 6, 2, 8, 3, 0, 9, 4),
    intArrayOf(5, 8, 0, 3, 7, 9, 6, 1, 4, 2),
    intArrayOf(8, 9, 1, 6, 0, 4, 3, 5, 2, 7),
    intArrayOf(9, 4, 5, 3, 1, 2, 6, 8, 7, 0),
    intArrayOf(4, 2, 8, 6, 5, 7, 3, 9, 0, 1),
    intArrayOf(2, 7, 9, 3, 8, 0, 6, 4, 1, 5),
    intArrayOf(7, 0, 4, 6, 9, 1, 3, 2, 5, 8),
)

/** Inverse table in D5 (`VERHOEFF_D[x][VERHOEFF_INV[x]] == 0`). */
private val VERHOEFF_INV = intArrayOf(0, 4, 3, 2, 1, 5, 6, 7, 8, 9)

private const val MAX_SECURE_QR_BYTES = 65_536
private const val MAX_SECURE_QR_DIGITS = 20_000
private const val SECURE_QR_DELIMITER: Byte = 0xFF.toByte()

/** True when [input] (trimmed, case-insensitive) matches the Indian PAN format `AAAAA9999A`. */
fun isValidPan(input: String): Boolean = panExactRegex.matches(input.trim().uppercase())

/**
 * True when [input] (ignoring spaces and hyphens) is a 12-digit Indian Aadhaar number starting with `'2'..'9'` whose
 * trailing digit satisfies the genuine Verhoeff checksum.
 */
fun isValidAadhaarVerhoeff(input: String): Boolean {
    val digits = input.filter { !it.isWhitespace() && it != '-' }
    if (digits.length != 12) return false
    if (digits[0] !in '2'..'9') return false
    var c = 0
    for (i in digits.indices) {
        val ch = digits[digits.length - 1 - i]
        if (ch !in '0'..'9') return false
        c = VERHOEFF_D[c][VERHOEFF_P[i % 8][ch - '0']]
    }
    return VERHOEFF_INV[c] == 0
}

/** Structured identity fields parsed locally from OCR text or a UIDAI Secure QR payload. */
data class ParsedIdDetails(
    val kind: IdentityKind,
    val number: String,
    val holderName: String = "",
    val dob: String = "",
) {
    override fun toString(): String = "ParsedIdDetails(kind=$kind)"
}

/**
 * Scans OCR [text] for an Indian PAN (`AAAAA9999A`) or a Verhoeff-valid 12-digit Aadhaar number, along with an optional
 * date of birth and explicitly labelled holder name. Returns null when neither is recognised.
 */
fun parseIndianIdText(text: String): ParsedIdDetails? {
    if (text.isBlank()) return null
    val dob = dobSearchRegex.find(text)?.groupValues?.get(1).orEmpty()
    val holderName = extractLabeledName(text)

    panSearchRegex.find(text.uppercase())?.groupValues?.get(1)?.let { pan ->
        if (isValidPan(pan)) {
            return ParsedIdDetails(
                kind = IdentityKind.Pan,
                number = pan,
                holderName = holderName,
                dob = dob,
            )
        }
    }

    for (match in aadhaarSearchRegex.findAll(text)) {
        val candidate = match.groupValues[1]
        if (isValidAadhaarVerhoeff(candidate)) {
            val digits = candidate.filter { it in '0'..'9' }
            val formatted = "${digits.substring(0, 4)} ${digits.substring(4, 8)} ${digits.substring(8, 12)}"
            return ParsedIdDetails(
                kind = IdentityKind.Aadhaar,
                number = formatted,
                holderName = holderName,
                dob = dob,
            )
        }
    }

    return null
}

/**
 * Pure offline decoder for UIDAI Secure QR numeric payloads (both standard and `V2`-prefixed formats).
 *
 * Converts the base-10 [numericPayload] into unsigned bytes via [BigInteger], inflates GZIP with a strict
 * 65,536-byte (64 KiB) output cap to block zip bombs, and parses the leading `0xFF`-delimited fields into a masked
 * last-4 reference (`"•••• •••• XXXX"`), holder name, and DOB. Returns null gracefully on any malformed or oversized input.
 */
fun parseSecureAadhaarQr(numericPayload: String): ParsedIdDetails? {
    val digits = numericPayload.trim()
    if (digits.isEmpty() || digits.length > MAX_SECURE_QR_DIGITS) return null
    if (!digits.all { it in '0'..'9' }) return null

    val signed = try {
        BigInteger(digits).toByteArray()
    } catch (_: Exception) {
        return null
    }
    val compressed = if (signed.size > 1 && signed[0] == 0.toByte()) {
        signed.copyOfRange(1, signed.size)
    } else {
        signed
    }
    if (compressed.size < 10 || compressed[0] != 0x1F.toByte() || compressed[1] != 0x8B.toByte()) {
        return null
    }

    val decompressed = inflateBoundedGzip(compressed, MAX_SECURE_QR_BYTES) ?: return null
    return try {
        val fields = splitQrFields(decompressed, maxFields = 6)
        val offset = if (fields.isNotEmpty() && secureQrVersionRegex.matches(fields[0])) 1 else 0
        if (fields.size < offset + 4) return null

        val indicator = fields[offset]
        if (indicator !in setOf("0", "1", "2", "3")) return null

        val referenceId = fields[offset + 1]
        if (referenceId.length < 4) return null
        val last4 = referenceId.substring(0, 4)
        if (!last4.all { it in '0'..'9' }) return null

        val name = fields[offset + 2].trim()
        if (name.isBlank() || hasUnsafeChars(name)) return null

        val dob = fields[offset + 3].trim()
        if (hasUnsafeChars(dob)) return null

        ParsedIdDetails(
            kind = IdentityKind.Aadhaar,
            number = "•••• •••• $last4",
            holderName = name.take(StoredIdentity.MAX_HOLDER),
            dob = dob,
        )
    } finally {
        decompressed.fill(0)
    }
}

private fun inflateBoundedGzip(compressed: ByteArray, maxBytes: Int): ByteArray? = try {
    GZIPInputStream(ByteArrayInputStream(compressed)).use { gz ->
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        var total = 0
        while (true) {
            val read = gz.read(buf)
            if (read < 0) break
            total += read
            if (total > maxBytes) return null
            out.write(buf, 0, read)
        }
        out.toByteArray()
    }
} catch (_: Exception) {
    null
}

private fun splitQrFields(bytes: ByteArray, maxFields: Int): List<String> {
    val fields = ArrayList<String>(maxFields)
    var start = 0
    for (i in bytes.indices) {
        if (bytes[i] == SECURE_QR_DELIMITER) {
            fields += String(bytes, start, i - start, Charsets.UTF_8)
            start = i + 1
            if (fields.size >= maxFields) return fields
        }
    }
    if (fields.size < maxFields && start <= bytes.size) {
        fields += String(bytes, start, bytes.size - start, Charsets.UTF_8)
    }
    return fields
}

private fun hasUnsafeChars(text: String): Boolean = text.any { ch -> ch < ' ' || ch == '\uFFFD' }

private fun extractLabeledName(text: String): String {
    val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
    for (i in lines.indices) {
        val match = nameLabelRegex.matchEntire(lines[i]) ?: continue
        val inline = match.groupValues[1].trim()
        val candidate = if (inline.isNotEmpty()) inline else lines.getOrNull(i + 1).orEmpty()
        if (isPlausibleName(candidate)) return candidate.take(StoredIdentity.MAX_HOLDER)
    }
    return ""
}

private fun isPlausibleName(value: String): Boolean {
    if (value.length !in 2..StoredIdentity.MAX_HOLDER) return false
    if (value.any { it.isDigit() }) return false
    if (value.count { it.isLetter() } < 2) return false
    val upper = value.uppercase()
    val banned = listOf(
        "INCOME TAX",
        "GOVERNMENT",
        "GOVT",
        "PERMANENT ACCOUNT",
        "INDIA",
        "FATHER",
        "SIGNATURE",
        "AADHAAR",
        "UNIQUE IDENTIFICATION",
    )
    return banned.none { it in upper }
}
