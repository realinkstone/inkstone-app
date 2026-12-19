package moe.boundless.core.model.design

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TextScaleTest {
    @Test
    fun `the allowed range and step equal the design`() {
        assertEquals(0.85, TEXT_SCALE_MIN)
        assertEquals(1.30, TEXT_SCALE_MAX)
        assertEquals(0.05, TEXT_SCALE_STEP)
        assertEquals(1.0, TEXT_SCALE_DEFAULT)
    }

    @Test
    fun `a size above the range is the largest`() {
        assertEquals(1.30, normalizeUiTextScale(3.0))
        assertEquals(1.30, normalizeUiTextScale(5.0))
        assertEquals(1.30, normalizeUiTextScale(1.31))
    }

    @Test
    fun `a size below the range is the smallest`() {
        assertEquals(0.85, normalizeUiTextScale(0.1))
        assertEquals(0.85, normalizeUiTextScale(0.0))
        assertEquals(0.85, normalizeUiTextScale(-4.0))
        assertEquals(0.85, normalizeUiTextScale(0.84))
    }

    @Test
    fun `a size that is not a finite number is the default`() {
        assertEquals(1.0, normalizeUiTextScale(Double.NaN))
        assertEquals(1.0, normalizeUiTextScale(Double.POSITIVE_INFINITY))
        assertEquals(1.0, normalizeUiTextScale(Double.NEGATIVE_INFINITY))
    }

    @Test
    fun `values snap to five percent steps`() {
        assertEquals(1.05, normalizeUiTextScale(1.07))
        assertEquals(1.10, normalizeUiTextScale(1.12))
        assertEquals(1.15, normalizeUiTextScale(1.13))
        assertEquals(1.0, normalizeUiTextScale(1.01))
        assertEquals(0.9, normalizeUiTextScale(0.9))
    }

    @Test
    fun `every step maps to itself without float noise`() {
        val steps = listOf(0.85, 0.90, 0.95, 1.00, 1.05, 1.10, 1.15, 1.20, 1.25, 1.30)
        steps.forEach { assertEquals(it, normalizeUiTextScale(it)) }
    }

    @Test
    fun `normalizing twice gives the same size`() {
        var value = 0.5
        while (value < 1.6) {
            val once = normalizeUiTextScale(value)
            assertEquals(once, normalizeUiTextScale(once), "value $value")
            assertTrue(once in TEXT_SCALE_MIN..TEXT_SCALE_MAX, "value $value")
            value += 0.0137
        }
    }

    @Test
    fun `the in app size multiplies the OS size`() {
        assertEquals(1.2 * 1.25, combinedTextScale(1.2, 1.25), 1e-9)
        assertEquals(14 * 1.2 * 1.25, 14 * combinedTextScale(1.2, 1.25), 1e-9)
    }

    @Test
    fun `a factor of one hands back the OS size unchanged`() {
        assertEquals(1.3, combinedTextScale(1.3, 1.0))
        assertEquals(1.0, combinedTextScale(1.0, 1.0))
    }

    @Test
    fun `a cap applies to the multiplied result`() {
        val capped = combinedTextScale(1.3, 1.3).coerceAtMost(1.5)
        assertEquals(15.0, 10 * capped, 1e-9)
    }
}
