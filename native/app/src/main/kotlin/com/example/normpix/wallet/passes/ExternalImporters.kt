package com.example.normpix.wallet.passes

import com.example.normpix.backup.AppBackupArchive
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/*
 * Offline importers for loyalty, membership and gift cards from other wallets:
 * Apple Wallet (.pkpass and .pkpasses bundles), Catima (.zip and .csv), and generic CSV / JSON files.
 *
 * Strictly offline: zero network calls. Online-update fields in .pkpass (`webServiceURL` and `authenticationToken`) are
 * explicitly ignored and never stored. Zip archives are defended against path traversal ([AppBackupArchive.isUnsafeName])
 * and zip bombs (entry count, per-text-entry byte cap, and total decompressed archive byte cap).
 */

/** Maximum entries allowed across a zip archive (including nested .pkpass bundles). */
const val MAX_ZIP_ENTRIES = 128

/** Maximum size of a single JSON or CSV entry / file: 2 MiB. */
const val MAX_TEXT_ENTRY_BYTES = 2 * 1024 * 1024

/** Maximum total decompressed bytes read across an entire zip archive: 16 MiB. */
const val MAX_ARCHIVE_BYTES = 16 * 1024 * 1024

private const val MAX_NESTED_DEPTH = 2
private const val MAX_PIN_LENGTH = 16
private const val PASS_PALETTE_SIZE = 6

/** What an external import parsed and is ready to add to the passes vault. */
data class PassImportPreview(
    val sourceName: String,
    val passes: List<StoredPass>,
    val skipped: Int,
    val warnings: List<String> = emptyList(),
)

/** The outcome of parsing an external pass file before the user confirms saving it. */
sealed interface PassImportResult {
    data class Ready(val preview: PassImportPreview) : PassImportResult

    data class Failed(val reason: String) : PassImportResult
}

private class ArchiveBudget(var entries: Int = 0, var totalBytes: Long = 0L) {
    fun countEntry() {
        entries++
        if (entries > MAX_ZIP_ENTRIES) {
            throw ArchiveRejectedException("Archive has too many entries (limit $MAX_ZIP_ENTRIES).")
        }
    }

    fun addBytes(count: Int) {
        totalBytes += count
        if (totalBytes > MAX_ARCHIVE_BYTES) {
            throw ArchiveRejectedException("Archive is too large when unpacked (limit 16 MiB).")
        }
    }
}

private class ArchiveRejectedException(val reason: String) : IOException(reason)

private val permissiveJson = Json { ignoreUnknownKeys = true; isLenient = true }

/** True when [bytes] starts with the standard ZIP local-file-header magic (`PK\u0003\u0004`). */
internal fun isZipBytes(bytes: ByteArray): Boolean =
    bytes.size >= 4 &&
        bytes[0] == 'P'.code.toByte() &&
        bytes[1] == 'K'.code.toByte() &&
        bytes[2] == 3.toByte() &&
        bytes[3] == 4.toByte()

/**
 * Parses passes from raw file [bytes] named [fileName], detecting ZIP archives (`.pkpass`, `.pkpasses`, Catima `.zip`),
 * JSON, Catima CSV, and generic CSV automatically. Strictly offline.
 */
fun importPassesFromBytes(
    fileName: String,
    bytes: ByteArray,
    now: LocalDateTime = LocalDateTime.now(),
): PassImportResult {
    if (bytes.isEmpty()) return PassImportResult.Failed("That file is empty.")
    val lower = fileName.lowercase(Locale.ROOT)
    val looksArchive = isZipBytes(bytes) ||
        lower.endsWith(".pkpass") ||
        lower.endsWith(".pkpasses") ||
        lower.endsWith(".zip")
    if (looksArchive) return importZipArchive(fileName, bytes, now)
    if (bytes.size > MAX_TEXT_ENTRY_BYTES) {
        return PassImportResult.Failed("That file is too large to import (limit 2 MiB).")
    }
    val text = bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")
    val trimmed = text.trimStart()
    if (trimmed.isEmpty()) return PassImportResult.Failed("That file is empty.")
    if (trimmed.startsWith("{") || trimmed.startsWith("[") || lower.endsWith(".json")) {
        return importGenericJson(text, fileName, now)
    }
    return if (looksLikeCatimaCsv(text)) {
        importCatimaCsv(text, fileName, now)
    } else {
        importGenericCsv(text, fileName, now)
    }
}

/**
 * Parses a ZIP-based pass container: a single `.pkpass` with `pass.json`, a `.pkpasses` bundle with nested `*.pkpass`
 * archives, a Catima `.zip` containing `catima.csv` (or any `*.csv`), or a ZIP carrying pass JSON.
 */
