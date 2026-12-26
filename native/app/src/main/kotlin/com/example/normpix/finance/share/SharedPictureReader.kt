package com.example.normpix.finance.share

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import android.net.Uri
import android.provider.OpenableColumns
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * What a picture says: its [text], a piece per line in reading order; its [headline] - the figure printed largest, which
 * on a payment app's receipt is the amount (see [SharedTransactionParser.headline]); its [lines], each where it is on the
 * picture (empty when that isn't known); and the [name] of its file, which some apps write the payment into (Google
 * Pay's "… - 30.00 To UBER … on Google Pay.png").
 */
data class PictureText(
    val text: String,
    val headline: String? = null,
    val lines: List<PictureLine> = emptyList(),
    val name: String? = null,
) {
    /** Already sorted when building the text for the review sheet. A copy with different lines starts fresh. */
    internal var orderedRows: List<ReceiptRow>? = null
        private set

    internal companion object {
        fun fromLines(lines: List<PictureLine>, name: String?): PictureText {
            val rows = ReceiptLayout.rowsOf(lines)
            val text = rows.joinToString("\n") { row -> row.cells.joinToString("\n") { it.text.trim() } }
            return PictureText(text, SharedTransactionParser.headline(lines), lines, name).also { it.orderedRows = rows }
        }
    }
}

/** Reads the text in a picture (a payment app's receipt screenshot, a photo of a bill). */
fun interface SharedPictureReader {
    /** The picture's text, or null when there is none or it can't be read (not a picture, no longer readable, too slow). */
    suspend fun read(picture: Uri): PictureText?
}

/** Reads nothing: where there is no text recognizer (tests). */
object NoSharedPictureReader : SharedPictureReader {
    override suspend fun read(picture: Uri): PictureText? = null
}

/**
 * Reads a shared picture's text on this phone with ML Kit's bundled recognizer - the one card scanning uses - so the
 * picture never leaves the device (the app reaches no server but GitHub, for its own updates). The picture is read
 * straight from the app that shared it and is never copied or kept.
 */
class MlKitSharedPictureReader(private val context: Context) : SharedPictureReader {
    override suspend fun read(picture: Uri): PictureText? = try {
        withTimeoutOrNull(TIMEOUT_MS) {
            withContext(Dispatchers.IO) {
                val bitmap = decodePicture(context.contentResolver, picture, MAX_SIDE) ?: return@withContext null
                val found = recognize(bitmap)
                val lines = found.textBlocks.flatMap { block -> block.lines.flatMap(::piecesOf) }
                val name = pictureName(context.contentResolver, picture)
                if (lines.isEmpty()) PictureText(found.text, name = name) else PictureText.fromLines(lines, name)
            }
        }?.takeIf { it.text.isNotBlank() }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }

    // Cancelling a coroutine does not cancel ML Kit. Keep its input alive until the task finishes,
    // then release it before assembling the receipt or querying the provider for the file name.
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
                else continuation.resumeWithException(task.exception ?: IllegalStateException("Reading stopped"))
            }
        } catch (e: Throwable) {
            release()
            throw e
        }
    }

    /** A recognized line as pieces: its words, each with any ₹ read as a digit put back, apart where a wide gap parts them. */
    private fun piecesOf(line: Text.Line): List<PictureLine> {
        val words = line.elements.mapNotNull { word ->
            val box = word.boundingBox ?: return@mapNotNull null
            val sure = if (!rupeeFront.matches(word.text)) emptyList() else try {
                word.symbols.map { it.confidence }
            } catch (_: RuntimeException) {
                emptyList()
            }
            PictureLine(rupeeRestored(word.text, sure), box.left, box.top, box.right, box.bottom)
        }
        if (words.isNotEmpty()) return splitAtGaps(words)
        val box = line.boundingBox ?: return emptyList()
        return listOf(PictureLine(line.text, box.left, box.top, box.right, box.bottom))
    }

    private companion object {
        const val MAX_SIDE = 3_000
        const val TIMEOUT_MS = 20_000L
    }
}

/** The name of the file at [uri], as the app that shared it gives it; null when it gives none. Never throws. */
internal fun pictureName(resolver: ContentResolver, uri: Uri): String? = try {
    if (uri.scheme == ContentResolver.SCHEME_CONTENT) {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    } else {
        null
    }
} catch (_: Exception) {
    null
}

