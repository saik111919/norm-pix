package com.example.normpix.wallet

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import com.example.normpix.finance.share.decodePicture
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Fields pulled off a photographed card via on-device OCR. Any field can be null if it wasn't confidently found. */
data class ScannedCardData(
    val cardNumber: String? = null,
    val expiryMonth: String? = null,
    val expiryYear: String? = null,
    val cardholderName: String? = null,
) {
    val isEmpty: Boolean get() = cardNumber == null && expiryMonth == null && expiryYear == null && cardholderName == null

    // Never print card data to logs.
    override fun toString(): String = "ScannedCardData(redacted)"
}

/** The OCR step failed in a way the caller should tell the user about. */
class CardScanException(message: String) : Exception(message)

/**
 * Parses the printed number, name and expiry out of recognized card text. CVV
 * is deliberately never parsed - it isn't meant to be captured this casually,
 * and the user should always type that one themselves.
 */
object CardTextParser {
    private val skipWords = setOf(
        "VALID", "THRU", "FROM", "MEMBER", "SINCE", "CARD", "BANK", "DEBIT", "CREDIT",
        "VISA", "MASTERCARD", "RUPAY", "EXPIRES", "GOOD",
    )
    private val numberPattern = Regex("(?:\\d[ -]?){12,19}")
    // Four-digit years first: with "\d{2}|\d{4}" the match would stop at "20" in "12/2031".
    private val expiryPattern = Regex("(0[1-9]|1[0-2])\\s*/\\s*(\\d{4}|\\d{2})(?!\\d)")
    private val capsNamePattern = Regex("^[A-Z][A-Z .]{4,26}$")

    fun parse(text: String): ScannedCardData {
        var cardNumber: String? = null
        for (match in numberPattern.findAll(text)) {
            val digits = match.value.filter { it in '0'..'9' }
            if (digits.length !in 12..19) continue
            if (cardNumber == null || digits.length > cardNumber.length) cardNumber = digits
        }

        var month: String? = null
        var year: String? = null
        expiryPattern.find(text)?.let { match ->
            month = match.groupValues[1]
            val raw = match.groupValues[2]
            year = if (raw.length == 4) raw.substring(2) else raw
        }

        var name: String? = null
        for (line in text.split('\n').map { it.trim() }.filter { it.isNotEmpty() }) {
            if (!capsNamePattern.matches(line)) continue
            val words = line.split(Regex("\\s+"))
            if (words.size < 2) continue
            if (words.any { it in skipWords }) continue
            name = line
            break
        }
        return ScannedCardData(cardNumber, month, year, name)
    }
}

/**
 * Photo capture + on-device OCR. The photo is taken by the system camera app
 * into the app's private cache (so no camera permission is needed), read by
 * the bundled ML Kit text recognizer, and deleted straight afterwards - it
 * shows the full card face and must not outlive OCR.
 */
class CardScanner(private val context: Context) {
    /** A fresh, empty file in the cache plus the content URI the camera app should write to. */
    fun newPhotoTarget(): Pair<File, Uri> {
        val dir = File(context.cacheDir, "scan").apply { mkdirs() }
        val file = File(dir, "card-${UUID.randomUUID()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.scanfiles", file)
        return file to uri
    }

    /** Recognizes the text in [photo] and parses it off the main thread. Always deletes [photo]. */
    suspend fun read(photo: File): ScannedCardData {
        try {
            val found = withTimeoutOrNull(TIMEOUT_MS) {
                withContext(Dispatchers.IO) {
                    val bitmap = decodePicture(context.contentResolver, Uri.fromFile(photo), MAX_SIDE) ?: return@withContext null
                    recognize(bitmap)
                }
            } ?: throw CardScanException("Couldn't read that photo - try again with better lighting, or enter the details manually.")
            return CardTextParser.parse(found.text)
        } catch (e: CardScanException) {
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            throw CardScanException("Couldn't read that photo - try again with better lighting, or enter the details manually.")
        } catch (_: OutOfMemoryError) {
            throw CardScanException("Couldn't read that photo - try again with better lighting, or enter the details manually.")
        } finally {
            withContext(Dispatchers.IO) { photo.delete() }
        }
    }

    private suspend fun recognize(bitmap: Bitmap): Text = suspendCancellableCoroutine { continuation ->
        val recognizer = try {
            TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        } catch (e: Throwable) {
            bitmap.recycle()
            throw e
        }
        fun release() {
            recognizer.close()
            bitmap.recycle()
        }
        try {
            recognizer.process(InputImage.fromBitmap(bitmap, 0)).addOnCompleteListener { task ->
                release()
                if (task.isSuccessful) continuation.resume(task.result)
                else continuation.resumeWithException(task.exception ?: IllegalStateException("Card scan stopped"))
            }
        } catch (e: Throwable) {
            release()
            throw e
        }
    }

    /** Removes a photo target that was never used (the user cancelled). */
    fun discard(photo: File) {
        photo.delete()
    }

    companion object {
        private const val SCAN_DIR = "scan"
        private const val MAX_SIDE = 3_000
        private const val TIMEOUT_MS = 20_000L

        /** Removes any card-scan photos left in cache by an interrupted scan or process kill. */
        fun sweep(context: Context) {
            File(context.cacheDir, SCAN_DIR).listFiles()?.forEach { it.delete() }
        }
    }
}

/**
 * Launches the system camera into a private cache file, surviving Activity recreation by storing the file path (String) in
 * [rememberSaveable] and keeping [lock] open across the external camera trip.
 */
@Composable
internal fun rememberCameraCapture(
    lock: AppLockService,
    newTarget: () -> Pair<File, Uri>,
    onCaptured: (File, Uri) -> Unit,
    onCancelled: (File) -> Unit = { it.delete() },
    onLaunchError: () -> Unit = {},
): () -> Unit {
    var pendingPath by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingUriString by rememberSaveable { mutableStateOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val path = pendingPath
        val uriStr = pendingUriString
        pendingPath = null
        pendingUriString = null
        if (path == null) return@rememberLauncherForActivityResult
        val file = File(path)
        if (!taken) {
            onCancelled(file)
            return@rememberLauncherForActivityResult
        }
        val uri = uriStr?.let(Uri::parse) ?: Uri.fromFile(file)
        onCaptured(file, uri)
    }
    return remember(lock, newTarget, launcher, onCaptured, onCancelled, onLaunchError) {
        {
            val (file, uri) = newTarget()
            pendingPath = file.absolutePath
            pendingUriString = uri.toString()
            try {
                lock.expectExternalActivity()
                launcher.launch(uri)
            } catch (_: Exception) {
                lock.cancelExternalActivity()
                file.delete()
                pendingPath = null
                pendingUriString = null
                onLaunchError()
            }
        }
    }
}
