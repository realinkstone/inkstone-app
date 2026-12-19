package moe.boundless.kmp.reader.novel

import kotlin.test.Test
import kotlin.test.assertEquals

class MeasurerPixelsTest {
    @Test
    fun `a width in dp is the pixels the page is built at`() {
        assertEquals(1080, StaticLayoutMeasurer.pixels(360.0, 3f))
        assertEquals(990, StaticLayoutMeasurer.pixels(360.0, 2.75f))
    }

    @Test
    fun `the pixels of a width in pixels come back to the same pixels`() {
        for (px in listOf(1, 319, 702, 1000, 1079)) {
            for (density in listOf(1f, 1.5f, 2.625f, 2.75f, 3f, 3.5f)) {
                assertEquals(px, StaticLayoutMeasurer.pixels(px / density.toDouble(), density), "$px px at $density")
            }
        }
    }

    @Test
    fun `a width under one pixel is one pixel`() {
        assertEquals(1, StaticLayoutMeasurer.pixels(0.0, 2f))
        assertEquals(1, StaticLayoutMeasurer.pixels(-4.0, 2f))
    }
}
