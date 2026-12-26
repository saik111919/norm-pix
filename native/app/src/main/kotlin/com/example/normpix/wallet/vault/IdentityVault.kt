package com.example.normpix.wallet.vault

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.pdf.LoadParams
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.annotation.RequiresApi
import androidx.core.graphics.createBitmap
import androidx.exifinterface.media.ExifInterface
import com.example.normpix.storage.KeystoreKeyProvider
import com.example.normpix.storage.SealedFile
import com.example.normpix.storage.VaultKeyProvider
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** The identity vault could not be read or written (a damaged file, or its key is gone). */
class IdentityVaultException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Local-only encrypted storage for [StoredIdentity] entries. */
interface IdentityVault {
    /** Every stored identity or document, or none on first run. Throws [IdentityVaultException] if unreadable. */
    suspend fun load(): List<StoredIdentity>

    /** Replaces the stored identities and documents. */
    suspend fun save(identities: List<StoredIdentity>)

    /** Erases every stored identity without reading any. */
    suspend fun clear() {
        save(emptyList())
    }
}

/**
 * Identities and documents as one AES-256-GCM encrypted file of their own, backed by [SealedFile] (atomic `.tmp` +
 * `fd.sync()` + rename, v1 `"vault_docs"` AAD domain separation).
 */
