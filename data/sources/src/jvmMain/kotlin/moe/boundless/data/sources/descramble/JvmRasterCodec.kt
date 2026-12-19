package moe.boundless.data.sources.descramble

import java.awt.color.ColorSpace
import java.awt.image.BufferedImage
import java.awt.image.IndexColorModel
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import javax.imageio.stream.ImageInputStream
import javax.imageio.stream.MemoryCacheImageInputStream
import javax.imageio.stream.MemoryCacheImageOutputStream

private const val OPAQUE = 0xFF
private const val BYTE_BITS = 8
private const val PERCENT = 100f
private const val JPEG_FORMAT = "jpeg"

/**
 * ImageIO decoding and JPEG encoding. It reads through memory streams, so no temporary file is made, and it reads the
 * samples of a grey picture as they are: `BufferedImage.getRGB` converts grey through a linear colour space and lightens
 * every pixel, which would wash out the black and white pages manga is full of. The JDK reads JPEG, PNG, GIF and BMP,
 * not WebP, which is acceptable for a target that exists for tests.
 */
internal class JvmRasterCodec : RasterCodec {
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

private fun readRaster(bytes: ByteArray): Raster? = MemoryCacheImageInputStream(ByteArrayInputStream(bytes)).use { readFrom(it) }

private fun readFrom(stream: ImageInputStream): Raster? {
    val readers = ImageIO.getImageReaders(stream)
    if (!readers.hasNext()) return null
    val reader = readers.next()
    try {
        reader.setInput(stream, true, true)
        // The size is known from the header, so a huge picture is refused before any pixel is decoded.
        if (!fitsRaster(reader.getWidth(0), reader.getHeight(0))) return null
        return rasterOf(reader.read(0))
    } finally {
        reader.dispose()
    }
}

private fun rasterOf(image: BufferedImage): Raster? {
    val width = image.width
    val height = image.height
    if (!fitsRaster(width, height)) return null
    val pixels = if (isPlainGrey(image)) greyPixels(image) else image.getRGB(0, 0, width, height, null, 0, width)
    return Raster(width, height, pixels)
}

private fun isPlainGrey(image: BufferedImage): Boolean =
    image.colorModel !is IndexColorModel && image.colorModel.colorSpace.type == ColorSpace.TYPE_GRAY

private fun greyPixels(image: BufferedImage): IntArray {
    val width = image.width
    val height = image.height
    val model = image.colorModel
    val bands = image.raster.numBands
    val hasAlpha = model.hasAlpha()
    val samples = IntArray(width * bands)
    val pixels = IntArray(width * height)
    for (y in 0 until height) {
        image.raster.getPixels(0, y, width, 1, samples)
        for (x in 0 until width) {
            val grey = toLevel(samples[x * bands], model.getComponentSize(0))
            val alpha = if (hasAlpha) toLevel(samples[x * bands + 1], model.getComponentSize(1)) else OPAQUE
            pixels[y * width + x] = (alpha shl 24) or (grey shl 16) or (grey shl 8) or grey
        }
    }
    return pixels
}

/** A [sample] of [bits] bits scaled to 0 through 255. */
private fun toLevel(
    sample: Int,
    bits: Int,
): Int =
    when {
        bits == BYTE_BITS -> sample
        bits > BYTE_BITS -> sample ushr (bits - BYTE_BITS)
        else -> sample * OPAQUE / ((1 shl bits) - 1)
    }

private fun writeJpeg(
    raster: Raster,
    quality: Int,
): ByteArray? {
    val image = BufferedImage(raster.width, raster.height, BufferedImage.TYPE_INT_RGB)
    image.setRGB(0, 0, raster.width, raster.height, raster.pixels, 0, raster.width)
    val writers = ImageIO.getImageWritersByFormatName(JPEG_FORMAT)
    if (!writers.hasNext()) return null
    val writer = writers.next()
    val output = ByteArrayOutputStream()
    try {
        MemoryCacheImageOutputStream(output).use { stream ->
            writer.setOutput(stream)
            val parameters = writer.defaultWriteParam
            parameters.compressionMode = ImageWriteParam.MODE_EXPLICIT
            parameters.compressionQuality = quality / PERCENT
            writer.write(null, IIOImage(image, null, null), parameters)
        }
    } finally {
        writer.dispose()
    }
    return output.toByteArray()
}
