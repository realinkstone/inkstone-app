package moe.boundless.kmp.settings.account

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.boundless.data.account.ProfileImageKind
import java.io.ByteArrayOutputStream

/** A finished picture ready to send: [bytes] of type [mime]. */
internal class PreparedPicture(
    val bytes: ByteArray,
    val mime: String,
)

/**
 * Makes the picture a reader chose into what the site stores: a square 512 pixel JPEG for the profile picture, a wide 1600 by 600
 * JPEG for the background, both cropped from the middle and squeezed under the site's size limit. A GIF is sent as it is, because
 * drawing it would lose the animation; the site refuses it for an account that may not have one.
 */
internal object ProfilePicture {
    private const val AVATAR_SIDE = 512
    private const val BANNER_WIDTH = 1600
    private const val BANNER_HEIGHT = 600
    private const val AVATAR_LIMIT = 900_000
    private const val BANNER_LIMIT = 1_800_000
    private const val GIF_LIMIT = 19_000_000
    private const val START_QUALITY = 90
    private const val LOWEST_QUALITY = 40
    private const val QUALITY_STEP = 10

    suspend fun prepare(
        context: Context,
        uri: Uri,
        kind: ProfileImageKind,
    ): PreparedPicture? =
        withContext(Dispatchers.IO) {
            runCatching {
                val resolver = context.contentResolver
                if (resolver.getType(uri) == "image/gif") {
                    val raw = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching null
                    return@runCatching if (raw.size <= GIF_LIMIT) PreparedPicture(raw, "image/gif") else null
                }
                val (targetWidth, targetHeight, limit) =
                    if (kind == ProfileImageKind.Avatar) {
                        Triple(AVATAR_SIDE, AVATAR_SIDE, AVATAR_LIMIT)
                    } else {
                        Triple(BANNER_WIDTH, BANNER_HEIGHT, BANNER_LIMIT)
                    }
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= targetWidth && bounds.outHeight / (sample * 2) >= targetHeight) sample *= 2
                val options = BitmapFactory.Options().apply { inSampleSize = sample }
                val decoded =
                    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return@runCatching null
                val turn =
                    resolver.openInputStream(uri)?.use { degrees(ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) } ?: 0
                val upright =
                    if (turn == 0) {
                        decoded
                    } else {
                        Bitmap.createBitmap(
                            decoded,
                            0,
                            0,
                            decoded.width,
                            decoded.height,
                            Matrix().apply { postRotate(turn.toFloat()) },
                            true,
                        )
                    }
                val cropped = crop(upright, targetWidth, targetHeight)
                var quality = START_QUALITY
                var out: ByteArray
                do {
                    out = ByteArrayOutputStream().also { cropped.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()
                    quality -= QUALITY_STEP
                } while (out.size > limit && quality >= LOWEST_QUALITY)
                if (cropped !== upright) cropped.recycle()
                if (upright !== decoded) upright.recycle()
                decoded.recycle()
                if (out.size <= limit) PreparedPicture(out, "image/jpeg") else null
            }.getOrNull()
        }

    // The middle of [source] with the shape of the target, scaled to the target's size (never enlarged past the source).
    private fun crop(
        source: Bitmap,
        targetWidth: Int,
        targetHeight: Int,
    ): Bitmap {
        val wanted = targetWidth.toFloat() / targetHeight
        val have = source.width.toFloat() / source.height
        val cropWidth = if (have > wanted) (source.height * wanted).toInt() else source.width
        val cropHeight = if (have > wanted) source.height else (source.width / wanted).toInt()
        val left = (source.width - cropWidth) / 2
        val top = (source.height - cropHeight) / 2
        val piece = Bitmap.createBitmap(source, left, top, cropWidth.coerceAtLeast(1), cropHeight.coerceAtLeast(1))
        val scale = minOf(1f, targetWidth.toFloat() / piece.width)
        if (scale == 1f) return piece
        val scaled = Bitmap.createScaledBitmap(piece, targetWidth, targetHeight, true)
        if (scaled !== piece && piece !== source) piece.recycle()
        return scaled
    }

    private fun degrees(orientation: Int): Int =
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
}
