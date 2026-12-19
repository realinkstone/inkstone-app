package moe.boundless.data.sources.descramble

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The ImageIO and CoreGraphics codec on real encoded pictures. Quartz colour manages what it draws, so a pixel is
 * compared with a small tolerance instead of exactly, except for pure red and pure blue, which every sRGB path keeps.
 */
class AppleRasterCodecTest {
    private val codec = AppleRasterCodec()

    private fun decoded(bytes: ByteArray): Raster = assertNotNull(codec.decode(bytes))

    @Test
    fun `a PNG decodes to its pixels`() {
        val result = decoded(RasterImages.redAndBluePng)
        assertEquals(4, result.width)
        assertEquals(2, result.height)
        assertEquals(8, result.pixels.size)
        val red = 0xFFFF0000.toInt()
        val blue = 0xFF0000FF.toInt()
        val expected = intArrayOf(red, red, blue, blue, red, red, blue, blue)
        for (index in expected.indices) {
            val got = RasterImages.channels(result.pixels[index])
            val want = RasterImages.channels(expected[index])
            assertTrue(got.zip(want).all { (a, b) -> abs(a - b) <= 2 }, "pixel $index got $got want $want")
            assertEquals(0xFF, result.pixels[index] ushr 24, "alpha of pixel $index")
        }
    }

    @Test
    fun `a grey PNG keeps its level`() {
        val result = decoded(RasterImages.greyPng)
        for (pixel in result.pixels) {
            val channels = RasterImages.channels(pixel)
            assertTrue(channels.all { it in 94..106 }, "channels $channels")
            assertEquals(0xFF, pixel ushr 24)
        }
    }

    @Test
    fun `a JPEG from the codec decodes close to what went in`() {
        val raster = RasterImages.gradient(64, 48)
        val jpeg = assertNotNull(codec.encodeJpeg(raster, 90))
        val result = decoded(jpeg)
        assertEquals(64, result.width)
        assertEquals(48, result.height)
        val mean = RasterImages.meanError(raster, result)
        val max = RasterImages.maxError(raster, result)
        assertTrue(mean < 3.0, "mean $mean")
        assertTrue(max < 30, "max $max")
    }

    @Test
    fun `an encoded JPEG starts and ends with the JPEG markers`() {
        val jpeg = assertNotNull(codec.encodeJpeg(RasterImages.gradient(32, 32), 90))
        assertEquals(listOf(0xFF, 0xD8), jpeg.take(2).map { it.toInt() and 0xFF })
        assertEquals(listOf(0xFF, 0xD9), jpeg.takeLast(2).map { it.toInt() and 0xFF })
    }

    @Test
    fun `a higher quality gives a bigger file`() {
        var seed = 12345
        val noise =
            Raster(
                64,
                64,
                IntArray(64 * 64) {
                    seed = nextShuffleLcg(seed)
                    (0xFF shl 24) or (seed ushr 8)
                },
            )
        val low = assertNotNull(codec.encodeJpeg(noise, 10))
        val high = assertNotNull(codec.encodeJpeg(noise, 95))
        assertTrue(high.size > low.size, "low ${low.size} high ${high.size}")
    }

    @Test
    fun `alpha is ignored when encoding`() {
        val transparentRed = Raster(16, 16, IntArray(256) { 0x00FF0000 })
        val result = decoded(assertNotNull(codec.encodeJpeg(transparentRed, 90)))
        val channels = RasterImages.channels(result.pixels[8 * 16 + 8])
        assertTrue(channels[0] > 230 && channels[1] < 25 && channels[2] < 25, "channels $channels")
    }

    @Test
    fun `bytes that are not an image decode to null`() {
        assertNull(codec.decode("<html>not a picture</html>".encodeToByteArray()))
        assertNull(codec.decode(ByteArray(0)))
    }

    @Test
    fun `a raster that cannot be encoded gives null instead of crashing`() {
        assertNull(codec.encodeJpeg(Raster(0, 0, IntArray(0)), 90))
        assertNull(codec.encodeJpeg(Raster(10, 10, IntArray(5)), 90))
    }
}