fun importZipArchive(
    fileName: String,
    bytes: ByteArray,
    now: LocalDateTime = LocalDateTime.now(),
): PassImportResult {
    if (!isZipBytes(bytes)) {
        return PassImportResult.Failed("That file isn't a valid ZIP or pass archive.")
    }
    return runArchiveRead {
        readZipArchive(fileName, bytes, now, ArchiveBudget(), depth = 0)
    }
}

/** Parses a single Apple Wallet `.pkpass` archive from [bytes], ignoring `webServiceURL` and `authenticationToken`. */
fun importPkpassBytes(
    fileName: String,
    bytes: ByteArray,
    now: LocalDateTime = LocalDateTime.now(),
): PassImportResult {
    if (!isZipBytes(bytes)) {
        return PassImportResult.Failed("That file isn't a valid .pkpass archive.")
    }
    return runArchiveRead {
        readPkpassArchive(fileName, bytes, now, ArchiveBudget(), depth = 0)
    }
}

private inline fun runArchiveRead(block: () -> PassImportResult): PassImportResult = try {
    block()
} catch (e: ArchiveRejectedException) {
    PassImportResult.Failed(e.reason)
} catch (_: ZipException) {
    PassImportResult.Failed("Couldn't open that archive. It may be corrupted or password-protected.")
} catch (_: IOException) {
    PassImportResult.Failed("Couldn't read that archive.")
}

private fun readZipArchive(
    fileName: String,
    bytes: ByteArray,
    now: LocalDateTime,
    budget: ArchiveBudget,
    depth: Int,
): PassImportResult {
    var rootPassJson: String? = null
    var fallbackPassJson: String? = null
    val nestedPkpasses = mutableListOf<Pair<String, ByteArray>>()
    val csvEntries = mutableListOf<Pair<String, String>>()
    val jsonEntries = mutableListOf<Pair<String, String>>()

    ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
        while (true) {
            val entry = zip.nextEntry ?: break
            budget.countEntry()
            val name = entry.name
            if (AppBackupArchive.isUnsafeName(name)) {
                throw ArchiveRejectedException("Archive rejected: unsafe entry path.")
            }
            if (entry.isDirectory) continue
            val base = name.substringAfterLast('/')
            if (name.startsWith("__MACOSX/") || base.startsWith("._")) {
                drainEntry(zip, budget)
                continue
            }
            val lower = name.lowercase(Locale.ROOT)
            val lowerBase = base.lowercase(Locale.ROOT)
            when {
                lower == "pass.json" -> rootPassJson = readTextEntry(zip, budget)
                lowerBase == "pass.json" && fallbackPassJson == null -> fallbackPassJson = readTextEntry(zip, budget)
                lower.endsWith(".pkpass") -> nestedPkpasses += name to readEntryBytes(zip, MAX_ARCHIVE_BYTES, budget)
                lower.endsWith(".csv") -> csvEntries += name to readTextEntry(zip, budget)
                lower.endsWith(".json") && lowerBase != "manifest.json" -> jsonEntries += name to readTextEntry(zip, budget)
                else -> drainEntry(zip, budget)
            }
        }
    }

    val passJson = rootPassJson ?: fallbackPassJson
    if (passJson != null) {
        return parsePkpassJson(passJson, fileName, now)
    }

    if (nestedPkpasses.isNotEmpty()) {
        if (depth + 1 >= MAX_NESTED_DEPTH) {
            throw ArchiveRejectedException("Archive nests too many archives inside one another.")
        }
        val passes = mutableListOf<StoredPass>()
        var skipped = 0
        val warnings = LinkedHashSet<String>()
        for ((nestedName, nestedBytes) in nestedPkpasses) {
            if (!isZipBytes(nestedBytes)) {
                skipped++
                continue
            }
            when (val res = readPkpassArchive(nestedName, nestedBytes, now, budget, depth + 1)) {
                is PassImportResult.Ready -> {
                    passes += res.preview.passes
                    skipped += res.preview.skipped
                    warnings += res.preview.warnings
                }
                is PassImportResult.Failed -> skipped++
            }
        }
        return if (passes.isNotEmpty()) {
            PassImportResult.Ready(PassImportPreview(fileName, passes, skipped, warnings.toList()))
        } else {
            PassImportResult.Failed("No valid passes were found in $fileName.")
        }
    }

    if (csvEntries.isNotEmpty()) {
        val ordered = csvEntries.sortedByDescending { it.first.substringAfterLast('/').equals("catima.csv", ignoreCase = true) }
        val passes = mutableListOf<StoredPass>()
        var skipped = 0
        val warnings = LinkedHashSet<String>()
        for ((csvName, csvText) in ordered) {
            val res = if (csvName.substringAfterLast('/').equals("catima.csv", ignoreCase = true) || looksLikeCatimaCsv(csvText)) {
                importCatimaCsv(csvText, csvName, now)
            } else {
                importGenericCsv(csvText, csvName, now)
            }
            when (res) {
                is PassImportResult.Ready -> {
                    passes += res.preview.passes
                    skipped += res.preview.skipped
                    warnings += res.preview.warnings
                }
                is PassImportResult.Failed -> Unit
            }
        }
        return if (passes.isNotEmpty()) {
            PassImportResult.Ready(PassImportPreview(fileName, passes, skipped, warnings.toList()))
        } else {
            PassImportResult.Failed("No valid passes were found in $fileName.")
        }
    }

    if (jsonEntries.isNotEmpty()) {
        val passes = mutableListOf<StoredPass>()
        var skipped = 0
        val warnings = LinkedHashSet<String>()
        for ((jsonName, jsonText) in jsonEntries) {
            when (val res = importGenericJson(jsonText, jsonName, now)) {
                is PassImportResult.Ready -> {
                    passes += res.preview.passes
                    skipped += res.preview.skipped
                    warnings += res.preview.warnings
                }
                is PassImportResult.Failed -> Unit
            }
        }
        return if (passes.isNotEmpty()) {
            PassImportResult.Ready(PassImportPreview(fileName, passes, skipped, warnings.toList()))
        } else {
            PassImportResult.Failed("No valid passes were found in $fileName.")
        }
    }

    return PassImportResult.Failed("No pass data was found in $fileName.")
}

