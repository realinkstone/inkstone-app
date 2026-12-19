package moe.boundless.desktop.ui.common

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The decision for a one line key text: full size, then a little smaller, then an ellipsis, in that order and never below the floor. */
class FitTextTest {
    @Test
    fun `a text that fits keeps its full size and is not cut`() {
        assertEquals(FitText.Fit(1f, false), FitText.decide(natural = 80f, available = 80f))
        assertEquals(FitText.Fit(1f, false), FitText.decide(natural = 80f, available = 300f))
        assertEquals(FitText.Fit(1f, false), FitText.decide(natural = 80f, available = Float.POSITIVE_INFINITY))
    }

    @Test
    fun `a text a little too wide shrinks to the room and is not cut`() {
        val fit = FitText.decide(natural = 100f, available = 94f)
        assertFalse(fit.cut)
        assertTrue(fit.scale < 1f && fit.scale >= FitText.FLOOR, "scale ${fit.scale}")
        assertTrue(100f * fit.scale <= 94f, "the shrunk text must fit the room")
    }

    @Test
    fun `the smallest size is the floor and it is still not a cut`() {
        val fit = FitText.decide(natural = 100f, available = 88f)
        assertEquals(FitText.FLOOR, fit.scale)
        assertFalse(fit.cut)
    }

    @Test
    fun `a text too wide even at the floor is cut at the floor, with an ellipsis`() {
        val fit = FitText.decide(natural = 100f, available = 60f)
        assertEquals(FitText.FLOOR, fit.scale)
        assertTrue(fit.cut)
        assertTrue(FitText.decide(natural = 100f, available = 0f).cut)
        assertTrue(FitText.decide(natural = 100f, available = -4f).cut)
    }

    @Test
    fun `a sweep of widths never goes below the floor and cuts exactly when the floor does not fit`() {
        val natural = 120f
        for (available in 1..200) {
            val fit = FitText.decide(natural, available.toFloat())
            assertTrue(fit.scale in FitText.FLOOR..1f, "scale ${fit.scale} at $available")
            assertEquals(natural * FitText.FLOOR > available, fit.cut, "cut at $available")
            if (!fit.cut) assertTrue(natural * fit.scale <= available + 0.01f, "fits at $available")
        }
    }

    @Test
    fun `an empty or invalid measure is never a cut`() {
        assertEquals(FitText.Fit(1f, false), FitText.decide(natural = 0f, available = 10f))
        assertEquals(FitText.Fit(1f, false), FitText.decide(natural = Float.NaN, available = 10f))
        assertEquals(FitText.Fit(1f, false), FitText.decide(natural = 10f, available = Float.NaN))
    }

    @Test
    fun `a custom floor is honoured`() {
        val fit = FitText.decide(natural = 100f, available = 70f, floor = 0.7f)
        assertEquals(0.7f, fit.scale)
        assertFalse(fit.cut)
        assertTrue(FitText.decide(natural = 100f, available = 69f, floor = 0.7f).cut)
    }

    @Test
    fun `scaling a style scales the size, the line height and the tracking that are in sp`() {
        val style = TextStyle(fontSize = 20.sp, lineHeight = 30.sp, letterSpacing = 1.sp)
        val scaled = FitText.scaled(style, 0.9f)
        assertEquals(18f, scaled.fontSize.value, 0.001f)
        assertEquals(27f, scaled.lineHeight.value, 0.001f)
        assertEquals(0.9f, scaled.letterSpacing.value, 0.001f)
        assertEquals(style, FitText.scaled(style, 1f))
    }

    @Test
    fun `a style without a size scales from the default size`() {
        val scaled = FitText.scaled(TextStyle(), 0.5f)
        assertEquals(7f, scaled.fontSize.value, 0.001f)
    }
}
