package com.example.normpix.wallet.passes

import com.example.normpix.reminders.ReminderCategory
import com.example.normpix.reminders.RepeatRule
import com.example.normpix.wallet.expiryReminderFor
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

/**
 * Tests for offline pass importers (Generic CSV/JSON, Catima CSV/ZIP, Apple .pkpass/.pkpasses),
 * zip-bomb & path-traversal defenses, and expiry reminder date clamping.
 */
class ExternalImportersTest {
    private val now = LocalDateTime.of(2026, 6, 1, 14, 0)

    private fun zipOf(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, data) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(data)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun pkpassBytes(passJson: String, extraEntries: List<Pair<String, ByteArray>> = emptyList()): ByteArray =
        zipOf(
            *(listOf("pass.json" to passJson.toByteArray(Charsets.UTF_8)) + extraEntries).toTypedArray(),
        )

    // ============================================================================================ Generic CSV

    @Test
    fun `generic csv parses quoted commas, optional fields, balance, expiry, pin, and skips invalid rows`() {
        val csv = """
            name,number,format,kind,pin,balance,expiry,note
            "Coffee, Tea & Co.",5901234123457,,loyalty,,,2027-07-01,"Weekly ""gold"" rewards, tier 1"
            "Acme Gift",6061220499183307,QR_CODE,gift,4829,25.50,2027-12-31,Birthday card
            ,999999999,CODE_128,loyalty,,,,Missing name should skip
            NoNumber,,CODE_128,loyalty,,,,Missing number should skip
            PlainStore,MEM-42,,,,,
        """.trimIndent()

        val result = assertIs<PassImportResult.Ready>(importPassesFromBytes("passes.csv", csv.toByteArray(Charsets.UTF_8), now))
        val preview = result.preview
        assertEquals(3, preview.passes.size)
        assertEquals(2, preview.skipped)

        val coffee = preview.passes[0]
        assertEquals("Coffee, Tea & Co.", coffee.name)
        assertEquals("5901234123457", coffee.number)
        assertEquals(PassCodeFormat.Ean13, coffee.format)
        assertEquals(PassKind.Loyalty, coffee.kind)
        assertEquals(LocalDate.of(2027, 7, 1), coffee.expiry)
        assertEquals("""Weekly "gold" rewards, tier 1""", coffee.note)
        assertNull(coffee.balance)

        val gift = preview.passes[1]
        assertEquals("Acme Gift", gift.name)
        assertEquals(PassCodeFormat.Qr, gift.format)
        assertEquals(PassKind.GiftCard, gift.kind)
        assertEquals("4829", gift.pin)
        assertEquals(2550L, gift.balance)
        assertEquals(LocalDate.of(2027, 12, 31), gift.expiry)

        val plain = preview.passes[2]
        assertEquals("PlainStore", plain.name)
        assertEquals("MEM-42", plain.number)
        assertEquals(PassCodeFormat.Code128, plain.format)
    }

    @Test
    fun `generic csv clamps overly long name, number, and note`() {
        val longName = "A".repeat(StoredPass.MAX_NAME + 25)
        val longNumber = "1".repeat(StoredPass.MAX_NUMBER + 50)
        val longNote = "N".repeat(StoredPass.MAX_NOTE + 60)
        val csv = "name,number,note\n$longName,$longNumber,$longNote"

        val result = assertIs<PassImportResult.Ready>(importGenericCsv(csv, "long.csv", now))
        val pass = result.preview.passes.single()
        assertEquals(StoredPass.MAX_NAME, pass.name.length)
        assertEquals(StoredPass.MAX_NUMBER, pass.number.length)
        assertEquals(StoredPass.MAX_NOTE, pass.note.length)
        assertNull(pass.fault())
    }

    // ============================================================================================ Generic JSON

