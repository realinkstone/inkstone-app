package moe.boundless.desktop.reader

import moe.boundless.core.model.reader.ArrayPixelGrid
import moe.boundless.core.model.reader.PageDecoding
import moe.boundless.core.model.reader.PixelGrid
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.IRect
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** One horizontal slice of a decoded page. A page is drawn from its slices so that none of them is taller than a GPU texture can be. */
internal class PageBand(
    val top: Int,
    val height: Int,
    val image: Image,
)

/**
 * A page decoded to [width] by [height] pixels, held as bands of at most [PageDecoder.BAND_HEIGHT] rows. A very tall picture (a
 * webtoon page of 16000 rows) is therefore never one texture, so the largest texture the video card allows is not a limit, and a band
 * that is off screen costs the card nothing.
 */
internal class DecodedPage(
    /** The size of the picture itself, as its header says. */
    val sourceWidth: Int,
    val sourceHeight: Int,
    /** The size it was decoded at. */
    val width: Int,
    val height: Int,
    val bands: List<PageBand>,
) : AutoCloseable {
    /** What the page costs in memory. */
    val bytes: Long = width.toLong() * height * BYTES_PER_PIXEL

    override fun close() {
        for (band in bands) band.image.close()
    }

    private companion object {
        const val BYTES_PER_PIXEL = 4L
    }
}

/**
 * Turns the bytes of a page into pixels. The size is read from the header first, so a page is laid out before it is decoded, and a
 * picture is never made bigger than it is. Decoding runs on a background thread: nothing here may be called from the one that draws.
 */
internal object PageDecoder {
    /** The most rows of a picture one texture holds. */
    const val BAND_HEIGHT: Int = 2048

    /** The widest a decoded page is made, whatever the window asks. */
    const val MAX_WIDTH: Int = 4096

    /** The most one decoded page may take. A taller one is decoded smaller, keeping its shape, instead of taking the memory. */
    const val MAX_PAGE_BYTES: Long = 256L shl 20

    /**
     * The size a picture [sourceWidth] by [sourceHeight] is decoded at for a column [targetWidth] wide: never wider than the picture
     * or [MAX_WIDTH], and never more than [MAX_PAGE_BYTES] in all.
     */
    fun sizeFor(
        sourceWidth: Int,
        sourceHeight: Int,
        targetWidth: Int,
    ): Pair<Int, Int> {
        val sw = max(1, sourceWidth)
        val width = min(min(sw, MAX_WIDTH), max(1, targetWidth))
        val height = max(1, (sourceHeight.toDouble() * width / sw).roundToInt())
        if (width.toLong() * height * BYTES_PER_PIXEL <= MAX_PAGE_BYTES) return width to height
        return PageDecoding.wholeSize(sw, sourceHeight, width, MAX_PAGE_BYTES, Int.MAX_VALUE)
    }

    /** The size of the picture in [bytes], or null for bytes no codec reads. */
    fun dims(bytes: ByteArray): PageDims? =
        try {
            Image.makeFromEncoded(bytes).use { PageDims(it.width, it.height) }.takeIf { it.width > 0 && it.height > 0 }
        } catch (e: IllegalArgumentException) {
            null
        }

    /**
     * The picture in [bytes] decoded about [targetWidth] pixels wide (never wider than the picture or [MAX_WIDTH]), or null when
     * no codec reads it or there is no memory for it.
     */
    fun decode(
        bytes: ByteArray,
        targetWidth: Int,
    ): DecodedPage? {
        val encoded =
            try {
                Image.makeFromEncoded(bytes)
            } catch (e: IllegalArgumentException) {
                return null
            }
        encoded.use { source ->
            val sw = source.width
            val sh = source.height
            if (sw <= 0 || sh <= 0) return null
            val (width, height) = sizeFor(sw, sh, targetWidth)
            val bitmap = Bitmap()
            if (!bitmap.allocPixels(ImageInfo.makeN32Premul(width, height))) return null
            val filled =
                if (width == sw && height == sh) {
                    source.readPixels(bitmap, 0, 0)
                } else {
                    bitmap.peekPixels()?.let { source.scalePixels(it, FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR), false) } == true
                }
            if (!filled) {
                bitmap.close()
                return null
            }
            bitmap.setImmutable()
            val bands = bandsOf(bitmap, width, height)
            bitmap.close()
            return bands?.let { DecodedPage(sw, sh, width, height, it) }
        }
    }

    private fun bandsOf(
        bitmap: Bitmap,
        width: Int,
        height: Int,
    ): List<PageBand>? {
        if (height <= BAND_HEIGHT) return Image.makeFromBitmap(bitmap).let { listOf(PageBand(0, height, it)) }
        val bands = ArrayList<PageBand>((height + BAND_HEIGHT - 1) / BAND_HEIGHT)
        var top = 0
        while (top < height) {
            val rows = min(BAND_HEIGHT, height - top)
            val part = Bitmap()
            if (!bitmap.extractSubset(part, IRect.makeXYWH(0, top, width, rows))) {
                bands.forEach { it.image.close() }
                return null
            }
            bands += PageBand(top, rows, Image.makeFromBitmap(part))
            part.close()
            top += rows
        }
        return bands
    }

    /**
     * A small copy of [page], [longSide] pixels on its longest side, to read the border or the edge colour from. Null for a page with
     * nothing to read.
     */
    fun grid(
        page: DecodedPage,
        longSide: Int,
    ): PixelGrid? {
        val scale = min(1.0, longSide.toDouble() / max(page.width, page.height))
        val w = max(1, (page.width * scale).roundToInt())
        val h = max(1, (page.height * scale).roundToInt())
        val surface = Surface.makeRasterN32Premul(w, h)
        val sampling = FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR)
        for (band in page.bands) {
            val dst = Rect.makeLTRB(0f, (band.top * scale).toFloat(), w.toFloat(), ((band.top + band.height) * scale).toFloat())
            surface.canvas.drawImageRect(band.image, Rect.makeWH(page.width.toFloat(), band.height.toFloat()), dst, sampling, null, true)
        }
        val bitmap = Bitmap()
        bitmap.allocPixels(ImageInfo.makeN32Premul(w, h))
        val read = surface.readPixels(bitmap, 0, 0)
        surface.close()
        if (!read) {
            bitmap.close()
            return null
        }
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) pixels[y * w + x] = bitmap.getColor(x, y) and RGB_MASK
        }
        bitmap.close()
        return ArrayPixelGrid(w, h, pixels)
    }

    private const val RGB_MASK = 0xFFFFFF
    private const val BYTES_PER_PIXEL = 4L
}
