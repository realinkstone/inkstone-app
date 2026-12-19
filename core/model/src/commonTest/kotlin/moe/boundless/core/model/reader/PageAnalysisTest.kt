package moe.boundless.core.model.reader

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Webtoon detection, the colour filter stages, the border crop and the background sample, from their Dart tests. */
class PageAnalysisTest {
    private fun close(
        expected: Double,
        actual: Double,
        tolerance: Double = 1e-9,
    ) = assertTrue(abs(expected - actual) <= tolerance, "expected $expected but was $actual")

    @Test
    fun `fewer than two real samples say nothing about a webtoon`() {
        assertNull(WebtoonDetection.classify(emptyList()))
        assertNull(WebtoonDetection.classify(listOf(0.3)))
    }

    @Test
    fun `ordinary page aspects are not a webtoon and tall ones are`() {
        assertEquals(false, WebtoonDetection.classify(listOf(0.7, 0.68, 0.72, 0.7)))
        assertEquals(true, WebtoonDetection.classify(listOf(0.2, 0.15, 0.25, 0.3)))
    }

    @Test
    fun `the median decides and one outlier does not skew it`() {
        assertEquals(true, WebtoonDetection.classify(listOf(0.2, 0.2, 0.25, 1.4)))
        assertEquals(false, WebtoonDetection.classify(listOf(0.7, 0.7, 0.72, 0.1)))
    }

    @Test
    fun `the threshold boundary is inclusive`() {
        assertEquals(true, WebtoonDetection.classify(listOf(0.45, 0.45)))
        assertEquals(false, WebtoonDetection.classify(listOf(0.451, 0.451)))
    }

    @Test
    fun `sampling skips the first page and takes four`() {
        assertEquals(emptyList(), WebtoonDetection.sampleIndices(1))
        assertEquals(emptyList(), WebtoonDetection.sampleIndices(2))
        assertEquals(listOf(1, 2), WebtoonDetection.sampleIndices(3))
        assertEquals(listOf(1, 2, 3, 4), WebtoonDetection.sampleIndices(50))
    }

    @Test
    fun `the colour stages at the defaults are empty`() {
        assertTrue(PageColorFilter.stages(100.0, 100.0, 100.0, grayscale = false, invert = false, paperEffect = false).isEmpty())
    }

    @Test
    fun `the colour stages run saturation then brightness then paper then invert`() {
        val stages = PageColorFilter.stages(120.0, 100.0, 50.0, grayscale = false, invert = true, paperEffect = true)

        assertEquals(4, stages.size)
        close(PageColorFilter.saturation(50.0)[0], stages[0][0])
        close(120.0 / 100.0, stages[1][0])
        assertEquals(PageColorFilter.PaperEffect.toList(), stages[2].toList())
        assertEquals(PageColorFilter.Invert.toList(), stages[3].toList())
    }

    @Test
    fun `grayscale is zero saturation whatever the saturation says`() {
        val stages = PageColorFilter.stages(100.0, 100.0, 80.0, grayscale = true, invert = false, paperEffect = false)

        assertEquals(1, stages.size)
        assertEquals(PageColorFilter.saturation(0.0).toList(), stages[0].toList())
    }

    @Test
    fun `contrast scales around the 128 midpoint`() {
        val m = PageColorFilter.brightnessContrast(100.0, 150.0)

        close(1.5, m[0])
        close(128 * (1 - 1.5), m[4])
    }

    private fun bordered(): ArrayPixelGrid {
        val pixels = IntArray(100 * 100) { 0xFFFFFF }
        for (y in 5..84) for (x in 10..79) pixels[y * 100 + x] = 0x000000
        return ArrayPixelGrid(100, 100, pixels)
    }

    @Test
    fun `a scan resolves the real per edge insets`() {
        val insets = assertNotNull(BorderCrop.scan(bordered()))

        close(0.10, insets.left)
        close(0.05, insets.top)
        close(0.20, insets.right)
        close(0.15, insets.bottom)
    }