/** How unsure of a character the recognizer is when it is reading a ₹ it has no letter for (as "7", "2" or "Z"). */
private const val RUPEE_DOUBT = 0.25f

/**
 * A figure with something in front that may be a ₹: "730", "Z10", "7360", "21,250.50" - behind the sign of a debit or a credit
 * where the app prints one ("-₹199" read as "-7199" or "-Z199": Kotak 811). The sign is any dash the recognizer gives.
 */
private val rupeeFront = Regex("""^([+\-‐-―−]?)[\dA-Za-z%*?]\d(?:[\d,]{0,8}\d)?(?:\.\d{1,2})?$""")

/**
 * [word] with the character in front of its figure put back as the ₹ it stands for - its first, or the one after a sign. The
 * recognizer has no ₹, and reads one as "7", "2" or "Z" - scoring that character far below the digits after it ([sure], one
 * score per character: 0.07-0.12 against 0.6-0.95 on real PhonePe, Google Pay and Kotak 811 receipts, where a real digit beside
 * a ₹ it swallowed still scores 0.29 or more). Unchanged unless [word] is a figure whose mark is that unsure.
 */
internal fun rupeeRestored(word: String, sure: List<Float>): String {
    if (sure.size != word.length) return word
    val at = rupeeFront.matchEntire(word)?.groupValues?.get(1)?.length ?: return word
    val mark = sure[at]
    if (mark >= RUPEE_DOUBT || mark >= sure.drop(at + 1).min() / 2) return word
    return word.substring(0, at) + "₹" + word.substring(at + 1)
}

/** Wider than this many times the text's height, a gap between two words parts them into pieces: a name, and far right, the amount. */
private const val WORD_GAP = 2

/**
 * Wider than this many times the text's height, the gap after a lone letter or two parts them from what follows: an
 * avatar's letter in its circle ("G", left of "Google") or an icon read as one ("E", left of "Payment Details") - where
 * an initial in a name ("S Suresh") is a space away.
 */
private const val ICON_GAP = 1

private val iconLetters = Regex("""^\p{L}{1,2}\)?$""")

/** A recognized line's words as pieces: the words run together again, apart where a wide gap parts them. */
internal fun splitAtGaps(words: List<PictureLine>): List<PictureLine> {
    val pieces = mutableListOf<MutableList<PictureLine>>()
    for (word in words.sortedBy { it.left }) {
        val piece = pieces.lastOrNull()
        val last = piece?.last()
        val height = maxOf(last?.height ?: 0, word.height)
        val gap = word.left - (last?.right ?: 0)
        val icon = piece?.size == 1 && iconLetters.matches(last!!.text) && gap > ICON_GAP * height
        if (last != null && gap <= WORD_GAP * height && !icon) piece += word else pieces += mutableListOf(word)
    }
    return pieces.map { piece ->
        PictureLine(piece.joinToString(" ") { it.text }, piece.minOf { it.left }, piece.minOf { it.top }, piece.maxOf { it.right }, piece.maxOf { it.bottom })
    }
}

/**
 * The picture at [uri], upright (a camera photo's EXIF orientation applied) and scaled down by powers of two until its
 * longer side is at most [maxSide] - a screenshot stays as it is. Null when it isn't a picture or can't be opened.
 */
internal fun decodePicture(resolver: ContentResolver, uri: Uri, maxSide: Int): Bitmap? {
    // Measuring only: decodeStream returns null by design here and fills in the size.
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    val measuring = resolver.openInputStream(uri) ?: return null
    measuring.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSide) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
    val orientation = try {
        resolver.openInputStream(uri)?.use {
            ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }
    } catch (_: Exception) {
        null
    }
    val transform = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> transform.setScale(-1f, 1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> transform.setScale(1f, -1f)
        ExifInterface.ORIENTATION_ROTATE_90 -> transform.setRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> transform.setRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> transform.setRotate(270f)
        ExifInterface.ORIENTATION_TRANSPOSE, ExifInterface.ORIENTATION_TRANSVERSE -> {
            transform.setRotate(if (orientation == ExifInterface.ORIENTATION_TRANSPOSE) 90f else 270f)
            transform.postScale(-1f, 1f)
        }
        else -> return decoded
    }
    val upright = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, transform, true)
    if (upright !== decoded) decoded.recycle()
    return upright
}