private fun readPkpassArchive(
    fileName: String,
    bytes: ByteArray,
    now: LocalDateTime,
    budget: ArchiveBudget,
    depth: Int,
): PassImportResult {
    if (depth >= MAX_NESTED_DEPTH) {
        throw ArchiveRejectedException("Archive nests too many archives inside one another.")
    }
    var rootPassJson: String? = null
    var fallbackPassJson: String? = null
    ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
        while (true) {
            val entry = zip.nextEntry ?: break
            budget.countEntry()
            val name = entry.name
            if (AppBackupArchive.isUnsafeName(name)) {
                throw ArchiveRejectedException("Archive rejected: unsafe entry path.")
            }
            if (entry.isDirectory) continue
            val base = name.substringAfterLast('/')
            if (name.startsWith("__MACOSX/") || base.startsWith("._")) {
                drainEntry(zip, budget)
                continue
            }
            when {
                name.equals("pass.json", ignoreCase = true) -> rootPassJson = readTextEntry(zip, budget)
                base.equals("pass.json", ignoreCase = true) && fallbackPassJson == null -> fallbackPassJson = readTextEntry(zip, budget)
                else -> drainEntry(zip, budget)
            }
        }
    }
    val json = rootPassJson ?: fallbackPassJson
        ?: return PassImportResult.Failed("No pass.json was found in $fileName.")
    return parsePkpassJson(json, fileName, now)
}

private fun readTextEntry(input: InputStream, budget: ArchiveBudget): String =
    readEntryBytes(input, MAX_TEXT_ENTRY_BYTES, budget).toString(Charsets.UTF_8).removePrefix("\uFEFF")

private fun readEntryBytes(input: InputStream, entryLimit: Int, budget: ArchiveBudget): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(8 * 1024)
    var entryBytes = 0L
    while (true) {
        val read = input.read(buffer)
        if (read < 0) break
        entryBytes += read
        if (entryBytes > entryLimit) {
            throw ArchiveRejectedException("An entry in this archive is too large to import (limit ${entryLimit / (1024 * 1024)} MiB).")
        }
        budget.addBytes(read)
        out.write(buffer, 0, read)
    }
    return out.toByteArray()
}

private fun drainEntry(input: InputStream, budget: ArchiveBudget) {
    val buffer = ByteArray(8 * 1024)
    while (true) {
        val read = input.read(buffer)
        if (read < 0) break
        budget.addBytes(read)
    }
}

// ============================================================================================ Apple Wallet .pkpass

private fun parsePkpassJson(text: String, sourceName: String, now: LocalDateTime): PassImportResult {
    val element = runCatching { permissiveJson.parseToJsonElement(text) }.getOrNull()
        ?: return PassImportResult.Failed("Couldn't read pass.json in $sourceName.")
    val obj = element as? JsonObject
        ?: return PassImportResult.Failed("pass.json in $sourceName isn't a pass object.")
    val warnings = mutableListOf<String>()
    val pass = pkpassObjectToStoredPass(obj, sourceName, now, warnings)
        ?: return PassImportResult.Failed("No card number or barcode was found in $sourceName.")
    return PassImportResult.Ready(PassImportPreview(sourceName, listOf(pass), skipped = 0, warnings = warnings))
}

