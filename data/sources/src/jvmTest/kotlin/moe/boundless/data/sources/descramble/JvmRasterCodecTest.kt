package moe.boundless.data.sources.descramble

import java.awt.Transparency
import java.awt.color.ColorSpace
import java.awt.image.BufferedImage
import java.awt.image.ComponentColorModel
import java.awt.image.DataBuffer
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The ImageIO codec, on real encoded pictures. */
class JvmRasterCodecTest {
    private val codec = JvmRasterCodec()

    private fun decoded(bytes: ByteArray): Raster = assertNotNull(codec.decode(bytes))

    @Test
    fun `the shared red and blue fixture decodes to its pixels`() {
        val result = decoded(RasterImages.redAndBluePng)
        val red = 0xFFFF0000.toInt()
        val blue = 0xFF0000FF.toInt()
        assertEquals(4, result.width)
        assertEquals(2, result.height)
        assertContentEquals(intArrayOf(red, red, blue, blue, red, red, blue, blue), result.pixels)
    }

    @Test
    fun `the shared grey fixture decodes to level 100`() {
        val result = decoded(RasterImages.greyPng)
        assertEquals(8, result.pixels.size)
        assertTrue(result.pixels.all { it == 0xFF646464.toInt() }, "pixels ${result.pixels.toList()}")
    }

    @Test
    fun `a PNG decodes to its exact pixels`() {
        val raster = RasterImages.gradient(7, 5)
        val result = decoded(JvmImages.png(raster))
        assertEquals(7, result.width)
        assertEquals(5, result.height)
        assertContentEquals(raster.pixels, result.pixels)
    }

    @Test
    fun `a PNG with alpha keeps its straight alpha`() {
        val image = BufferedImage(2, 1, BufferedImage.TYPE_INT_ARGB)
        image.setRGB(0, 0, 0x80FF0000.toInt())
        image.setRGB(1, 0, 0x0000FF00)
        val result = decoded(JvmImages.encode(image, "png"))
        assertContentEquals(intArrayOf(0x80FF0000.toInt(), 0x0000FF00), result.pixels)
    }

    @Test
    fun `an 8 bit grey PNG keeps its grey level`() {
        val image = BufferedImage(4, 3, BufferedImage.TYPE_BYTE_GRAY)
        for (y in 0 until 3) for (x in 0 until 4) image.raster.setSample(x, y, 0, 100)
        val result = decoded(JvmImages.encode(image, "png"))
        assertTrue(result.pixels.all { it == 0xFF646464.toInt() }, "pixels ${result.pixels.toList()}")
    }

    @Test
    fun `a 16 bit grey PNG is scaled to 8 bits`() {
        val image = BufferedImage(4, 3, BufferedImage.TYPE_USHORT_GRAY)
        for (y in 0 until 3) for (x in 0 until 4) image.raster.setSample(x, y, 0, 0x6464)
        val result = decoded(JvmImages.encode(image, "png"))
        assertTrue(result.pixels.all { it == 0xFF646464.toInt() }, "pixels ${result.pixels.toList()}")
    }

    @Test
    fun `a grey PNG with alpha keeps both`() {
        val model =
            ComponentColorModel(ColorSpace.getInstance(ColorSpace.CS_GRAY), true, false, Transparency.TRANSLUCENT, DataBuffer.TYPE_BYTE)
        val raster = model.createCompatibleWritableRaster(3, 2)
        for (y in 0 until 2) {
            for (x in 0 until 3) {
                raster.setSample(x, y, 0, 100)
                raster.setSample(x, y, 1, 128)
            }
        }
        val image = BufferedImage(model, raster, false, null)
        val result = decoded(JvmImages.encode(image, "png"))
        assertTrue(result.pixels.all { it == 0x80646464.toInt() }, "pixels ${result.pixels.map { it.toUInt().toString(16) }}")
    }

    @Test
    fun `a grey JPEG is not lightened`() {
        val image = BufferedImage(16, 16, BufferedImage.TYPE_BYTE_GRAY)
        for (y in 0 until 16) for (x in 0 until 16) image.raster.setSample(x, y, 0, 100)
        val result = decoded(JvmImages.encode(image, "jpeg"))
        val middle = result.pixels[8 * 16 + 8]
        val channels = listOf(16, 8, 0).map { (middle shr it) and 0xFF }
        // BufferedImage.getRGB would give 168 here, which is what washed out grey pages.
        assertTrue(channels.all { it in 98..102 }, "channels $channels")
    }

