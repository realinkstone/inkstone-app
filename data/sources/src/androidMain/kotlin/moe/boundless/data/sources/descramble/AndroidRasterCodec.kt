package moe.boundless.data.sources.descramble

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ColorSpace
import java.io.ByteArrayOutputStream

/**
 * BitmapFactory decoding and Bitmap JPEG encoding. The size is read from the header first, so a huge picture is refused
 * before it is decoded. A wide gamut picture is brought into sRGB, so the pixels are the colours the other platforms get.
 * `getPixels` hands back straight (not premultiplied) alpha, and the JPEG encoder ignores alpha.
 */
internal class AndroidRasterCodec : RasterCodec {
    override fun decode(bytes: ByteArray): Raster? =
        try {
            readRaster(bytes)
        } catch (
            @Suppress("TooGenericExceptionCaught") _: Exception,
        ) {
            null
        } catch (_: OutOfMemoryError) {
            null
        }

    override fun encodeJpeg(
        raster: Raster,
        quality: Int,
    ): ByteArray? =
        try {
            writeJpeg(raster, quality)
        } catch (
            @Suppress("TooGenericExceptionCaught") _: Exception,
        ) {
            null
        } catch (_: OutOfMemoryError) {
            null
        }
}

private fun readRaster(bytes: ByteArray): Raster? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (!fitsRaster(bounds.outWidth, bounds.outHeight)) return null
    val options =
        BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inPreferredColorSpace = ColorSpace.get(ColorSpace.Named.SRGB)
            inScaled = false
        }
    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
    try {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        return Raster(width, height, pixels)
    } finally {
        bitmap.recycle()
    }
}

private fun writeJpeg(
    raster: Raster,
    quality: Int,
): ByteArray? {
    val bitmap = Bitmap.createBitmap(raster.pixels, raster.width, raster.height, Bitmap.Config.ARGB_8888)
    try {
        val output = ByteArrayOutputStream()
        return if (bitmap.compress(Bitmap.CompressFormat.JPEG, quality, output)) output.toByteArray() else null
    } finally {
        bitmap.recycle()
    }
}