private fun pkpassObjectToStoredPass(
    obj: JsonObject,
    sourceName: String,
    now: LocalDateTime,
    warnings: MutableList<String>,
): StoredPass? {
    // Explicitly ignore webServiceURL and authenticationToken: NormPix is strictly offline and never contacts pass servers.
    if ("webServiceURL" in obj || "authenticationToken" in obj) {
        warnings += "Online pass updates were ignored; NormPix stays offline."
    }

    val logoText = obj.string("logoText").orEmpty().trim()
    val orgName = obj.string("organizationName").orEmpty().trim()
    val description = obj.string("description").orEmpty().trim()
    val fallbackTitle = sourceName.substringAfterLast('/').substringBeforeLast('.').trim()
    val rawName = logoText.ifBlank { orgName.ifBlank { description.ifBlank { fallbackTitle } } }

    val barcodeObj = firstPkpassBarcode(obj)
    val barcodeMessage = barcodeObj?.string("message")?.trim().orEmpty()
    val serialNumber = obj.string("serialNumber")?.trim().orEmpty()
    val rawNumber = barcodeMessage.ifBlank { serialNumber }
    val rawFormat = barcodeObj?.string("format")
    val format = if (barcodeMessage.isNotBlank()) {
        mapPassCodeFormat(rawFormat, rawNumber)
    } else {
        PassCodeFormat.None
    }

    val kind = inferPkpassKind(obj, rawName, description)
    val expiry = obj.string("expirationDate")?.let(::parseFlexibleDate)
    val balance = extractPkpassBalance(obj)
    val altText = barcodeObj?.string("altText")?.trim().orEmpty()
    val noteParts = buildList {
        if (description.isNotBlank() && !description.equals(rawName, ignoreCase = true)) add(description)
        if (altText.isNotBlank() && altText != rawNumber) add(altText)
    }
    return buildSanitizedPass(
        rawName = rawName,
        rawNumber = rawNumber,
        rawFormat = null,
        resolvedFormat = format,
        kind = kind,
        pin = "",
        balance = balance,
        expiry = expiry,
        note = noteParts.joinToString(" · "),
        colorIndex = null,
        now = now,
    )
}

private fun firstPkpassBarcode(obj: JsonObject): JsonObject? {
    val barcodes = obj["barcodes"] as? JsonArray
    if (barcodes != null) {
        for (item in barcodes) {
            val candidate = item as? JsonObject ?: continue
            if (!candidate.string("message").isNullOrBlank()) return candidate
        }
    }
    return obj["barcode"] as? JsonObject
}

private fun inferPkpassKind(obj: JsonObject, name: String, description: String): PassKind {
    val combined = "$name $description".lowercase(Locale.ROOT)
    return when {
        "gift" in combined || "voucher" in combined -> PassKind.GiftCard
        "storeCard" in obj || "coupon" in obj -> PassKind.Loyalty
        "generic" in obj -> PassKind.Membership
        "boardingPass" in obj || "eventTicket" in obj -> PassKind.Other
        "member" in combined || "club" in combined || "gym" in combined -> PassKind.Membership
        else -> PassKind.Loyalty
    }
}

private fun extractPkpassBalance(obj: JsonObject): Long? {
    val sections = listOf("storeCard", "generic", "coupon")
    val buckets = listOf("primaryFields", "headerFields", "secondaryFields", "auxiliaryFields")
    for (section in sections) {
        val sectionObj = obj[section] as? JsonObject ?: continue
        for (bucket in buckets) {
            val fields = sectionObj[bucket] as? JsonArray ?: continue
            for (fieldEl in fields) {
                val field = fieldEl as? JsonObject ?: continue
                if (field.string("currencyCode").isNullOrBlank()) continue
                val value = field["value"] as? JsonPrimitive ?: continue
                val parsed = parseBalanceMinor(value.contentOrNull, zeroAsNull = false)
                if (parsed != null) return parsed
            }
        }
    }
    return null
}

// ============================================================================================ Catima CSV

internal fun looksLikeCatimaCsv(text: String): Boolean {
    val rows = parseCsvRows(text, keepBlankRows = true)
    for (row in rows.take(40)) {
        val headers = row.map(::normalizeHeader).toSet()
        if ("store" in headers && ("cardid" in headers || "barcodeid" in headers || "barcodetype" in headers)) {
            return true
        }
    }
    return false
}

