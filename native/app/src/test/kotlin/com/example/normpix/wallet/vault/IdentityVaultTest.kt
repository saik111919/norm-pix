package com.example.normpix.wallet.vault

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ApplicationProvider
import com.example.normpix.storage.VaultKeyProvider
import java.io.ByteArrayOutputStream
import java.io.File
import java.math.BigInteger
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.zip.GZIPOutputStream
import javax.crypto.KeyGenerator
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class IdentityVaultTest {
    private val now = LocalDateTime.of(2026, 12, 25, 10, 30)

    private val frontName = "vm-11111111-2222-3333-4444-555555555555.bin"
    private val backName = "vm-aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee.bin"
    private val page1Name = "vm-01234567-89ab-cdef-0123-456789abcdef.bin"
    private val page2Name = "vm-fedcba98-7654-3210-fedc-ba9876543210.bin"

    private val samplePan = StoredIdentity(
        id = "id-pan-1",
        kind = IdentityKind.Pan,
        title = "Personal PAN",
        holderName = "ASHA RAO",
        number = "ABCDE1234F",
        issuer = "Income Tax Dept",
        issuedOn = LocalDate.of(2020, 4, 1),
        expiry = null,
        colorIndex = 2,
        frontMedia = frontName,
        backMedia = backName,
        pageMedia = listOf(page1Name),
        extraFields = mapOf("DOB" to "15-08-1992", "Father" to "RAMESH RAO"),
        note = "e-PAN copy",
        createdAt = now,
        updatedAt = now,
    )

    private val samplePassport = StoredIdentity(
        id = "id-passport-1",
        kind = IdentityKind.Passport,
        title = "Indian Passport",
        holderName = "ASHA RAO",
        number = "Z4829103",
        issuer = "RPO Bengaluru",
        issuedOn = LocalDate.of(2021, 5, 10),
        expiry = LocalDate.of(2031, 5, 9),
        colorIndex = 1,
        createdAt = now,
        updatedAt = now,
    )

    private val keys = run {
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        VaultKeyProvider { key }
    }

    private fun testDir(name: String): File =
        File(ApplicationProvider.getApplicationContext<Context>().filesDir, name).apply {
            deleteRecursively()
            mkdirs()
        }

    private fun sampleJpeg(marker: String = "SECRET-IMAGE-MARKER"): ByteArray =
        byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()) +
            marker.toByteArray(Charsets.UTF_8) +
            byteArrayOf(0xFF.toByte(), 0xD9.toByte())

    private fun gzip(bytes: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(bytes) }
        return out.toByteArray()
    }

    private fun encodeSecureQr(fields: List<String>): String {
        val payload = ByteArrayOutputStream()
        fields.forEachIndexed { index, field ->
            if (index > 0) payload.write(0xFF)
            payload.write(field.toByteArray(Charsets.UTF_8))
        }
        return BigInteger(1, gzip(payload.toByteArray())).toString()
    }

    // ============================================================================================ StoredIdentity model

    @Test
    fun `identity round-trips through JSON, sanitizes media and caps, and toString leaks nothing sensitive`() {
        assertEquals(samplePan, StoredIdentity.fromJson(samplePan.toJson()))
        assertEquals(samplePassport, StoredIdentity.fromJson(samplePassport.toJson()))

        // Sensitive fields never appear in toString().
        val text = samplePan.toString()
        assertFalse("ABCDE1234F" in text)
        assertFalse("15-08-1992" in text)
        assertFalse("RAMESH RAO" in text)
        assertFalse("ASHA RAO" in text)

        // Masking and ending properties.
        assertEquals("234F", samplePan.ending)
        assertEquals("•••• •••• 234F", samplePan.maskedNumber)
        assertEquals("", samplePan.copy(number = "   ").maskedNumber)
        assertEquals("••••", samplePan.copy(number = "1234").maskedNumber)
        assertEquals("•••• 3456", samplePan.copy(number = "123456").maskedNumber)
        assertEquals(listOf(frontName, backName, page1Name), samplePan.allMediaNames)
        assertFalse(samplePan.isDocumentOnly)
        assertTrue(samplePan.copy(kind = IdentityKind.Document).isDocumentOnly)
        assertTrue(samplePan.copy(kind = IdentityKind.Custom, number = "", pageMedia = listOf(page1Name)).isDocumentOnly)

        // Unknown future keys are ignored, unknown kind falls back, invalid media names are dropped, and limits are enforced.
        val sixPages = (1..6).map { newVaultMediaName() }
        val eightExtras = (1..8).associate { "k$it" to "v$it" }
        val raw = JsonObject(
            samplePan.toJson() + mapOf(
                "future" to Json.parseToJsonElement("true"),
                "kind" to Json.parseToJsonElement("\"unknown_kind\""),
                "frontMedia" to Json.parseToJsonElement("\"../escape.bin\""),
                "backMedia" to Json.parseToJsonElement("\"VM-11111111-2222-3333-4444-555555555555.bin\""),
                "pageMedia" to Json.parseToJsonElement(
                    (listOf("../bad.bin") + sixPages).joinToString(prefix = "[", postfix = "]") { "\"$it\"" },
                ),
                "extraFields" to Json.parseToJsonElement(
                    eightExtras.entries.joinToString(prefix = "{", postfix = "}") { "\"${it.key}\":\"${it.value}\"" },
                ),
            ),
        )
        val parsed = StoredIdentity.fromJson(raw)
        assertEquals(IdentityKind.Custom, parsed.kind)
        assertNull(parsed.frontMedia)
        assertNull(parsed.backMedia)
        assertEquals(sixPages.take(StoredIdentity.MAX_PDF_PAGES), parsed.pageMedia)
        assertEquals(StoredIdentity.MAX_EXTRA_FIELDS, parsed.extraFields.size)
    }

    @Test
    fun `isVaultMediaName strictly accepts lowercase UUID vm-bin names and rejects traversal`() {
        assertTrue(isVaultMediaName(newVaultMediaName()))
        assertTrue(isVaultMediaName(frontName))
        assertFalse(isVaultMediaName(frontName.uppercase()))
        assertFalse(isVaultMediaName("vm-11111111-2222-3333-4444-55555555555A.bin"))
        assertFalse(isVaultMediaName("../$frontName"))
        assertFalse(isVaultMediaName("sub/$frontName"))
        assertFalse(isVaultMediaName("$frontName\n"))
        assertFalse(isVaultMediaName("vm-not-a-uuid.bin"))
        assertFalse(isVaultMediaName(""))
    }

    @Test
    fun `fault validates required title, field limits, page cap, and media names`() {
        assertNull(samplePan.fault())
        assertNotNull(samplePan.copy(title = "   ").fault())
        assertNotNull(samplePan.copy(title = "a".repeat(StoredIdentity.MAX_TITLE + 1)).fault())
        assertNotNull(samplePan.copy(holderName = "a".repeat(StoredIdentity.MAX_HOLDER + 1)).fault())
        assertNotNull(samplePan.copy(number = "1".repeat(StoredIdentity.MAX_NUMBER + 1)).fault())
        assertNotNull(samplePan.copy(issuer = "a".repeat(StoredIdentity.MAX_ISSUER + 1)).fault())
        assertNotNull(samplePan.copy(note = "a".repeat(StoredIdentity.MAX_NOTE + 1)).fault())
        assertNotNull(samplePan.copy(pageMedia = List(StoredIdentity.MAX_PDF_PAGES + 1) { newVaultMediaName() }).fault())
        assertNotNull(samplePan.copy(extraFields = (1..StoredIdentity.MAX_EXTRA_FIELDS + 1).associate { "k$it" to "v$it" }).fault())
        assertNotNull(samplePan.copy(frontMedia = "../evil.bin").fault())
        assertNotNull(samplePan.copy(backMedia = "bad.bin").fault())
        assertNotNull(samplePan.copy(pageMedia = listOf(page1Name, "../bad.bin")).fault())
    }

    @Test
    fun `mergeIdentities deduplicates by id or normalized kind title and number`() {
        val existing = listOf(samplePan)
        val sameId = samplePassport.copy(id = samplePan.id)
        val sameKey = samplePan.copy(
            id = "different-id",
            title = "  personal pan ",
            number = "abcde 1234f",
        )
        val sameTitleDifferentKind = samplePan.copy(id = "custom-id", kind = IdentityKind.Custom)
        val (added, skipped) = mergeIdentities(existing, listOf(sameId, sameKey, samplePassport, sameTitleDifferentKind))
        assertEquals(listOf(samplePassport, sameTitleDifferentKind), added)
        assertEquals(2, skipped)
    }

    // ============================================================================================ Indian ID helpers

    @Test
    fun `isValidPan accepts canonical PAN strings and rejects malformed inputs`() {
        assertTrue(isValidPan("ABCDE1234F"))
        assertTrue(isValidPan("  abcde1234f "))
        assertFalse(isValidPan("ABCD12345F"))
        assertFalse(isValidPan("12345ABCD1"))
        assertFalse(isValidPan("ABCDE1234"))
        assertFalse(isValidPan("ABCDE1234FG"))
        assertFalse(isValidPan(""))
    }

    @Test
    fun `isValidAadhaarVerhoeff verifies genuine Verhoeff checksum and leading digit rules`() {
        // Synthetic Verhoeff-valid 12-digit numbers starting with 2..9.
        assertTrue(isValidAadhaarVerhoeff("234567890124"))
        assertTrue(isValidAadhaarVerhoeff("2345 6789 0124"))
        assertTrue(isValidAadhaarVerhoeff("9999-1111-2221"))

        // Single-digit corruption and adjacent digit transposition must fail.
        assertFalse(isValidAadhaarVerhoeff("234567890121"))
        assertFalse(isValidAadhaarVerhoeff("234567890214"))
        assertFalse(isValidAadhaarVerhoeff("999911112220"))
        assertFalse(isValidAadhaarVerhoeff("999911112212"))

        // Leading 0 or 1 must be rejected even when Verhoeff checksum passes (123456789010 has Verhoeff c == 0).
        assertFalse(isValidAadhaarVerhoeff("123456789010"))
        assertFalse(isValidAadhaarVerhoeff("023456789012"))

        // Wrong length or non-digits.
        assertFalse(isValidAadhaarVerhoeff("23456789012"))
        assertFalse(isValidAadhaarVerhoeff("2345678901209"))
        assertFalse(isValidAadhaarVerhoeff("2345 6789 012A"))
    }

    @Test
    fun `parseIndianIdText extracts PAN and Verhoeff-valid Aadhaar while ignoring invalid numbers`() {
        val panOcr = """
            INCOME TAX DEPARTMENT
            GOVT. OF INDIA
            Name: ASHA RAO
            DOB: 15/08/1992
            Permanent Account Number
            ABCDE1234F
        """.trimIndent()
        val pan = assertNotNull(parseIndianIdText(panOcr))
        assertEquals(IdentityKind.Pan, pan.kind)
        assertEquals("ABCDE1234F", pan.number)
        assertEquals("ASHA RAO", pan.holderName)
        assertEquals("15/08/1992", pan.dob)
        assertFalse("ABCDE1234F" in pan.toString())

        val aadhaarOcr = """
            Government of India
            Name: VIKRAM PATEL
            DOB: 01-01-1990
            Order 234567890121
            9999 1111 2221
        """.trimIndent()
        val aadhaar = assertNotNull(parseIndianIdText(aadhaarOcr))
        assertEquals(IdentityKind.Aadhaar, aadhaar.kind)
        assertTrue(isValidAadhaarVerhoeff(aadhaar.number))
        assertEquals("9999 1111 2221", aadhaar.number)
        assertEquals("VIKRAM PATEL", aadhaar.holderName)
        assertEquals("01-01-1990", aadhaar.dob)

        assertNull(parseIndianIdText("Invalid 12-digit number 2345 6789 0121 only"))
        assertNull(parseIndianIdText("Nothing relevant here"))
    }

    @Test
    fun `parseSecureAadhaarQr decodes standard and V2 payloads and blocks zip bombs and junk`() {
        val v1Payload = encodeSecureQr(listOf("2", "432120260101120000", "ASHA RAO", "15-08-1992", "F", "Bengaluru"))
        val parsedV1 = assertNotNull(parseSecureAadhaarQr(v1Payload))
        assertEquals(IdentityKind.Aadhaar, parsedV1.kind)
        assertEquals("•••• •••• 4321", parsedV1.number)
        assertEquals("ASHA RAO", parsedV1.holderName)
        assertEquals("15-08-1992", parsedV1.dob)
        assertFalse("4321" in parsedV1.toString())

        val v2Payload = encodeSecureQr(listOf("V2", "3", "987620260101120000", "VIKRAM PATEL", "01-01-1990", "M"))
        val parsedV2 = assertNotNull(parseSecureAadhaarQr(v2Payload))
        assertEquals(IdentityKind.Aadhaar, parsedV2.kind)
        assertEquals("•••• •••• 9876", parsedV2.number)
        assertEquals("VIKRAM PATEL", parsedV2.holderName)
        assertEquals("01-01-1990", parsedV2.dob)

        // Zip bomb: 70 KiB of zeroes (> 64 KiB cap) compresses to ~100 bytes; must be rejected cleanly.
        val bombNumeric = BigInteger(1, gzip(ByteArray(70_000))).toString()
        assertNull(parseSecureAadhaarQr(bombNumeric))

        // Malformed inputs return null without throwing.
        assertNull(parseSecureAadhaarQr(""))
        assertNull(parseSecureAadhaarQr("not-digits"))
        assertNull(parseSecureAadhaarQr("1234567890"))
        assertNull(parseSecureAadhaarQr(BigInteger(1, "plain text not gzip".toByteArray()).toString()))
    }

    // ============================================================================================ FileIdentityVault

    @Test
    fun `FileIdentityVault seals and loads identities with zero plaintext leakage and detects corruption`() = runBlocking {
        val dir = testDir("identity-vault-test")
        try {
            val file = File(dir, "identity_vault.bin")
            val vault = FileIdentityVault(file, keys)

            assertTrue(vault.load().isEmpty())

            vault.save(listOf(samplePan, samplePassport))
            assertEquals(listOf(samplePan, samplePassport), vault.load())
            assertFalse(File(dir, "identity_vault.bin.tmp").exists())

            val raw = file.readBytes().toString(Charsets.ISO_8859_1)
            assertFalse("Personal PAN" in raw)
            assertFalse("ABCDE1234F" in raw)
            assertFalse("ASHA RAO" in raw)
            assertFalse("RAMESH RAO" in raw)
            assertFalse("Z4829103" in raw)

            // Different key cannot decrypt.
            val otherKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
            assertFailsWith<IdentityVaultException> { FileIdentityVault(file, VaultKeyProvider { otherKey }).load() }

            // Tampered ciphertext throws.
            val tampered = file.readBytes()
            tampered[tampered.lastIndex] = (tampered[tampered.lastIndex].toInt() xor 0xFF).toByte()
            file.writeBytes(tampered)
            assertFailsWith<IdentityVaultException> { vault.load() }

            // Clear erases the file.
            vault.clear()
            assertTrue(vault.load().isEmpty())
        } finally {
            dir.deleteRecursively()
        }
    }

    // ============================================================================================ FileVaultMediaStore

    @Test
    fun `FileVaultMediaStore seals adopts reads deletes sweeps and rejects invalid media or paths`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dir = testDir("vault-media-test")
        try {
            val store = FileVaultMediaStore(context, dir = dir, keys = keys)
            val jpeg1 = sampleJpeg("FRONT-CARD-PIXELS")
            val jpeg2 = sampleJpeg("BACK-CARD-PIXELS")

            assertTrue(store.adoptJpeg(frontName, jpeg1))
            assertTrue(store.adoptJpeg(backName, jpeg2))
            assertEquals(setOf(frontName, backName), store.listNames())

            assertContentEquals(jpeg1, store.readBytes(frontName))
            assertContentEquals(jpeg2, store.readBytes(backName))

            // On-disk blob is encrypted, not raw JPEG.
            val onDisk = File(dir, frontName).readBytes().toString(Charsets.ISO_8859_1)
            assertFalse("FRONT-CARD-PIXELS" in onDisk)

            // Invalid JPEGs and path traversal names are rejected.
            assertFalse(store.adoptJpeg("../escape.bin", jpeg1))
            assertFalse(store.adoptJpeg("vm-bad.bin", jpeg1))
            assertFalse(store.adoptJpeg(page1Name, byteArrayOf()))
            assertFalse(store.adoptJpeg(page1Name, "PNG-NOT-JPEG".toByteArray()))
            assertFalse(store.adoptJpeg(page1Name, ByteArray(FileVaultMediaStore.MAX_JPEG_BYTES + 1).apply {
                this[0] = 0xFF.toByte()
                this[1] = 0xD8.toByte()
                this[2] = 0xFF.toByte()
            }))
            assertNull(store.readBytes("../$frontName"))
            assertNull(store.readBytes(page1Name))

            // Delete removes a single blob.
            store.delete(backName)
            assertNull(store.readBytes(backName))
            assertEquals(setOf(frontName), store.listNames())

            // Sweep drops unreferenced vm-*.bin files while keeping referenced ones.
            assertTrue(store.adoptJpeg(page1Name, jpeg1))
            assertTrue(store.adoptJpeg(page2Name, jpeg2))
            store.sweep(keep = setOf(frontName, page2Name))
            assertEquals(setOf(frontName, page2Name), store.listNames())
            assertNull(store.readBytes(page1Name))

            // saveImageFile decodes a real bitmap image file, re-encodes as JPEG, and seals it.
            val rawPng = File(dir, "source.png")
            val bitmap = createBitmap(24, 16, Bitmap.Config.ARGB_8888)
            try {
                Canvas(bitmap).drawColor(Color.WHITE)
                rawPng.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            } finally {
                bitmap.recycle()
            }
            val sealedName = assertNotNull(store.saveImageFile(rawPng))
            assertTrue(isVaultMediaName(sealedName))
            val decodedBytes = assertNotNull(store.readBytes(sealedName))
            assertTrue(decodedBytes.size >= 3)
            assertEquals(0xFF.toByte(), decodedBytes[0])
            assertEquals(0xD8.toByte(), decodedBytes[1])
            assertEquals(0xFF.toByte(), decodedBytes[2])
        } finally {
            dir.deleteRecursively()
        }
    }

    // ============================================================================================ IdentitiesController

    @Test
    fun `IdentitiesController supports CRUD restore merge sweepUnusedMedia and refuses broken vault overwrites`() = runBlocking {
        val media = InMemoryVaultMediaStore()
        assertTrue(media.adoptJpeg(frontName, sampleJpeg("front")))
        assertTrue(media.adoptJpeg(backName, sampleJpeg("back")))
        assertTrue(media.adoptJpeg(page1Name, sampleJpeg("page1")))
        assertTrue(media.adoptJpeg(page2Name, sampleJpeg("orphan")))

        val controller = IdentitiesController(InMemoryIdentityVault(), media)
        // Before load() completes (state is Loading), sweepUnusedMedia must NOT wipe anything.
        controller.sweepUnusedMedia()
        assertEquals(setOf(frontName, backName, page1Name, page2Name), media.listNames())

        controller.load()
        assertIs<IdentitiesState.Ready>(controller.state.value)
        assertTrue(controller.add(samplePan))
        assertTrue(controller.add(samplePassport))
        assertTrue(controller.update(samplePassport.copy(note = "Renew in 2030")))
        assertEquals("Renew in 2030", controller.identities.last().note)

        assertTrue(controller.delete(samplePan.id))
        assertEquals(listOf(samplePassport.id), controller.identities.map { it.id })
        assertTrue(controller.restore(samplePan, 0))
        assertTrue(controller.restore(samplePan, 0)) // idempotent when already present
        assertEquals(listOf(samplePan.id, samplePassport.id), controller.identities.map { it.id })

        val driver = StoredIdentity(
            id = "id-dl-1",
            kind = IdentityKind.DrivingLicense,
            title = "Karnataka DL",
            number = "KA0120200012345",
            createdAt = now,
            updatedAt = now,
        )
        assertEquals(1 to 1, controller.addAll(listOf(samplePan, driver)))
        assertEquals(3, controller.identities.size)

        // When Ready, sweepUnusedMedia keeps only media referenced by stored identities.
        controller.sweepUnusedMedia()
        assertEquals(setOf(frontName, backName, page1Name), media.listNames())

        // Unreadable vault refuses writes and refuses media sweeps.
        var saveCalls = 0
        val brokenVault = object : IdentityVault {
            override suspend fun load(): List<StoredIdentity> = throw IdentityVaultException("unreadable")
            override suspend fun save(identities: List<StoredIdentity>) {
                saveCalls++
                error("must never overwrite an unreadable vault")
            }
        }
        val refusingMedia = InMemoryVaultMediaStore()
        assertTrue(refusingMedia.adoptJpeg(frontName, sampleJpeg("must-survive")))
        val refusing = IdentitiesController(brokenVault, refusingMedia)
        assertFalse(refusing.add(samplePan))
        assertIs<IdentitiesState.Failed>(refusing.state.value)
        assertFalse(refusing.update(samplePan))
        assertFalse(refusing.delete(samplePan.id))
        assertNull(refusing.addAll(listOf(samplePan)))
        refusing.sweepUnusedMedia()
        assertEquals(0, saveCalls)
        assertEquals(setOf(frontName), refusingMedia.listNames())

        // Failed write reverts in-memory list back to stored vault state.
        val flakyVault = object : IdentityVault {
            var stored = listOf(samplePan)
            var writable = true
            override suspend fun load(): List<StoredIdentity> = stored
            override suspend fun save(identities: List<StoredIdentity>) {
                if (!writable) throw IdentityVaultException("disk full")
                stored = identities
            }
        }
        val flakyController = IdentitiesController(flakyVault)
        flakyController.load()
        flakyVault.writable = false
        assertFalse(flakyController.add(samplePassport))
        assertEquals(listOf(samplePan), flakyController.identities)
    }
}
