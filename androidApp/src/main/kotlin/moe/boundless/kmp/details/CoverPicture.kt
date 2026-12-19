package moe.boundless.kmp.details

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Turns a picture the reader picked into a cover file: decoded no wider than 1200 px, upright by its EXIF turn, and kept as a JPEG at
 * quality 90 in the cache (the Flutter picker asks for the same). The cover is only ever drawn at poster size, so a full camera photo
 * would be megabytes for nothing.
 */
internal object CoverPicture {
    const val MAX_WIDTH: Int = 1200
    const val QUALITY: Int = 90

    /** The power of two to subsample a picture [width] wide by so it stays at least [max] wide, 1 when it is already narrow enough. */
    fun sampleSize(
        width: Int,
        max: Int = MAX_WIDTH,
    ): Int {
        var sample = 1
        while (width / (sample * 2) >= max) sample *= 2
        return sample
    }

    /** The size [width] by [height] scaled down to be [max] wide, or unchanged when it is not wider than that. */
    fun fit(
        width: Int,
        height: Int,
        max: Int = MAX_WIDTH,
    ): Pair<Int, Int> =
        if (width <= max) {
            width to height
        } else {
            max to (height.toLong() * max / width).toInt().coerceAtLeast(1)
        }

    /** The clockwise degrees an EXIF [orientation] says a picture is turned by. */
    fun degrees(orientation: Int): Int =
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }

    /** The path of the JPEG made from [uri], or null when it cannot be read as a picture. */
    suspend fun prepare(
        context: Context,
        uri: Uri,
    ): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                val resolver = context.contentResolver
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
                val options = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth) }
                val decoded =
                    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return@runCatching null
                val turn =
                    resolver.openInputStream(uri)?.use { degrees(ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) } ?: 0
                val upright =
                    if (turn ==
                        0
                    ) {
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
                val (width, height) = fit(upright.width, upright.height)
                val scaled = if (width == upright.width) upright else Bitmap.createScaledBitmap(upright, width, height, true)
                val folder = File(context.cacheDir, FOLDER).apply { mkdirs() }
                val file = File(folder, "cover-${System.nanoTime()}.jpg")
                file.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
                if (scaled !== upright) scaled.recycle()
                if (upright !== decoded) upright.recycle()
                decoded.recycle()
                file.absolutePath
            }.getOrNull()
        }

    /** A new empty file a camera app writes its photo to, in the folder the file provider shares. */
    fun captureFile(context: Context): File {
        val folder = File(context.cacheDir, CAPTURE_FOLDER).apply { mkdirs() }
        return File(folder, "capture-${System.nanoTime()}.jpg")
    }

    private const val FOLDER = "cover-pick"
    private const val CAPTURE_FOLDER = "cover-capture"
}