/** Parses a Catima CSV export (both standalone single-table exports and multi-section v2 `catima.csv` backups). */
fun importCatimaCsv(
    text: String,
    sourceName: String = "Catima",
    now: LocalDateTime = LocalDateTime.now(),
): PassImportResult {
    val clean = text.removePrefix("\uFEFF")
    val rows = parseCsvRows(clean, keepBlankRows = true)
    val headerRowIndex = rows.indexOfFirst { row ->
        val headers = row.map(::normalizeHeader).toSet()
        "store" in headers && ("cardid" in headers || "barcodeid" in headers || "barcodetype" in headers)
    }
    if (headerRowIndex < 0) {
        return PassImportResult.Failed("Couldn't find Catima columns in $sourceName.")
    }

    val headers = rows[headerRowIndex].map(::normalizeHeader)
    val storeCol = headers.indexOf("store")
    val cardIdCol = headers.indexOf("cardid")
    val barcodeIdCol = headers.indexOf("barcodeid")
    val barcodeTypeCol = headers.indexOf("barcodetype")
    val noteCol = headers.indexOf("note")
    val expiryCol = headers.indexOf("expiry")
    val balanceCol = headers.indexOf("balance")
    val balanceTypeCol = headers.indexOf("balancetype")
    val colorCol = headers.indexOf("headercolor")

    val passes = mutableListOf<StoredPass>()
    var skipped = 0
    for (i in (headerRowIndex + 1) until rows.size) {
        val row = rows[i]
        // Multi-section Catima v2 CSV separates the cards table from the card-to-group table with a blank line.
        if (row.isEmpty() || row.all { it.isBlank() }) {
            if (passes.isNotEmpty() || skipped > 0) break
            continue
        }
        val firstNorm = normalizeHeader(row.firstOrNull().orEmpty())
        if (firstNorm == "cardid" && row.size == 2) break

        val store = row.cell(storeCol)
        val barcodeId = row.cell(barcodeIdCol)
        val cardId = row.cell(cardIdCol)
        val number = barcodeId.ifBlank { cardId }
        val rawFormat = row.cell(barcodeTypeCol)
        val note = row.cell(noteCol)
        val expiry = parseFlexibleDate(row.cell(expiryCol))
        val balanceType = row.cell(balanceTypeCol)
        val balance = parseBalanceMinor(row.cell(balanceCol), zeroAsNull = true)
        val kind = if (balance != null && looksLikeCurrencyType(balanceType)) PassKind.GiftCard else PassKind.Loyalty
        val colorIndex = row.cell(colorCol).toIntOrNull()?.let { (it and 0x7fffffff) % PASS_PALETTE_SIZE }

        val pass = buildSanitizedPass(
            rawName = store,
            rawNumber = number,
            rawFormat = rawFormat,
            resolvedFormat = null,
            kind = kind,
            pin = "",
            balance = balance,
            expiry = expiry,
            note = note,
            colorIndex = colorIndex,
            now = now,
        )
        if (pass != null) passes += pass else skipped++
    }

    return if (passes.isNotEmpty()) {
        PassImportResult.Ready(PassImportPreview(sourceName, passes, skipped))
    } else {
        PassImportResult.Failed("No valid passes were found in $sourceName.")
    }
}

private fun looksLikeCurrencyType(value: String): Boolean {
    val trimmed = value.trim()
    if (trimmed.isEmpty()) return false
    if (trimmed.length == 3 && trimmed.all { it.isLetter() }) return true
    return trimmed.any { it == '$' || it == '₹' || it == '€' || it == '£' || it == '¥' }
}

// ============================================================================================ Generic CSV

/**
 * Parses a generic CSV of passes with headers such as `name`/`store`/`title`, `number`/`card`/`code`/`cardid`,
 * `format`/`barcodetype`, `kind`/`type`, `pin`, `balance`, `expiry`, and `note`.
 */
fun importGenericCsv(
    text: String,
    sourceName: String = "CSV",
    now: LocalDateTime = LocalDateTime.now(),
): PassImportResult {
    val clean = text.removePrefix("\uFEFF")
    val rows = parseCsvRows(clean, keepBlankRows = false)
    if (rows.size < 2) {
        return PassImportResult.Failed("No pass rows were found in $sourceName.")
    }
    val headers = rows.first().map(::normalizeHeader)
    val nameCol = headers.indexOfFirstOf("name", "store", "title", "merchant", "label", "issuer")
    val numberCol = headers.indexOfFirstOf("number", "card", "code", "cardid", "cardnumber", "barcode", "barcodeid", "value")
    if (nameCol < 0 || numberCol < 0) {
        return PassImportResult.Failed("Couldn't find name and number columns in $sourceName.")
    }
    val formatCol = headers.indexOfFirstOf("format", "barcodetype", "codeformat", "codetype")
    val kindCol = headers.indexOfFirstOf("kind", "type", "category")
    val pinCol = headers.indexOfFirstOf("pin", "passcode")
    val balanceCol = headers.indexOfFirstOf("balance", "amount")
    val expiryCol = headers.indexOfFirstOf("expiry", "expires", "expirydate", "expiration", "expirationdate", "validuntil")
    val noteCol = headers.indexOfFirstOf("note", "notes", "memo", "description")

    val passes = mutableListOf<StoredPass>()
    var skipped = 0
    for (row in rows.drop(1)) {
        val rawName = row.cell(nameCol)
        val rawNumber = row.cell(numberCol)
        val rawFormat = row.cell(formatCol)
        val rawPin = row.cell(pinCol)
        val balance = parseBalanceMinor(row.cell(balanceCol), zeroAsNull = false)
        val expiry = parseFlexibleDate(row.cell(expiryCol))
        val kind = parsePassKind(row.cell(kindCol), hasGiftHints = rawPin.isNotBlank() || balance != null)
        val note = row.cell(noteCol)

        val pass = buildSanitizedPass(
            rawName = rawName,
            rawNumber = rawNumber,
            rawFormat = rawFormat,
            resolvedFormat = null,
            kind = kind,
            pin = rawPin,
            balance = balance,
            expiry = expiry,
            note = note,
            colorIndex = null,
            now = now,
        )
        if (pass != null) passes += pass else skipped++
    }

    return if (passes.isNotEmpty()) {
        PassImportResult.Ready(PassImportPreview(sourceName, passes, skipped))
    } else {
        PassImportResult.Failed("No valid passes were found in $sourceName.")
    }
}