    @Test
    fun `a page with no border scans to all zero insets`() {
        val noisy = IntArray(1600) { index -> if (index % 7 == 0) 0x202020 else 0xE0E0E0 }
        val insets = assertNotNull(BorderCrop.scan(ArrayPixelGrid(40, 40, noisy)))

        assertEquals(CropInsets(0.0, 0.0, 0.0, 0.0), insets)
    }

    @Test
    fun `a solid page can lose at most a fifth of each axis`() {
        val insets = assertNotNull(BorderCrop.scan(ArrayPixelGrid(50, 50, IntArray(2500) { 0x101010 })))

        close(0.2, insets.left)
        close(0.2, insets.bottom)
    }

    @Test
    fun `an empty grid scans to nothing`() {
        assertNull(BorderCrop.scan(ArrayPixelGrid(0, 0, IntArray(0))))
    }

    @Test
    fun `equal insets reduce to the symmetric crop about the centre`() {
        val transform = BorderCrop.transformFor(CropInsets(0.1, 0.1, 0.1, 0.1))

        close(1 / 0.8, transform.scale)
        close(0.0, transform.alignX)
        close(0.0, transform.alignY)
        close(1 / 0.8, BorderCrop.fixedPercentScale(10.0))
    }

    @Test
    fun `an asymmetric crop anchors toward the thicker border`() {
        val transform = BorderCrop.transformFor(CropInsets(0.1, 0.0, 0.2, 0.0))

        assertTrue(transform.scale > 1)
        assertTrue(transform.alignX < 0)
    }

    @Test
    fun `nothing to crop is the identity`() {
        assertEquals(CropTransform(1.0, 0.0, 0.0), BorderCrop.transformFor(CropInsets(0.0, 0.0, 0.0, 0.0)))
        close(1.0, BorderCrop.fixedPercentScale(0.0))
    }

    private fun solid(
        color: Int,
        size: Int = 48,
    ) = ArrayPixelGrid(size, size, IntArray(size * size) { color })

    private fun busy(
        a: Int,
        b: Int,
    ): ArrayPixelGrid = ArrayPixelGrid(48, 48, IntArray(48 * 48) { if (it % 2 == 0) a else b })

    @Test
    fun `a white margin samples pure white and a black margin pure black`() {
        assertEquals(0xFFFFFFFF.toInt(), PageBackgroundSample.of(solid(0xFFFFFF)))
        assertEquals(0xFF000000.toInt(), PageBackgroundSample.of(solid(0x000000)))
    }

    @Test
    fun `a uniform sepia margin samples that sepia`() {
        assertEquals(0xFFEDE0C8.toInt(), PageBackgroundSample.of(solid(0xEDE0C8)))
    }

    @Test
    fun `a busy light edge falls back to white and a busy dark edge to black`() {
        assertEquals(0xFFFFFFFF.toInt(), PageBackgroundSample.of(busy(0xFFFFFF, 0x808080)))
        assertEquals(0xFF000000.toInt(), PageBackgroundSample.of(busy(0x000000, 0x707070)))
    }

    @Test
    fun `values near the ends snap to the ends`() {
        assertEquals(0xFFFFFFFF.toInt(), PageBackgroundSample.of(solid(0xFBFBFB)))
        assertEquals(0xFF000000.toInt(), PageBackgroundSample.of(solid(0x040404)))
    }

    @Test
    fun `an image too small to have an edge samples to nothing`() {
        assertNull(PageBackgroundSample.of(solid(0xFFFFFF, size = 3)))
    }

    @Test
    fun `automatic background falls back to dim until a colour is sampled and then picks readable ink`() {
        val fallback = ImageBackground.Auto.resolve(0xFF000000.toInt(), 0xFFFFFFFF.toInt(), sampled = null)
        assertEquals(ImageBackground.Dim.background, fallback.background)

        val light = ImageBackground.Auto.resolve(0, 0, sampled = 0xFFF5EEDC.toInt())
        assertEquals(0xFF111111.toInt(), light.foreground)

        val theme = ImageBackground.Theme.resolve(0xFF123456.toInt(), 0xFFABCDEF.toInt())
        assertEquals(0xFF123456.toInt(), theme.background)
    }
}