    @Test
    fun `a palette PNG decodes through its palette`() {
        val image = BufferedImage(4, 1, BufferedImage.TYPE_BYTE_BINARY)
        image.setRGB(0, 0, 0xFFFFFFFF.toInt())
        image.setRGB(1, 0, 0xFF000000.toInt())
        image.setRGB(2, 0, 0xFFFFFFFF.toInt())
        image.setRGB(3, 0, 0xFF000000.toInt())
        val result = decoded(JvmImages.encode(image, "png"))
        assertContentEquals(intArrayOf(-1, 0xFF000000.toInt(), -1, 0xFF000000.toInt()), result.pixels)
    }

    @Test
    fun `a JPEG from the codec decodes close to what went in`() {
        val raster = RasterImages.gradient(64, 48)
        val jpeg = assertNotNull(codec.encodeJpeg(raster, 90))
        val result = decoded(jpeg)
        assertEquals(64, result.width)
        assertEquals(48, result.height)
        assertTrue(RasterImages.meanError(raster, result) < 2.5, "mean ${RasterImages.meanError(raster, result)}")
        assertTrue(RasterImages.maxError(raster, result) < 20, "max ${RasterImages.maxError(raster, result)}")
    }

    @Test
    fun `an encoded JPEG starts and ends with the JPEG markers`() {
        val jpeg = assertNotNull(codec.encodeJpeg(RasterImages.gradient(32, 32), 90))
        assertEquals(listOf(0xFF, 0xD8), jpeg.take(2).map { it.toInt() and 0xFF })
        assertEquals(listOf(0xFF, 0xD9), jpeg.takeLast(2).map { it.toInt() and 0xFF })
    }

    @Test
    fun `a higher quality gives a bigger file`() {
        val random = Random(7)
        val noise = Raster(64, 64, IntArray(64 * 64) { (0xFF shl 24) or random.nextInt(0x1000000) })
        val low = assertNotNull(codec.encodeJpeg(noise, 10))
        val high = assertNotNull(codec.encodeJpeg(noise, 95))
        assertTrue(high.size > low.size, "low ${low.size} high ${high.size}")
    }

    @Test
    fun `alpha is ignored when encoding`() {
        val transparentRed = Raster(16, 16, IntArray(256) { 0x00FF0000 })
        val result = decoded(assertNotNull(codec.encodeJpeg(transparentRed, 90)))
        val middle = result.pixels[8 * 16 + 8]
        assertTrue(((middle shr 16) and 0xFF) > 230, "red ${(middle shr 16) and 0xFF}")
        assertTrue(((middle shr 8) and 0xFF) < 25, "green ${(middle shr 8) and 0xFF}")
        assertEquals(0xFF, (middle ushr 24) and 0xFF)
    }

    @Test
    fun `bytes that are not an image decode to null`() {
        assertNull(codec.decode("<html>not a picture</html>".encodeToByteArray()))
        assertNull(codec.decode(ByteArray(0)))
        assertNull(codec.decode(unsignedBytes(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3, 4)))
    }

    @Test
    fun `a large picture under the pixel limit still decodes`() {
        val big = BufferedImage(3000, 3000, BufferedImage.TYPE_BYTE_BINARY)
        val result = decoded(JvmImages.encode(big, "png"))
        assertEquals(3000, result.width)
        assertEquals(3000, result.height)
    }

    @Test
    fun `a picture above the pixel limit is refused`() {
        val huge = BufferedImage(8000, 8000, BufferedImage.TYPE_BYTE_BINARY)
        val png = JvmImages.encode(huge, "png")
        assertNull(codec.decode(png))
    }

    @Test
    fun `a raster that cannot be encoded gives null instead of throwing`() {
        assertNull(codec.encodeJpeg(Raster(0, 0, IntArray(0)), 90))
        assertNull(codec.encodeJpeg(Raster(10, 10, IntArray(5)), 90))
    }
}