class FileIdentityVault(
    private val file: File,
    private val keys: VaultKeyProvider = KeystoreKeyProvider(),
) : IdentityVault {
    private val lock = Mutex()
    private val store = SealedFile(file, keys, purpose = PURPOSE)

    override suspend fun load(): List<StoredIdentity> = withContext(Dispatchers.IO) {
        lock.withLock {
            if (!store.exists) return@withLock emptyList()
            try {
                val clear = store.open() ?: return@withLock emptyList()
                try {
                    (Json.parseToJsonElement(clear.toString(Charsets.UTF_8)) as JsonArray)
                        .map { StoredIdentity.fromJson(it as JsonObject) }
                } finally {
                    clear.fill(0)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                throw IdentityVaultException("Your IDs and documents can't be read on this device.", e)
            }
        }
    }

    override suspend fun save(identities: List<StoredIdentity>) {
        withContext(Dispatchers.IO) {
            lock.withLock {
                try {
                    val clear = Json.encodeToString(
                        JsonElement.serializer(),
                        JsonArray(identities.map { it.toJson() }),
                    ).toByteArray(Charsets.UTF_8)
                    try {
                        store.seal(clear)
                    } finally {
                        clear.fill(0)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    throw IdentityVaultException("Your IDs and documents couldn't be saved.", e)
                }
            }
        }
    }

    override suspend fun clear() {
        withContext(Dispatchers.IO) {
            lock.withLock {
                try {
                    check(store.delete()) { "could not delete the identity vault file" }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    throw IdentityVaultException("Your IDs and documents couldn't be erased.", e)
                }
            }
        }
    }

    companion object {
        const val PURPOSE = "vault_docs"
    }
}

/** Identities kept in memory only: for sample data and unit tests. */
class InMemoryIdentityVault(initial: List<StoredIdentity> = emptyList()) : IdentityVault {
    @Volatile private var identities = initial

    override suspend fun load(): List<StoredIdentity> = identities

    override suspend fun save(identities: List<StoredIdentity>) {
        this.identities = identities
    }
}

/** Outcome of rendering and sealing pages from a PDF document into [VaultMediaStore]. */
sealed interface PdfImportResult {
    data class Pages(val mediaNames: List<String>, val totalPages: Int) : PdfImportResult

    data object PasswordRequired : PdfImportResult

    data object PasswordUnsupportedOnAndroid : PdfImportResult

    data class Failed(val reason: String) : PdfImportResult
}

/** Encrypted local store for identity card photos and rendered PDF pages. */
interface VaultMediaStore {
    suspend fun saveImage(uri: Uri): String?

    suspend fun saveImageFile(file: File): String?

    suspend fun savePdfPages(
        uri: Uri,
        password: String? = null,
        maxPages: Int = StoredIdentity.MAX_PDF_PAGES,
    ): PdfImportResult

    suspend fun readBytes(name: String): ByteArray?

    suspend fun adoptJpeg(name: String, jpegBytes: ByteArray): Boolean

    suspend fun listNames(): Set<String>

    suspend fun delete(name: String)

    suspend fun sweep(keep: Set<String>)
}

/**
 * Stores every vault image and PDF page render as an individual AES-256-GCM [SealedFile] under `noBackupFilesDir/vault_media`
 * with `"vault_media"` AAD domain separation. Re-encoding as JPEG strips camera EXIF metadata and caps memory and disk footprint.
 */
class FileVaultMediaStore(
    private val context: Context,
    private val dir: File = File(context.noBackupFilesDir, DIR_NAME),
    private val keys: VaultKeyProvider = KeystoreKeyProvider(),
) : VaultMediaStore {

    override suspend fun saveImage(uri: Uri): String? = saveImageFromStream {
        context.contentResolver.openInputStream(uri)
    }

    override suspend fun saveImageFile(file: File): String? {
        if (!file.isFile) return null
        return saveImageFromStream { file.inputStream() }
    }

    private suspend fun saveImageFromStream(openStream: () -> InputStream?): String? {
        var writtenName: String? = null
        return try {
            withContext(Dispatchers.IO) {
                try {
                    val bitmap = decodeAndNormalizeBitmap(openStream) ?: return@withContext null
                    try {
                        encodeAndSealBitmap(bitmap)?.also { writtenName = it }
                    } finally {
                        bitmap.recycle()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                } catch (_: OutOfMemoryError) {
                    null
                }
            }
        } catch (e: CancellationException) {
            writtenName?.let { deleteQuietly(it) }
            throw e
        }
    }

    override suspend fun savePdfPages(
        uri: Uri,
        password: String?,
        maxPages: Int,
    ): PdfImportResult {
        val created = mutableListOf<String>()
        return try {
            withContext(Dispatchers.IO) {
                if (maxPages <= 0) return@withContext PdfImportResult.Failed("No pages requested.")
                val pfd = try {
                    context.contentResolver.openFileDescriptor(uri, "r")
                } catch (e: SecurityException) {
                    return@withContext PdfImportResult.Failed(e.message ?: "Permission denied for PDF.")
                } catch (e: Exception) {
                    return@withContext PdfImportResult.Failed(e.message ?: "Could not open PDF.")
                } ?: return@withContext PdfImportResult.Failed("Could not open PDF.")

                try {
                    pfd.use { descriptor ->
                        val renderer = openPdfRenderer(descriptor, password)
                        renderer.use { pdf ->
                            val totalPages = pdf.pageCount
                            if (totalPages <= 0) {
                                return@withContext PdfImportResult.Failed("This PDF has no pages.")
                            }
                            val count = minOf(totalPages, maxPages)
                            for (index in 0 until count) {
                                pdf.openPage(index).use { page ->
                                    val pageW = page.width.coerceAtLeast(1)
                                    val pageH = page.height.coerceAtLeast(1)
                                    val scale = MAX_SIDE.toFloat() / maxOf(pageW, pageH).toFloat()
                                    val targetW = (pageW * scale).roundToInt().coerceIn(1, MAX_SIDE)
                                    val targetH = (pageH * scale).roundToInt().coerceIn(1, MAX_SIDE)
                                    val bitmap = createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                                    try {
                                        Canvas(bitmap).drawColor(Color.WHITE)
                                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                        val name = encodeAndSealBitmap(bitmap)
                                            ?: throw IOException("Could not save rendered PDF page.")
                                        created += name
                                    } finally {
                                        bitmap.recycle()
                                    }
                                }
                            }
                            PdfImportResult.Pages(mediaNames = created.toList(), totalPages = totalPages)
                        }
                    }
                } catch (e: CancellationException) {
                    cleanupCreated(created)
                    throw e
                } catch (_: SecurityException) {
                    cleanupCreated(created)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                        PdfImportResult.PasswordRequired
                    } else {
                        PdfImportResult.PasswordUnsupportedOnAndroid
                    }
                } catch (e: Exception) {
                    cleanupCreated(created)
                    PdfImportResult.Failed(e.message ?: "Could not import PDF.")
                } catch (_: OutOfMemoryError) {
                    cleanupCreated(created)
                    PdfImportResult.Failed("PDF page is too large to render.")
                }
            }
        } catch (e: CancellationException) {
            cleanupCreated(created)
            throw e
        }
    }

    override suspend fun readBytes(name: String): ByteArray? = withContext(Dispatchers.IO) {
        if (!isVaultMediaName(name)) return@withContext null
        try {
            SealedFile(File(dir, name), keys, purpose = PURPOSE).open()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    override suspend fun adoptJpeg(name: String, jpegBytes: ByteArray): Boolean = withContext(Dispatchers.IO) {
        if (!isVaultMediaName(name) || !isValidJpeg(jpegBytes)) return@withContext false
        try {
            dir.mkdirs()
            SealedFile(File(dir, name), keys, purpose = PURPOSE).seal(jpegBytes)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    override suspend fun listNames(): Set<String> = withContext(Dispatchers.IO) {
        dir.listFiles()
            ?.asSequence()
            ?.filter { it.isFile && isVaultMediaName(it.name) }
            ?.mapTo(HashSet()) { it.name }
            ?: emptySet()
    }

    override suspend fun delete(name: String) {
        withContext(Dispatchers.IO) {
            if (!isVaultMediaName(name)) return@withContext
            deleteQuietly(name)
        }
    }

    override suspend fun sweep(keep: Set<String>) {
        withContext(Dispatchers.IO) {
            dir.listFiles()?.forEach { file ->
                if (file.isFile && file.name.startsWith("vm-") && file.name.endsWith(".bin") && file.name !in keep) {
                    file.delete()
                }
            }
        }
    }

    private fun openPdfRenderer(pfd: ParcelFileDescriptor, password: String?): PdfRenderer =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM && password != null) {
            Api35PdfRenderer.open(pfd, password)
        } else {
            PdfRenderer(pfd)
        }

    private fun decodeAndNormalizeBitmap(openStream: () -> InputStream?): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val measureStream = openStream() ?: return null
        measureStream.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_SIDE * 2) sample *= 2
        val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = openStream()?.use { BitmapFactory.decodeStream(it, null, decodeOptions) } ?: return null

        val orientation = try {
            openStream()?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }

        val srcW = decoded.width
        val srcH = decoded.height
        val swapsDimensions = orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
            orientation == ExifInterface.ORIENTATION_ROTATE_270 ||
            orientation == ExifInterface.ORIENTATION_TRANSPOSE ||
            orientation == ExifInterface.ORIENTATION_TRANSVERSE
        val orientedW = if (swapsDimensions) srcH else srcW
        val orientedH = if (swapsDimensions) srcW else srcH
        val longest = maxOf(orientedW, orientedH)
        val scale = if (longest > MAX_SIDE) MAX_SIDE.toFloat() / longest.toFloat() else 1f

        val needsTransform = orientation != ExifInterface.ORIENTATION_NORMAL &&
            orientation != ExifInterface.ORIENTATION_UNDEFINED
        if (!needsTransform && scale == 1f && !decoded.hasAlpha()) {
            return decoded
        }

        val targetW = (orientedW * scale).roundToInt().coerceAtLeast(1)
        val targetH = (orientedH * scale).roundToInt().coerceAtLeast(1)
        val matrix = Matrix().apply {
            postTranslate(-srcW / 2f, -srcH / 2f)
            when (orientation) {
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> postScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> postScale(1f, -1f)
                ExifInterface.ORIENTATION_ROTATE_90 -> postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> postRotate(270f)
                ExifInterface.ORIENTATION_TRANSPOSE -> {
                    postRotate(90f)
                    postScale(-1f, 1f)
                }
                ExifInterface.ORIENTATION_TRANSVERSE -> {
                    postRotate(270f)
                    postScale(-1f, 1f)
                }
            }
            if (scale != 1f) postScale(scale, scale)
            postTranslate(targetW / 2f, targetH / 2f)
        }

        val out = createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        return try {
            val canvas = Canvas(out)
            canvas.drawColor(Color.WHITE)
            canvas.drawBitmap(decoded, matrix, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
            out
        } catch (e: Throwable) {
            out.recycle()
            throw e
        } finally {
            decoded.recycle()
        }
    }

    private fun encodeAndSealBitmap(bitmap: Bitmap): String? {
        val out = ByteArrayOutputStream()
        if (!bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)) return null
        val jpeg = out.toByteArray()
        return try {
            if (!isValidJpeg(jpeg)) return null
            val name = newVaultMediaName()
            dir.mkdirs()
            SealedFile(File(dir, name), keys, purpose = PURPOSE).seal(jpeg)
            name
        } finally {
            jpeg.fill(0)
        }
    }

    private fun cleanupCreated(names: List<String>) {
        names.forEach(::deleteQuietly)
    }

    private fun deleteQuietly(name: String) {
        if (!isVaultMediaName(name)) return
        runCatching { SealedFile(File(dir, name), keys, purpose = PURPOSE).delete() }
    }

    private object Api35PdfRenderer {
        @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
        fun open(pfd: ParcelFileDescriptor, password: String): PdfRenderer {
            val params = LoadParams.Builder().setPassword(password).build()
            return PdfRenderer(pfd, params)
        }
    }

    companion object {
        const val DIR_NAME = "vault_media"
        const val PURPOSE = "vault_media"
        const val MAX_SIDE = 1600
        const val JPEG_QUALITY = 84
        const val MAX_JPEG_BYTES = 4 * 1024 * 1024
    }
}

/** In-memory [VaultMediaStore] for unit tests and sample data. */
class InMemoryVaultMediaStore(
    initial: Map<String, ByteArray> = emptyMap(),
) : VaultMediaStore {
    private val items = ConcurrentHashMap<String, ByteArray>().apply {
        initial.forEach { (name, bytes) ->
            if (isVaultMediaName(name)) put(name, bytes.copyOf())
        }
    }

    override suspend fun saveImage(uri: Uri): String? = null

    override suspend fun saveImageFile(file: File): String? = null

    override suspend fun savePdfPages(
        uri: Uri,
        password: String?,
        maxPages: Int,
    ): PdfImportResult = PdfImportResult.Failed("PDF import is unavailable in memory-only mode.")

    override suspend fun readBytes(name: String): ByteArray? {
        if (!isVaultMediaName(name)) return null
        return items[name]?.copyOf()
    }

    override suspend fun adoptJpeg(name: String, jpegBytes: ByteArray): Boolean {
        if (!isVaultMediaName(name) || !isValidJpeg(jpegBytes)) return false
        items[name] = jpegBytes.copyOf()
        return true
    }

    override suspend fun listNames(): Set<String> = items.keys.toSet()

    override suspend fun delete(name: String) {
        if (!isVaultMediaName(name)) return
        items.remove(name)
    }

    override suspend fun sweep(keep: Set<String>) {
        items.keys.retainAll(keep)
    }
}

private fun isValidJpeg(bytes: ByteArray): Boolean =
    bytes.size in 3..FileVaultMediaStore.MAX_JPEG_BYTES &&
        bytes[0] == 0xFF.toByte() &&
        bytes[1] == 0xD8.toByte() &&
        bytes[2] == 0xFF.toByte()
