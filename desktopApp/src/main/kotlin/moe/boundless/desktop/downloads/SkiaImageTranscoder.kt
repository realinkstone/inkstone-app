package moe.boundless.desktop.downloads

import moe.boundless.core.model.export.ImageKind
import moe.boundless.data.downloads.export.EpubImageTranscoder
import moe.boundless.data.downloads.export.TranscodedImage
import okio.Path
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import java.io.IOException
import java.nio.file.Files

/**
 * Re-encodes a page an e-reader or a PDF may not take (WebP, a bitmap) with the picture codecs the app already draws with: a picture
 * with transparency becomes a PNG, anything else a JPEG at quality 100 (a PNG whatever the picture is when [lossless]), and for a PDF ([opaque]) transparency is laid on white so
 * it is a JPEG too. The size is read from the decoded header first, so a picture of an absurd size is refused before it is drawn.
 */
internal class SkiaImageTranscoder : EpubImageTranscoder {
    override fun transcode(
        source: Path,
        target: Path,
        opaque: Boolean,
        lossless: Boolean,
    ): TranscodedImage? =
        try {
            run(source, target, opaque, lossless)
        } catch (e: IOException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        } catch (e: IllegalStateException) {
            null
        } catch (e: OutOfMemoryError) {
            null
        }

    private fun run(
        source: Path,
        target: Path,
        opaque: Boolean,
        lossless: Boolean,
    ): TranscodedImage? {
        val image = Image.makeFromEncoded(Files.readAllBytes(source.toNioPath()))
        try {
            val width = image.width
            val height = image.height
            if (width <= 0 || height <= 0 || width.toLong() * height > MAX_PIXELS) return null
            val transparent = image.imageInfo.colorInfo.alphaType != ColorAlphaType.OPAQUE
            val png = lossless || (transparent && !opaque)
            val flat = if (transparent && opaque) onWhite(image) else null
            try {
                val data =
                    (flat ?: image).encodeToData(if (png) EncodedImageFormat.PNG else EncodedImageFormat.JPEG, JPEG_QUALITY) ?: return null
                Files.write(target.toNioPath(), data.bytes)
            } finally {
                flat?.close()
            }
            return TranscodedImage(if (png) ImageKind.Png else ImageKind.Jpeg, width, height)
        } finally {
            image.close()
        }
    }

    // An opaque bitmap, so a PNG of it has no alpha channel (a PDF page takes only plain PNGs).
    private fun onWhite(image: Image): Image {
        val bitmap = Bitmap()
        bitmap.allocPixels(ImageInfo(image.width, image.height, ColorType.N32, ColorAlphaType.OPAQUE))
        try {
            val canvas = Canvas(bitmap)
            canvas.clear(WHITE)
            canvas.drawImage(image, 0f, 0f)
            canvas.close()
            return Image.makeFromBitmap(bitmap)
        } finally {
            bitmap.close()
        }
    }

    private companion object {
        const val MAX_PIXELS = 50_000_000L
        const val JPEG_QUALITY = 100
        const val WHITE = 0xFFFFFFFF.toInt()
    }
}