// ============================================================================================ Generic JSON

/**
 * Parses passes from JSON: a top-level array of pass objects, an object wrapping `"passes"`/`"cards"`/`"items"`,
 * a single pass object, or a standalone Apple PassKit `pass.json` object.
 */
fun importGenericJson(
    text: String,
    sourceName: String = "JSON",
    now: LocalDateTime = LocalDateTime.now(),
): PassImportResult {
    val clean = text.removePrefix("\uFEFF").trim()
    if (clean.isEmpty()) return PassImportResult.Failed("That file is empty.")
    val root = runCatching { permissiveJson.parseToJsonElement(clean) }.getOrNull()
        ?: return PassImportResult.Failed("That file isn't valid JSON.")

    val warnings = mutableListOf<String>()
    val items: List<JsonElement> = when (root) {
        is JsonArray -> root
        is JsonObject -> {
            if (looksLikePkpassObject(root)) {
                val pass = pkpassObjectToStoredPass(root, sourceName, now, warnings)
                    ?: return PassImportResult.Failed("No card number or barcode was found in $sourceName.")
                return PassImportResult.Ready(PassImportPreview(sourceName, listOf(pass), skipped = 0, warnings = warnings))
            }
            val nested = listOf("passes", "cards", "items", "loyaltyCards").firstNotNullOfOrNull { key ->
                root[key] as? JsonArray
            }
            nested ?: listOf(root)
        }
        else -> return PassImportResult.Failed("Expected a JSON object or list of passes in $sourceName.")
    }

    val passes = mutableListOf<StoredPass>()
    var skipped = 0
    for (element in items) {
        val obj = element as? JsonObject
        if (obj == null) {
            skipped++
            continue
        }
        val pass = if (looksLikePkpassObject(obj)) {
            pkpassObjectToStoredPass(obj, sourceName, now, warnings)
        } else {
            genericJsonObjectToPass(obj, now)
        }
        if (pass != null) passes += pass else skipped++
    }

    return if (passes.isNotEmpty()) {
        PassImportResult.Ready(PassImportPreview(sourceName, passes, skipped, warnings.distinct()))
    } else {
        PassImportResult.Failed("No valid passes were found in $sourceName.")
    }
}

private fun looksLikePkpassObject(obj: JsonObject): Boolean =
    "barcodes" in obj || "barcode" in obj || "passTypeIdentifier" in obj || "organizationName" in obj

private fun genericJsonObjectToPass(obj: JsonObject, now: LocalDateTime): StoredPass? {
    val rawName = obj.firstString("name", "store", "title", "merchant", "label", "issuer").orEmpty()
    val rawNumber = obj.firstString("number", "cardNumber", "cardId", "cardid", "barcodeId", "barcodeid", "barcode", "card", "code", "value").orEmpty()
    val rawFormat = obj.firstString("format", "barcodeType", "barcodetype", "codeFormat", "codeType")
    val rawPin = obj.firstString("pin", "passcode").orEmpty()
    val balance = parseJsonBalance(obj["balance"] ?: obj["amount"])
    val expiry = obj.firstString("expiry", "expiryDate", "expirationDate", "validUntil", "expires")?.let(::parseFlexibleDate)
    val kind = parsePassKind(obj.firstString("kind", "type", "category").orEmpty(), hasGiftHints = rawPin.isNotBlank() || balance != null)
    val note = obj.firstString("note", "notes", "memo", "description").orEmpty()
    val colorIndex = ((obj["color"] ?: obj["colorIndex"]) as? JsonPrimitive)?.intOrNull?.let { (it and 0x7fffffff) % PASS_PALETTE_SIZE }

    return buildSanitizedPass(
        rawName = rawName,
        rawNumber = rawNumber,
        rawFormat = rawFormat,
        resolvedFormat = null,
        kind = kind,
        pin = rawPin,
        balance = balance,
        expiry = expiry,
        note = note,
        colorIndex = colorIndex,
        now = now,
    )
}

