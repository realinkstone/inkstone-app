package moe.boundless.core.model.reader

import kotlin.math.abs
import kotlin.math.round
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The cases of `long_strip_offsets_test`. */
class StripGeometryTest {
    private fun close(
        expected: Double,
        actual: Double,
        tolerance: Double = 1e-6,
    ) = assertTrue(abs(expected - actual) <= tolerance, "expected $expected but was $actual")

    @Test
    fun `offsets accumulate page height plus gap`() {
        val strip = StripGeometry(listOf(0.5, 1.0, 2.0), columnWidth = 100.0, gap = 10.0)

        assertEquals(0.0, strip.offsetForPage(0))
        assertEquals(210.0, strip.offsetForPage(1))
        assertEquals(320.0, strip.offsetForPage(2))
    }

    @Test
    fun `page for offset inverts offset for page on known aspects`() {
        val strip = StripGeometry(listOf(0.5, 0.8, 1.0, 0.25, 2.0), columnWidth = 360.0, gap = 12.0)

        for (page in 0 until strip.pageCount) {
            val start = strip.offsetForPage(page)
            assertEquals(page, strip.pageForOffset(start))
            assertEquals(page, strip.pageForOffset(start + 1))
        }
    }

    @Test
    fun `an offset just before a page belongs to the page above`() {
        val strip = StripGeometry(listOf(1.0, 1.0, 1.0), columnWidth = 100.0, gap = 0.0)

        assertEquals(0, strip.pageForOffset(99.9))
        assertEquals(1, strip.pageForOffset(100.0))
    }

    @Test
    fun `unknown aspects take the mean height of the known ones`() {
        val strip = StripGeometry(listOf(0.5, null, 1.0), columnWidth = 100.0, gap = 0.0)

        assertEquals(200.0, strip.offsetForPage(1))
        assertEquals(350.0, strip.offsetForPage(2))
    }

    @Test
    fun `all unknown falls back to the fallback aspect`() {
        val strip = StripGeometry(listOf(null, null), columnWidth = 70.0, gap = 0.0)

        close(100.0, strip.offsetForPage(1))
    }

    @Test
    fun `an explicit unknown height wins over the mean`() {
        val strip = StripGeometry(listOf(0.5, null, 1.0), columnWidth = 100.0, gap = 4.0, unknownHeight = 400.0)

        assertEquals(204.0 + 404.0, strip.offsetForPage(2))
    }

    @Test
    fun `an empty list maps everything to zero`() {
        val strip = StripGeometry(emptyList(), columnWidth = 100.0, gap = 0.0)

        assertEquals(0, strip.pageCount)
        assertEquals(0.0, strip.offsetForPage(3))
        assertEquals(0, strip.pageForOffset(500.0))
    }

    @Test
    fun `a single page always resolves to page zero`() {
        val strip = StripGeometry(listOf(0.5), columnWidth = 100.0, gap = 0.0)

        assertEquals(0, strip.pageForOffset(150.0))
        assertEquals(0, strip.pageForOffset(10000.0))
    }

    @Test
    fun `pages past the end and offsets before the start clamp`() {
        val strip = StripGeometry(listOf(1.0, 1.0), columnWidth = 100.0, gap = 0.0)

        assertEquals(100.0, strip.offsetForPage(9))
        assertEquals(0.0, strip.offsetForPage(-2))
        assertEquals(0, strip.pageForOffset(-50.0))
        assertEquals(1, strip.pageForOffset(1000.0))
    }

    @Test
    fun `page heights snap to whole device pixels with a pixel ratio`() {
        val ratio = 2.625
        val aspects = listOf(0.7, 0.55, 0.7, 1.3)
        val strip = StripGeometry(aspects, columnWidth = 393.0, gap = 0.0, devicePixelRatio = ratio)

        var expected = 0.0
        for (page in 0 until strip.pageCount) {
            val start = strip.offsetForPage(page)
            close(expected, start, 1e-9)
            val device = start * ratio
            assertTrue(abs(device - round(device)) < 1e-6)
            assertEquals(page, strip.pageForOffset(start))
            assertEquals(page, strip.pageForOffset(start + 0.2))
            expected += round(393.0 / aspects[page] * ratio) / ratio
        }
    }

    @Test
    fun `without a pixel ratio heights stay exact`() {
        val strip = StripGeometry(listOf(0.7, 0.55), columnWidth = 393.0, gap = 0.0)

        close(393.0 / 0.7, strip.offsetForPage(1), 1e-9)
        close(393.0 / 0.7 + 393.0 / 0.55, strip.totalExtent, 1e-9)
    }

    @Test
    fun `a strip scrolled half way reads one half`() {
        close(0.5, StripGeometry.scrollFraction(offset = 500.0, extent = 1000.0))
        assertEquals(0.0, StripGeometry.scrollFraction(offset = 0.0, extent = 1000.0))
        assertEquals(1.0, StripGeometry.scrollFraction(offset = 1000.0, extent = 1000.0))
    }

    @Test
    fun `a strip that does not scroll is at its end`() {
        assertEquals(1.0, StripGeometry.scrollFraction(offset = 0.0, extent = 0.0))
        assertEquals(1.0, StripGeometry.scrollFraction(offset = 0.0, extent = -12.0))
        assertEquals(1.0, StripGeometry.scrollFraction(offset = 0.0, extent = Double.NaN))
    }

    @Test
    fun `an offset past the extent or before the start is held inside 0 to 1`() {
        assertEquals(1.0, StripGeometry.scrollFraction(offset = 1400.0, extent = 1000.0))
        assertEquals(0.0, StripGeometry.scrollFraction(offset = -30.0, extent = 1000.0))
    }
}