    @Test
    fun `generic json parses array, wrapped passes object, and single pass with format fallback`() {
        val wrapped = """
            {
              "passes": [
                {
                  "name": "Gym Club",
                  "number": "GYM-8821",
                  "format": "aztec",
                  "kind": "membership",
                  "expiry": "2028-01-15",
                  "note": "Front desk"
                },
                {
                  "store": "Bookshop",
                  "cardid": "96385074",
                  "balance": "12.50"
                },
                {
                  "name": "Missing number"
                }
              ]
            }
        """.trimIndent()

        val result = assertIs<PassImportResult.Ready>(importPassesFromBytes("export.json", wrapped.toByteArray(Charsets.UTF_8), now))
        assertEquals(2, result.preview.passes.size)
        assertEquals(1, result.preview.skipped)

        val gym = result.preview.passes[0]
        assertEquals("Gym Club", gym.name)
        assertEquals("GYM-8821", gym.number)
        assertEquals(PassCodeFormat.Aztec, gym.format)
        assertEquals(PassKind.Membership, gym.kind)
        assertEquals(LocalDate.of(2028, 1, 15), gym.expiry)

        val bookshop = result.preview.passes[1]
        assertEquals("Bookshop", bookshop.name)
        assertEquals(PassCodeFormat.Ean8, bookshop.format)
        assertEquals(1250L, bookshop.balance)
        assertEquals(PassKind.GiftCard, bookshop.kind)

        assertIs<PassImportResult.Failed>(importGenericJson("{not valid json", "bad.json", now))
    }

    // ============================================================================================ Catima CSV & ZIP

    @Test
    fun `catima v2 csv parses cards section, maps barcode types, handles epoch expiry, and ignores group mapping table`() {
        val catimaCsv = """
            2

            _id,name
            1,Groceries

            _id,store,note,validfrom,expiry,balance,balancetype,cardid,barcodeid,barcodetype,headercolor,starstatus,lastused,archive
            1,SuperMart,Aisle 4,,1814400000000,0,,5901234123457,,EAN_13,-16776961,0,0,0
            2,CoffeeCard,Bonus,,0,50.00,USD,CARD-RAW,QR-PAYLOAD-99,QR_CODE,-65536,1,0,0
            3,CinemaPass,,,2027-08-20,0,,MOV-7788,,PDF_417,0,0,0,0
            4,BrokenCard,,,0,0,,,,CODE_128,0,0,0,0

            cardId,groupId
            1,1
            2,1
        """.trimIndent()

        val result = assertIs<PassImportResult.Ready>(importCatimaCsv(catimaCsv, "catima.csv", now))
        assertEquals(3, result.preview.passes.size)
        assertEquals(1, result.preview.skipped)

        val superMart = result.preview.passes[0]
        assertEquals("SuperMart", superMart.name)
        assertEquals("5901234123457", superMart.number)
        assertEquals(PassCodeFormat.Ean13, superMart.format)
        assertEquals(LocalDate.of(2027, 7, 1), superMart.expiry)
        assertNull(superMart.balance)
        assertEquals(PassKind.Loyalty, superMart.kind)

        val coffee = result.preview.passes[1]
        assertEquals("CoffeeCard", coffee.name)
        assertEquals("QR-PAYLOAD-99", coffee.number)
        assertEquals(PassCodeFormat.Qr, coffee.format)
        assertEquals(5000L, coffee.balance)
        assertEquals(PassKind.GiftCard, coffee.kind)

        val cinema = result.preview.passes[2]
        assertEquals(PassCodeFormat.Pdf417, cinema.format)
        assertEquals(LocalDate.of(2027, 8, 20), cinema.expiry)
    }

    @Test
    fun `catima zip archive imports catima csv and ignores bundled images`() {
        val csv = """
            _id,store,note,expiry,balance,balancetype,cardid,barcodeid,barcodetype
            1,DMart,Groceries,,0,,5901234123457,,EAN_13
            2,Library,Public,,0,,LIB-2048,,DATA_MATRIX
        """.trimIndent()
        val archive = zipOf(
            "catima.csv" to csv.toByteArray(Charsets.UTF_8),
            "card_1_front.png" to byteArrayOf(1, 2, 3, 4),
        )

        val result = assertIs<PassImportResult.Ready>(importPassesFromBytes("catima_backup.zip", archive, now))
        assertEquals(2, result.preview.passes.size)
        assertEquals(PassCodeFormat.Ean13, result.preview.passes[0].format)
        assertEquals(PassCodeFormat.DataMatrix, result.preview.passes[1].format)
    }

    // ============================================================================================ Apple .pkpass & .pkpasses