private fun parseJsonBalance(element: JsonElement?): Long? {
    val primitive = element as? JsonPrimitive ?: return null
    if (primitive.isString) return parseBalanceMinor(primitive.contentOrNull, zeroAsNull = false)
    val content = primitive.contentOrNull?.trim() ?: return null
    if (content.contains('.') || content.contains('e', ignoreCase = true)) {
        return parseBalanceMinor(content, zeroAsNull = false)
    }
    return primitive.longOrNull?.takeIf { it >= 0L }
}

// ============================================================================================ Shared mapping & parsing

internal fun mapPassCodeFormat(raw: String?, number: String): PassCodeFormat {
    if (raw.isNullOrBlank()) return likelyFormatOf(number)
    val key = raw.trim().uppercase(Locale.ROOT).replace('-', '_').replace(' ', '_')
    return when (key) {
        "PKBARCODEFORMATQR", "QR_CODE", "QR", "QRCODE" -> PassCodeFormat.Qr
        "PKBARCODEFORMATPDF417", "PDF_417", "PDF417" -> PassCodeFormat.Pdf417
        "PKBARCODEFORMATAZTEC", "AZTEC" -> PassCodeFormat.Aztec
        "PKBARCODEFORMATCODE128", "CODE_128", "CODE128" -> PassCodeFormat.Code128
        "EAN_13", "EAN13" -> PassCodeFormat.Ean13
        "EAN_8", "EAN8" -> PassCodeFormat.Ean8
        "UPC_A", "UPCA" -> PassCodeFormat.UpcA
        "UPC_E", "UPCE" -> PassCodeFormat.UpcE
        "CODE_39", "CODE39" -> PassCodeFormat.Code39
        "CODE_93", "CODE93" -> PassCodeFormat.Code93
        "CODABAR" -> PassCodeFormat.Codabar
        "ITF", "ITF_14", "ITF14" -> PassCodeFormat.Itf
        "DATA_MATRIX", "DATAMATRIX" -> PassCodeFormat.DataMatrix
        "NONE", "NO_BARCODE", "PLAIN", "TEXT" -> PassCodeFormat.None
        else -> likelyFormatOf(number)
    }
}

private fun parsePassKind(raw: String, hasGiftHints: Boolean): PassKind {
    val key = raw.trim().lowercase(Locale.ROOT)
    return when {
        key.isEmpty() -> if (hasGiftHints) PassKind.GiftCard else PassKind.Loyalty
        "gift" in key || "voucher" in key -> PassKind.GiftCard
        "member" in key || "club" in key || "gym" in key -> PassKind.Membership
        "loyalty" in key || "reward" in key || "store" in key -> PassKind.Loyalty
        "other" in key -> PassKind.Other
        else -> PassKind.of(key)
    }
}

private fun buildSanitizedPass(
    rawName: String,
    rawNumber: String,
    rawFormat: String?,
    resolvedFormat: PassCodeFormat?,
    kind: PassKind,
    pin: String,
    balance: Long?,
    expiry: LocalDate?,
    note: String,
    colorIndex: Int?,
    now: LocalDateTime,
): StoredPass? {
    val name = rawName.trim().take(StoredPass.MAX_NAME).trim()
    val number = rawNumber.trim().take(StoredPass.MAX_NUMBER).trim()
    if (name.isBlank() || number.isBlank()) return null
    val format = resolvedFormat ?: mapPassCodeFormat(rawFormat, number)
    val safePin = pin.trim().take(MAX_PIN_LENGTH)
    val safeNote = note.trim().take(StoredPass.MAX_NOTE).trim()
    val safeBalance = balance?.takeIf { it >= 0L }
    val safeColor = (colorIndex ?: (name.hashCode() and 0x7fffffff)) % PASS_PALETTE_SIZE
    val pass = StoredPass(
        id = UUID.randomUUID().toString(),
        kind = kind,
        name = name,
        number = number,
        format = format,
        colorIndex = safeColor,
        pin = safePin,
        balance = safeBalance,
        expiry = expiry,
        note = safeNote,
        createdAt = now,
        updatedAt = now,
    )
    return if (pass.fault() == null) pass else null
}

private fun parseBalanceMinor(raw: String?, zeroAsNull: Boolean): Long? {
    val cleaned = raw?.trim()
        ?.replace(Regex("""[₹$€£¥,\s]"""), "")
        ?.takeIf { it.isNotEmpty() }
        ?: return null
    val bd = runCatching { BigDecimal(cleaned) }.getOrNull() ?: return null
    if (bd < BigDecimal.ZERO) return null
    if (zeroAsNull && bd.compareTo(BigDecimal.ZERO) == 0) return null
    return runCatching { bd.movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact() }.getOrNull()
}

