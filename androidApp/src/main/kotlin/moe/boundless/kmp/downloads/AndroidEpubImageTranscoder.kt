package moe.boundless.kmp.downloads

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import moe.boundless.core.model.export.ImageKind
import moe.boundless.data.downloads.export.EpubImageTranscoder
import moe.boundless.data.downloads.export.TranscodedImage
import okio.Path
import java.io.File

/**
 * Re-encodes a page an e-reader or a PDF may not take (WebP, AVIF, a bitmap) without losing anything it had: a lossless source
 * ([lossless]) or a picture with transparency becomes a PNG, anything else a JPEG at quality 100. For a PDF ([opaque]) transparency
 * is laid on white and the result carries no alpha channel at all, which is what a PDF page takes whole. The size is read from the
 * header first, so a hostile picture is refused before it is decoded.
 */
internal class AndroidEpubImageTranscoder : EpubImageTranscoder {
    override fun transcode(
        source: Path,
        target: Path,
        opaque: Boolean,
        lossless: Boolean,
    ): TranscodedImage? =
        try {
            run(source.toFile(), target.toFile(), opaque, lossless)
        } catch (
            @Suppress("TooGenericExceptionCaught") _: Exception,
        ) {
            null
        } catch (_: OutOfMemoryError) {
            null
        }

    private fun run(
        source: File,
        target: File,
        opaque: Boolean,
        lossless: Boolean,
    ): TranscodedImage? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(source.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0 || bounds.outWidth.toLong() * bounds.outHeight > MAX_PIXELS) return null
        val bitmap =
            BitmapFactory.decodeFile(source.path, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 })
                ?: return null
        var flat: Bitmap? = null
        try {
            val png = lossless || (bitmap.hasAlpha() && !opaque)
            val picture =
                if (bitmap.hasAlpha() && opaque) {
                    onWhite(bitmap).also { flat = it }
                } else {
                    bitmap
                }
            target.outputStream().use { out ->
                val written =
                    if (png) {
                        picture.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, out)
                    } else {
                        picture.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                    }
                if (!written) return null
            }
            return TranscodedImage(if (png) ImageKind.Png else ImageKind.Jpeg, bitmap.width, bitmap.height)
        } finally {
            flat?.recycle()
            bitmap.recycle()
        }
    }

    private fun onWhite(bitmap: Bitmap): Bitmap {
        val flat = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        // Marked opaque, so an encoder writes colour only and a PNG of it has no alpha channel.
        flat.setHasAlpha(false)
        val canvas = Canvas(flat)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(bitmap, 0f, 0f, null)
        return flat
    }

    private companion object {
        const val MAX_PIXELS = 50_000_000L
        const val JPEG_QUALITY = 100
        const val PNG_QUALITY = 100
    }
}