    @Test
    fun `apple pkpass ignores webServiceURL and authenticationToken and maps barcode formats`() {
        val passJson = """
            {
              "formatVersion": 1,
              "passTypeIdentifier": "pass.com.example.loyalty",
              "serialNumber": "SER-001",
              "organizationName": "Roastery",
              "logoText": "Roastery Rewards",
              "description": "Gold Member Card",
              "webServiceURL": "https://evil.example.invalid/pass-updates",
              "authenticationToken": "super-secret-auth-token-12345",
              "expirationDate": "2027-09-15T23:59:59Z",
              "storeCard": {
                "primaryFields": [
                  { "key": "bal", "label": "Balance", "value": 42.75, "currencyCode": "USD" }
                ]
              },
              "barcodes": [
                {
                  "message": "ROAST-998877",
                  "format": "PKBarcodeFormatPDF417",
                  "altText": "998877"
                }
              ]
            }
        """.trimIndent()
        val pkpass = pkpassBytes(passJson, listOf("icon.png" to byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)))

        val result = assertIs<PassImportResult.Ready>(importPassesFromBytes("roastery.pkpass", pkpass, now))
        val pass = result.preview.passes.single()
        assertEquals("Roastery Rewards", pass.name)
        assertEquals("ROAST-998877", pass.number)
        assertEquals(PassCodeFormat.Pdf417, pass.format)
        assertEquals(LocalDate.of(2027, 9, 15), pass.expiry)
        assertEquals(4275L, pass.balance)

        // Ensure neither webServiceURL nor authenticationToken leaked anywhere.
        val serialized = pass.toJson().toString() + result.preview.warnings.joinToString(" ")
        assertFalse("evil.example.invalid" in serialized)
        assertFalse("super-secret-auth-token-12345" in serialized)
        assertTrue(result.preview.warnings.isNotEmpty())