private val DATE_FORMATS = listOf(
    DateTimeFormatter.ofPattern("yyyy/MM/dd", Locale.ROOT),
    DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.ROOT),
    DateTimeFormatter.ofPattern("dd-MM-yyyy", Locale.ROOT),
    DateTimeFormatter.ofPattern("MM/dd/yyyy", Locale.ROOT),
)

private val YEAR_MONTH_FORMATS = listOf(
    DateTimeFormatter.ofPattern("yyyy-MM", Locale.ROOT),
    DateTimeFormatter.ofPattern("MM/yyyy", Locale.ROOT),
    DateTimeFormatter.ofPattern("MM-yyyy", Locale.ROOT),
)

internal fun parseFlexibleDate(raw: String?): LocalDate? {
    val value = raw?.trim()?.takeIf { it.isNotEmpty() && it != "0" } ?: return null
    if (value.all(Char::isDigit)) {
        val numeric = value.toLongOrNull() ?: return null
        if (numeric <= 0L) return null
        return when {
            value.length >= 11 -> runCatching { Instant.ofEpochMilli(numeric).atOffset(ZoneOffset.UTC).toLocalDate() }.getOrNull()
            value.length in 9..10 -> runCatching { Instant.ofEpochSecond(numeric).atOffset(ZoneOffset.UTC).toLocalDate() }.getOrNull()
            else -> null
        }
    }
    runCatching { LocalDate.parse(value) }.getOrNull()?.let { return it }
    runCatching { OffsetDateTime.parse(value).toLocalDate() }.getOrNull()?.let { return it }
    runCatching { ZonedDateTime.parse(value).toLocalDate() }.getOrNull()?.let { return it }
    runCatching { LocalDateTime.parse(value).toLocalDate() }.getOrNull()?.let { return it }
    for (fmt in DATE_FORMATS) {
        runCatching { LocalDate.parse(value, fmt) }.getOrNull()?.let { return it }
    }
    for (fmt in YEAR_MONTH_FORMATS) {
        runCatching { YearMonth.parse(value, fmt).atEndOfMonth() }.getOrNull()?.let { return it }
    }
    val shortMmYy = Regex("""^(\d{2})/(\d{2})$""").matchEntire(value)
    if (shortMmYy != null) {
        val month = shortMmYy.groupValues[1].toIntOrNull()
        val year = shortMmYy.groupValues[2].toIntOrNull()
        if (month != null && month in 1..12 && year != null) {
            return YearMonth.of(2000 + year, month).atEndOfMonth()
        }
    }
    return null
}

/** RFC-4180 CSV parser supporting quoted fields, escaped quotes (`""`), and embedded newlines. */
private fun parseCsvRows(text: String, keepBlankRows: Boolean): List<List<String>> {
    val rows = mutableListOf<List<String>>()
    val currentRow = mutableListOf<String>()
    val cell = StringBuilder()
    var inQuotes = false
    var i = 0
    val n = text.length

    fun finishRow() {
        currentRow += cell.toString()
        cell.setLength(0)
        val blank = currentRow.all { it.isBlank() }
        if (!blank || keepBlankRows) {
            rows += if (blank) emptyList() else currentRow.toList()
        }
        currentRow.clear()
    }

    while (i < n) {
        val ch = text[i]
        if (inQuotes) {
            if (ch == '"') {
                if (i + 1 < n && text[i + 1] == '"') {
                    cell.append('"')
                    i += 2
                } else {
                    inQuotes = false
                    i++
                }
            } else {
                cell.append(ch)
                i++
            }
        } else {
            when (ch) {
                '"' -> {
                    if (cell.isEmpty()) inQuotes = true else cell.append(ch)
                    i++
                }
                ',' -> {
                    currentRow += cell.toString()
                    cell.setLength(0)
                    i++
                }
                '\r' -> {
                    finishRow()
                    i += if (i + 1 < n && text[i + 1] == '\n') 2 else 1
                }
                '\n' -> {
                    finishRow()
                    i++
                }
                else -> {
                    cell.append(ch)
                    i++
                }
            }
        }
    }
    if (cell.isNotEmpty() || currentRow.isNotEmpty()) {
        finishRow()
    }
    return rows
}

private fun normalizeHeader(raw: String): String =
    raw.trim().lowercase(Locale.ROOT).replace(Regex("""[\s_-]+"""), "")

private fun List<String>.indexOfFirstOf(vararg candidates: String): Int {
    for (candidate in candidates) {
        val idx = indexOf(candidate)
        if (idx >= 0) return idx
    }
    return -1
}

private fun List<String>.cell(index: Int): String = if (index in indices) this[index].trim() else ""

private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

private fun JsonObject.firstString(vararg keys: String): String? {
    for (key in keys) {
        val value = string(key)
        if (!value.isNullOrBlank()) return value
    }
    return null
}
