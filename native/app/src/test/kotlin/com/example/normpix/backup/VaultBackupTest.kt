package com.example.normpix.backup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.normpix.navigation.SettingsPage
import com.example.normpix.settings.AppPreferences
import com.example.normpix.settings.PrefValue
import com.example.normpix.settings.ui.SettingsCatalog
import com.example.normpix.testing.TestEnvironment
import com.example.normpix.wallet.CardKind
import com.example.normpix.wallet.CardsTransfer
import com.example.normpix.wallet.StoredCard
import com.example.normpix.wallet.VaultKeyProvider
import com.example.normpix.wallet.passes.PassCodeFormat
import com.example.normpix.wallet.passes.PassKind
import com.example.normpix.wallet.passes.StoredPass
import com.example.normpix.wallet.vault.IdentityKind
import com.example.normpix.wallet.vault.StoredIdentity
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.crypto.KeyGenerator
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * End-to-end verification of CardsTransfer v3 (additive identity records), streaming encrypted `app/vault.locked`
 * backups (AppBackupManifest v2 when vault media is present, v1 otherwise), VaultMediaArchive security caps,
 * AutoBackupService `auto_backup_vault` opt-in behavior, and preference/catalog wiring.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VaultBackupTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val now = LocalDateTime.of(2026, 12, 26, 10, 30)
    private val frontName = "vm-11111111-2222-3333-4444-555555555555.bin"
    private val backName = "vm-aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee.bin"
    private val pageName = "vm-01234567-89ab-cdef-0123-456789abcdef.bin"

    private lateinit var scratch: File
    private lateinit var source: TestEnvironment
    private lateinit var target: TestEnvironment
    private var reads = 0

    private val sampleCard = StoredCard(
        id = "card-1",
        bankName = "HDFC Bank",
        cardholderName = "ASHA RAO",
        cardNumber = "4111111111111111",
        expiryMonth = "08",
        expiryYear = "2029",
        cvv = "123",
        kind = CardKind.Credit,
        createdAt = now,
    )

    private val samplePass = StoredPass(
        id = "pass-1",
        kind = PassKind.Loyalty,
        name = "Metro Club",
        number = "5901234123457",
        format = PassCodeFormat.Ean13,
        createdAt = now,
        updatedAt = now,
    )

    private val sampleIdentity = StoredIdentity(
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
        pageMedia = listOf(pageName),
        extraFields = mapOf("DOB" to "15-08-1992"),
        note = "Primary e-PAN",
        createdAt = now,
        updatedAt = now,
    )

    private fun sampleJpeg(marker: String): ByteArray =
        byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()) +
            marker.toByteArray(Charsets.UTF_8) +
            byteArrayOf(0xFF.toByte(), 0xD9.toByte())

    private fun versionOf(json: String): Int =
        (Json.parseToJsonElement(json) as JsonObject).getValue("version").jsonPrimitive.content.toInt()

    @BeforeTest
    fun setUp() {
        scratch = Files.createTempDirectory("vault-backup-test").toFile()
        source = TestEnvironment(prefsName = "vault_backup_source")
        target = TestEnvironment(prefsName = "vault_backup_target")
    }

    @AfterTest
    fun tearDown() {
        source.close()
        target.close()
        scratch.deleteRecursively()
    }

    // ============================================================================================ CardsTransfer v1/v2/v3

    @Test
    fun `CardsTransfer emits v1 for cards only, v2 for passes without IDs, and v3 only with identities`() {
        val password = "strong password 123".toCharArray()

        val v1 = CardsTransfer.encode(listOf(sampleCard), password, exportedAt = now, iterations = 10_000)
        assertEquals(1, versionOf(v1))
        assertEquals(1, CardsTransfer.fileVersion(v1))
        val d1 = assertIs<CardsTransfer.Result.Cards>(CardsTransfer.decode(v1, password))
        assertEquals(listOf(sampleCard), d1.cards)
        assertTrue(d1.passes.isEmpty())
        assertTrue(d1.identities.isEmpty())

        val v2 = CardsTransfer.encode(
            listOf(sampleCard),
            password,
            exportedAt = now,
            iterations = 10_000,
            passes = listOf(samplePass),
        )
        assertEquals(2, versionOf(v2))
        assertEquals(2, CardsTransfer.fileVersion(v2))
        val d2 = assertIs<CardsTransfer.Result.Cards>(CardsTransfer.decode(v2, password))
        assertEquals(listOf(sampleCard), d2.cards)
        assertEquals(listOf(samplePass), d2.passes)
        assertTrue(d2.identities.isEmpty())

        val v3 = CardsTransfer.encode(
            listOf(sampleCard),
            password,
            exportedAt = now,
            iterations = 10_000,
            passes = listOf(samplePass),
            identities = listOf(sampleIdentity),
        )
        assertEquals(3, versionOf(v3))
        assertEquals(3, CardsTransfer.fileVersion(v3))
        assertFalse("ABCDE1234F" in v3, "identity number must never appear in plaintext")
        assertFalse("Personal PAN" in v3, "identity title must never appear in plaintext")

        val d3 = assertIs<CardsTransfer.Result.Cards>(CardsTransfer.decode(v3, password))
        assertEquals(listOf(sampleCard), d3.cards)
        assertEquals(listOf(samplePass), d3.passes)
        assertEquals(listOf(sampleIdentity), d3.identities)

        // Wrong password and version downgrade tampering both fail cleanly as WrongPassword.
        assertEquals(CardsTransfer.Result.WrongPassword, CardsTransfer.decode(v3, "wrong password".toCharArray()))
        val downgradedToV2 = v3.replace("\"version\":3", "\"version\":2")
        val downgradedToV1 = v3.replace("\"version\":3", "\"version\":1")
        assertTrue(downgradedToV2 != v3 && downgradedToV1 != v3)
        assertEquals(CardsTransfer.Result.WrongPassword, CardsTransfer.decode(downgradedToV2, password))
        assertEquals(CardsTransfer.Result.WrongPassword, CardsTransfer.decode(downgradedToV1, password))
    }

    // ============================================================================================ AppBackupManifest v1/v2

    @Test
    fun `AppBackupManifest defaults to v1, supports v2 when vault is present, and rejects v3 as Newer`() {
        val legacy = AppBackupManifest("1.5.0", now.toString(), listOf("finance", "settings"))
        assertEquals(AppBackupManifest.LEGACY_VERSION, legacy.version)
        assertEquals(1, versionOf(legacy.encode()))

        val v2 = AppBackupManifest("1.5.0", now.toString(), listOf("finance", "cards", "vault"), version = AppBackupManifest.VERSION)
        assertEquals(2, v2.version)
        assertEquals(2, versionOf(v2.encode()))

        val decodedV1 = assertIs<AppBackupManifest.Read.Valid>(AppBackupManifest.decode(legacy.encode())).manifest
        assertEquals(1, decodedV1.version)
        val decodedV2 = assertIs<AppBackupManifest.Read.Valid>(AppBackupManifest.decode(v2.encode())).manifest
        assertEquals(2, decodedV2.version)
        assertTrue(BackupPart.Vault.key in decodedV2.contents)

        assertEquals(AppBackupManifest.Read.Newer, AppBackupManifest.decode("""{"format":"normpix-app-backup","version":3}"""))
        assertEquals(AppBackupManifest.Read.Invalid, AppBackupManifest.decode("""{"format":"normpix-app-backup","version":0}"""))
    }

    // ============================================================================================ Streaming vault backup & restore

    @Test
    fun `AppBackupExporter, Reader, and Restorer round-trip encrypted vault media with v2 manifest and zero plaintext leakage`() = runBlocking {
        val frontBytes = sampleJpeg("SECRET-PAN-FRONT-PIXELS")
        val backBytes = sampleJpeg("SECRET-PAN-BACK-PIXELS")
        val pageBytes = sampleJpeg("SECRET-PDF-PAGE-PIXELS")
        assertTrue(source.container.identities.media.adoptJpeg(frontName, frontBytes))
        assertTrue(source.container.identities.media.adoptJpeg(backName, backBytes))
        assertTrue(source.container.identities.media.adoptJpeg(pageName, pageBytes))
        assertTrue(source.container.identities.add(sampleIdentity))

        val password = "vault backup password".toCharArray()
        val exporter = AppBackupExporter(context, source.container)

        // Without vault media: emits manifest version 1 and omits BackupPart.Vault.
        val v1Source = exporter.gather(now, cardsFile = null)
        assertEquals(AppBackupManifest.LEGACY_VERSION, v1Source.parts.manifest.version)
        assertFalse(v1Source.hasVaultMedia)
        assertFalse(BackupPart.Vault.key in v1Source.parts.manifest.contents)

        // With vault media: emits manifest version 2 and streams encrypted app/vault.locked.
        val cardsFile = CardsTransfer.encode(
            cards = listOf(sampleCard),
            password = password,
            exportedAt = now,
            iterations = 10_000,
            passes = listOf(samplePass),
            identities = listOf(sampleIdentity),
        )
        val vaultLocker = LockedFile.locker(password, iterations = 10_000)
        val v2Source = exporter.gather(
            now = now,
            cardsFile = cardsFile,
            vaultMediaNames = sampleIdentity.allMediaNames,
            vaultLocker = vaultLocker,
        )
        assertEquals(AppBackupManifest.VERSION, v2Source.parts.manifest.version)
        assertTrue(v2Source.hasVaultMedia)
        assertTrue(BackupPart.Vault.key in v2Source.parts.manifest.contents)

        val zipBytes = ByteArrayOutputStream().also { exporter.write(it, v2Source) }.toByteArray()

        // Zero plaintext leakage anywhere in the backup zip.
        val rawZip = zipBytes.toString(Charsets.ISO_8859_1)
        assertFalse("SECRET-PAN-FRONT-PIXELS" in rawZip)
        assertFalse("SECRET-PAN-BACK-PIXELS" in rawZip)
        assertFalse("SECRET-PDF-PAGE-PIXELS" in rawZip)
        assertFalse("ABCDE1234F" in rawZip)

        val read = AppBackupArchive.read(ByteArrayInputStream(zipBytes), File(scratch, "read-${reads++}"))
        val app = assertNotNull(read.app)
        assertEquals(2, app.manifest.version)
        assertNotNull(app.vaultFile)

        val plan = assertIs<AppBackupReader.Parsed.Ok>(AppBackupReader.parse(read.finance.json, read.finance.pictures, app)).plan
        assertTrue(BackupPart.Cards in plan.parts)
        assertTrue(BackupPart.Vault in plan.parts)

        // Wrong password fails cleanly on VaultMediaArchive.readLocked.
        assertEquals(
            VaultMediaArchive.ReadResult.WrongPassword,
            VaultMediaArchive.readLocked(assertNotNull(plan.vaultFile), "wrong password".toCharArray()) { _, _ -> },
        )

        // Full restore populates identities and adopts all three encrypted media blobs without zeroing caller's password array.
        val decoded = assertIs<CardsTransfer.Result.Cards>(CardsTransfer.decode(assertNotNull(plan.cardsFile), password))
        val restored = AppRestorer(context, target.container).restore(
            plan = plan,
            wanted = setOf(BackupPart.Cards, BackupPart.Vault),
            cards = decoded.cards,
            passes = decoded.passes,
            identities = decoded.identities,
            vaultPassword = password,
        )
        assertEquals("vault backup password", String(password), "AppRestorer must not zero the caller's password array")
        assertEquals(1 to 0, restored.identities)
        assertFalse(restored.identitiesFailed)
        assertEquals(3, restored.vaultMediaRestored)
        assertFalse(restored.vaultMediaFailed)

        assertEquals(listOf(sampleIdentity), target.container.identities.identities)
        assertContentEquals(frontBytes, target.container.identities.media.readBytes(frontName))
        assertContentEquals(backBytes, target.container.identities.media.readBytes(backName))
        assertContentEquals(pageBytes, target.container.identities.media.readBytes(pageName))
    }

    // ============================================================================================ VaultMediaArchive hardening

    @Test
    fun `VaultMediaArchive rejects path traversal, oversized entries, excess entry counts, and truncated ciphertext`() {
        val password = "vault security pw".toCharArray()

        fun lockedZipOf(vararg entries: Pair<String, ByteArray>): File {
            val innerZip = ByteArrayOutputStream().apply {
                ZipOutputStream(this).use { zip ->
                    zip.setLevel(Deflater.BEST_COMPRESSION)
                    for ((name, bytes) in entries) {
                        zip.putNextEntry(ZipEntry(name))
                        zip.write(bytes)
                        zip.closeEntry()
                    }
                }
            }.toByteArray()
            val lockedBytes = LockedFile.locker(password, iterations = 10_000).lock(innerZip)
            return File(scratch, "vault-${reads++}.locked").apply { writeBytes(lockedBytes) }
        }

        // Path traversal entries are rejected outright.
        for (badName in listOf("../escape.bin", "media/../escape.bin", "/etc/passwd", "media\\evil.bin")) {
            val file = lockedZipOf(badName to sampleJpeg("EVIL"))
            val result = VaultMediaArchive.readLocked(file, password) { _, _ -> }
            assertIs<VaultMediaArchive.ReadResult.Invalid>(result, badName)
        }

        // Single entry over MAX_VAULT_MEDIA_ITEM_BYTES (6 MiB zip bomb) is rejected.
        val oversized = ByteArray(AppBackupArchive.MAX_VAULT_MEDIA_ITEM_BYTES.toInt() + 1).apply {
            this[0] = 0xFF.toByte()
            this[1] = 0xD8.toByte()
            this[2] = 0xFF.toByte()
        }
        val bombFile = lockedZipOf("media/$frontName" to oversized)
        val received = mutableListOf<String>()
        assertIs<VaultMediaArchive.ReadResult.Invalid>(
            VaultMediaArchive.readLocked(bombFile, password) { name, _ -> received += name },
        )
        assertTrue(received.isEmpty())

        // More than MAX_VAULT_MEDIA_ENTRIES (256) entries is rejected.
        val tinyJpeg = sampleJpeg("OK")
        val tooManyEntries = (0..AppBackupArchive.MAX_VAULT_MEDIA_ENTRIES).map { i ->
            val hex = i.toString(16).padStart(12, '0')
            "media/vm-00000000-0000-0000-0000-$hex.bin" to tinyJpeg
        }.toTypedArray()
        assertIs<VaultMediaArchive.ReadResult.Invalid>(
            VaultMediaArchive.readLocked(lockedZipOf(*tooManyEntries), password) { _, _ -> },
        )

        // Non-JPEG payloads and invalid media filenames are ignored without invoking onMedia.
        val mixedFile = lockedZipOf(
            "media/not-a-uuid.jpg" to tinyJpeg,
            "media/$backName" to "NOT-A-JPEG-HEADER".toByteArray(),
            "media/$frontName" to tinyJpeg,
        )
        val accepted = mutableListOf<String>()
        val mixedResult = VaultMediaArchive.readLocked(mixedFile, password) { name, _ -> accepted += name }
        assertEquals(VaultMediaArchive.ReadResult.Ok(1), mixedResult)
        assertEquals(listOf(frontName), accepted)

        // Truncated multi-chunk ciphertext fails authentication when draining STREAM blocks.
        val bigJpeg = ByteArray(LockedFile.CHUNK * 2 + 256).apply {
            this[0] = 0xFF.toByte()
            this[1] = 0xD8.toByte()
            this[2] = 0xFF.toByte()
        }
        val fullFile = File(scratch, "full-vault.locked").apply {
            outputStream().use { out ->
                VaultMediaArchive.writeLocked(out, LockedFile.locker(password, iterations = 10_000), listOf(frontName)) { bigJpeg.copyOf() }
            }
        }
        val truncated = File(scratch, "truncated-vault.locked").apply {
            val all = fullFile.readBytes()
            writeBytes(all.copyOf(all.size - 128))
        }
        assertIs<VaultMediaArchive.ReadResult.Invalid>(
            VaultMediaArchive.readLocked(truncated, password) { _, _ -> },
        )
    }

    // ============================================================================================ auto_backup_vault preference & AutoBackupService

    @Test
    fun `autoBackupVault defaults to false, stays excluded from backups, survives reset, and clears on turnOff`() {
        val raw = context.getSharedPreferences("auto_backup_vault_prefs_test", Context.MODE_PRIVATE).also { it.edit().clear().commit() }
        val prefs = AppPreferences(raw)

        assertFalse(prefs.state.value.autoBackupVault)

        prefs.turnOnAutoBackup("content://tree/backups", "Backups")
        prefs.setAutoBackupVault(true)
        assertTrue(prefs.state.value.autoBackupVault)
        assertTrue(AppPreferences(raw).state.value.autoBackupVault)
        assertTrue(raw.getBoolean("auto_backup_vault", false))

        // Never exported in backup preferences and cannot be overwritten by an imported backup.
        assertFalse("auto_backup_vault" in prefs.exportAll())
        val otherRaw = context.getSharedPreferences("auto_backup_vault_other", Context.MODE_PRIVATE).also { it.edit().clear().commit() }
        val otherPrefs = AppPreferences(otherRaw)
        otherPrefs.importAll(mapOf("auto_backup_vault" to PrefValue.BooleanPref(true)))
        assertFalse(otherPrefs.state.value.autoBackupVault)

        // Preserved on settings reset (alongside all other AUTO_BACKUP_KEYS).
        prefs.resetToDefaults()
        assertTrue(prefs.state.value.autoBackupVault)
        assertTrue(AppPreferences(raw).state.value.autoBackupVault)

        // Cleared on turnOffAutoBackup().
        prefs.turnOffAutoBackup()
        assertFalse(prefs.state.value.autoBackupVault)
        assertFalse(raw.contains("auto_backup_vault"))
        assertFalse(AppPreferences(raw).state.value.autoBackupVault)

        // Searchable in SettingsCatalog on SettingsPage.Data even with Store cards off.
        val found = SettingsCatalog.search("id photos", cardsEnabled = false)
        assertTrue(found.any { it.title == "Include ID photos & scans" && it.page == SettingsPage.Data })
    }

    @Test
    fun `AutoBackupService omits app-vault-locked when autoBackupVault is off and includes it when turned on`() = runBlocking {
        val zone = ZoneId.of("Asia/Kolkata")
        val clock = Clock.fixed(now.atZone(zone).toInstant(), zone)
        val folders = FakeBackupFolders()
        val tree = "content://com.android.externalstorage.documents/tree/primary%3ABackups"
        val password = "auto backup pw 1"
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val secret = SealedSecret(File(scratch, AutoBackupService.FILE_NAME), VaultKeyProvider { key })

        val autoEnv = TestEnvironment("auto_backup_vault_service_test") { preferences, container ->
            AutoBackupService(
                preferences = preferences,
                secret = secret,
                folders = folders,
                data = { ContainerBackupData(context, container()) },
                clock = clock,
                iterations = 10_000,
            )
        }
        try {
            val frontBytes = sampleJpeg("AUTO-BACKUP-FRONT")
            assertTrue(autoEnv.container.identities.media.adoptJpeg(frontName, frontBytes))
            assertTrue(autoEnv.container.identities.add(sampleIdentity.copy(backMedia = null, pageMedia = emptyList())))

            val service = assertNotNull(autoEnv.container.autoBackup)
            service.turnOn(tree, "Backups", password.toCharArray())
            autoEnv.preferences.setAutoBackupCards(true)

            fun openAuto(fileName: String): AppBackupArchive.Contents {
                val bytes = assertNotNull(folders.folder.named(fileName)).bytes.toByteArray()
                val opening = assertIs<LockedFile.Opening.Locked>(LockedFile.open(ByteArrayInputStream(bytes)))
                val plain = assertNotNull(opening.unlock(password.toCharArray())).readBytes()
                return AppBackupArchive.read(ByteArrayInputStream(plain), File(scratch, "auto-read-${reads++}"))
            }

            // Opt-in OFF by default: identities go into cards.json v3, no app/vault.locked, manifest stays v1.
            val withoutVault = assertIs<AutoBackupOutcome.Saved>(service.backUpNow())
            val readOff = assertNotNull(openAuto(withoutVault.fileName).app)
            assertEquals(1, readOff.manifest.version)
            assertNull(readOff.vaultFile)
            val decodedCardsOff = assertIs<CardsTransfer.Result.Cards>(CardsTransfer.decode(assertNotNull(readOff.cards), password.toCharArray()))
            assertEquals(1, decodedCardsOff.identities.size)

            // Opt-in ON: emits manifest v2 with encrypted app/vault.locked holding the photo.
            autoEnv.preferences.setAutoBackupVault(true)
            val withVault = assertIs<AutoBackupOutcome.Saved>(service.backUpNow())
            val readOn = assertNotNull(openAuto(withVault.fileName).app)
            assertEquals(2, readOn.manifest.version)
            assertTrue(BackupPart.Vault.key in readOn.manifest.contents)
            val vaultFile = assertNotNull(readOn.vaultFile)
            val restoredMedia = mutableMapOf<String, ByteArray>()
            val mediaResult = VaultMediaArchive.readLocked(vaultFile, password.toCharArray()) { name, bytes ->
                restoredMedia[name] = bytes.copyOf()
            }
            assertEquals(VaultMediaArchive.ReadResult.Ok(1), mediaResult)
            assertContentEquals(frontBytes, restoredMedia[frontName])
        } finally {
            autoEnv.close()
        }
    }
}