        // Verify all four Apple PassKit barcode formats map accurately.
        assertEquals(PassCodeFormat.Qr, mapPassCodeFormat("PKBarcodeFormatQR", "ABC"))
        assertEquals(PassCodeFormat.Pdf417, mapPassCodeFormat("PKBarcodeFormatPDF417", "ABC"))
        assertEquals(PassCodeFormat.Aztec, mapPassCodeFormat("PKBarcodeFormatAztec", "ABC"))
        assertEquals(PassCodeFormat.Code128, mapPassCodeFormat("PKBarcodeFormatCode128", "ABC"))
    }

    @Test
    fun `pkpasses bundle imports multiple nested pkpass archives`() {
        val first = pkpassBytes(
            """
            {
              "organizationName": "Airline One",
              "boardingPass": {},
              "barcode": { "message": "M1SMITH/A", "format": "PKBarcodeFormatAztec" }
            }
            """.trimIndent(),
        )
        val second = pkpassBytes(
            """
            {
              "organizationName": "Metro Club",
              "generic": {},
              "barcodes": [ { "message": "METRO-5544", "format": "PKBarcodeFormatCode128" } ]
            }
            """.trimIndent(),
        )
        val bundle = zipOf("one.pkpass" to first, "two.pkpass" to second)

        val result = assertIs<PassImportResult.Ready>(importPassesFromBytes("trips.pkpasses", bundle, now))
        assertEquals(2, result.preview.passes.size)
        assertEquals("Airline One", result.preview.passes[0].name)
        assertEquals(PassCodeFormat.Aztec, result.preview.passes[0].format)
        assertEquals("Metro Club", result.preview.passes[1].name)
        assertEquals(PassCodeFormat.Code128, result.preview.passes[1].format)
    }

    // ============================================================================================ Security: zip-bomb & path-traversal

    @Test
    fun `zip archive rejects oversized single text entry exceeding 2 MiB`() {
        val hugeJson = ByteArray(MAX_TEXT_ENTRY_BYTES + 1024) { ' '.code.toByte() }
        val archive = zipOf("pass.json" to hugeJson)
        val result = assertIs<PassImportResult.Failed>(importZipArchive("bomb.pkpass", archive, now))
        assertTrue(result.reason.contains("too large", ignoreCase = true))
    }

    @Test
    fun `zip archive rejects more than 128 entries`() {
        val entries = (1..(MAX_ZIP_ENTRIES + 1)).map { i -> "entry_$i.txt" to "x".toByteArray() }
        val archive = zipOf(*entries.toTypedArray())
        val result = assertIs<PassImportResult.Failed>(importZipArchive("many.zip", archive, now))
        assertTrue(result.reason.contains("too many entries", ignoreCase = true))
    }

    @Test
    fun `zip archive rejects total decompressed bytes exceeding 16 MiB`() {
        // Nine 2 MiB entries = 18 MiB total decompressed (> 16 MiB cap), while each entry stays <= 2 MiB.
        val chunk = ByteArray(MAX_TEXT_ENTRY_BYTES) { 'A'.code.toByte() }
        val entries = (1..9).map { i -> "asset_$i.bin" to chunk }
        val archive = zipOf(*entries.toTypedArray())
        val result = assertIs<PassImportResult.Failed>(importZipArchive("huge.zip", archive, now))
        assertTrue(result.reason.contains("too large", ignoreCase = true))
    }

    @Test
    fun `zip archive rejects path traversal and unsafe entry names`() {
        for (unsafeName in listOf("../evil.json", "/etc/passwd", "sub/../../escape.csv", "dir\\evil.json")) {
            val archive = zipOf(unsafeName to """{"name":"Bad","number":"123"}""".toByteArray(Charsets.UTF_8))
            val result = assertIs<PassImportResult.Failed>(importZipArchive("evil.zip", archive, now))
            assertTrue(result.reason.contains("unsafe", ignoreCase = true), "Expected unsafe rejection for $unsafeName, got ${result.reason}")
        }
    }

    // ============================================================================================ Expiry reminders

    @Test
    fun `expiryReminderFor schedules at 09_00 leadDays before expiry and clamps when target is today or past`() {
        // Future target: 2026-06-20 minus 7 days = 2026-06-13 at 09:00.
        val future = expiryReminderFor(
            title = "Cult.fit",
            kindLabel = "Membership",
            expiry = LocalDate.of(2026, 6, 20),
            leadDays = 7L,
            now = now,
        )
        assertEquals(LocalDateTime.of(2026, 6, 13, 9, 0), future.dueAt)
        assertEquals(ReminderCategory.Cards, future.category)
        assertEquals(RepeatRule.Once, future.repeatRule)
        assertEquals("Renew Cult.fit", future.title)
        assertEquals("Membership expires on 20 Jun 2026", future.notes)

        // Lead date in the past, expiry still ahead (5 days left -> clamps to tomorrow 09:00).
        val near = expiryReminderFor(
            title = "Gift voucher",
            kindLabel = "Gift card",
            expiry = LocalDate.of(2026, 6, 20),
            leadDays = 7L,
            now = LocalDateTime.of(2026, 6, 15, 14, 0),
        )
        assertEquals(LocalDateTime.of(2026, 6, 16, 9, 0), near.dueAt)

        // Expiry tomorrow -> clamps to expiry day 09:00.
        val tomorrow = expiryReminderFor(
            title = "Gift voucher",
            kindLabel = "Gift card",
            expiry = LocalDate.of(2026, 6, 20),
            leadDays = 7L,
            now = LocalDateTime.of(2026, 6, 19, 14, 0),
        )
        assertEquals(LocalDateTime.of(2026, 6, 20, 9, 0), tomorrow.dueAt)

        // Expiry today -> now + 1 hour.
        val today = expiryReminderFor(
            title = "Pass",
            kindLabel = "Loyalty card",
            expiry = LocalDate.of(2026, 6, 20),
            leadDays = 7L,
            now = LocalDateTime.of(2026, 6, 20, 14, 0),
        )
        assertEquals(LocalDateTime.of(2026, 6, 20, 15, 0), today.dueAt)

        // Expiry already past -> now + 1 hour.
        val past = expiryReminderFor(
            title = "Pass",
            kindLabel = "Loyalty card",
            expiry = LocalDate.of(2026, 6, 10),
            leadDays = 7L,
            now = LocalDateTime.of(2026, 6, 20, 14, 0),
        )
        assertEquals(LocalDateTime.of(2026, 6, 20, 15, 0), past.dueAt)
    }
}
