package moe.boundless.kmp.reader.novel

import moe.boundless.core.model.reader.SpineWidth
import moe.boundless.core.model.reader.TextBackground
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The gutter of a spread takes its colours from the page (`BookSpineTone`) and its reach from the Spine Width setting. */
class BookSpineToneTest {
    @Test
    fun `a light page is shaded with a dark shade of itself and not lifted`() {
        val tone = BookSpineTone.of(TextBackground.Paper.background)

        assertTrue(tone.shaded)
        assertTrue(tone.shadeAlpha > 0.3 && tone.shadeAlpha < 0.5, "shade ${tone.shadeAlpha}")
        assertEquals(0.0, tone.liftAlpha, 1e-9)
        assertEquals(0.0, tone.relief, 1e-9)
        // The shade is far darker than the page it is made from.
        assertTrue(((tone.shade shr 16) and 0xFF) < 0x40)
    }

    @Test
    fun `a white page has the lightest shade strength`() {
        val white = BookSpineTone.of(TextBackground.White.background)
        val sepia = BookSpineTone.of(TextBackground.Sepia.background)

        assertTrue(white.shadeAlpha <= sepia.shadeAlpha)
        assertEquals(0.34, white.shadeAlpha, 1e-6)
    }

    @Test
    fun `a black page cannot be shaded so it is lifted and keeps a lit slope`() {
        val tone = BookSpineTone.of(TextBackground.Black.background)

        assertFalse(tone.shaded)
        assertEquals(0.0, tone.shadeAlpha, 1e-9)
        assertEquals(0.22, tone.liftAlpha, 1e-9)
        assertEquals(1.0, tone.relief, 1e-9)
    }

    @Test
    fun `a dark page is between the two and gets some relief`() {
        val tone = BookSpineTone.of(TextBackground.Dark.background)

        assertTrue(tone.shaded)
        assertTrue(tone.relief > 0.0 && tone.relief < 1.0, "relief ${tone.relief}")
        assertTrue(tone.shadeAlpha > 0.5, "shade ${tone.shadeAlpha}")
    }

    @Test
    fun `the lift is the page mixed toward white`() {
        val tone = BookSpineTone.of(0xFF000000.toInt())
        // 85 percent of the way from black to white.
        assertEquals(217, tone.lift and 0xFF)
        assertEquals(0xFF, tone.lift ushr 24)
    }

    @Test
    fun `the reach of the crease follows the width setting and is capped at 72`() {
        assertEquals(0.22, BookSpineTone.reach(SpineWidth.Narrow))
        assertEquals(0.33, BookSpineTone.reach(SpineWidth.Medium))
        assertEquals(0.44, BookSpineTone.reach(SpineWidth.Wide))
        assertEquals(96.0 * 0.33, BookSpineTone.halfExtent(96.0, SpineWidth.Medium), 1e-9)
        assertEquals(72.0, BookSpineTone.halfExtent(400.0, SpineWidth.Wide))
    }

    @Test
    fun `the gutter is the given one or eight percent of the spread from 24 to 140`() {
        assertEquals(96.0, BookSpineTone.gutterOf(1194.0, 96.0))
        assertEquals(95.52, BookSpineTone.gutterOf(1194.0, null), 1e-9)
        assertEquals(24.0, BookSpineTone.gutterOf(100.0, null))
        assertEquals(140.0, BookSpineTone.gutterOf(5000.0, null))
        assertEquals(0.0, BookSpineTone.gutterOf(1000.0, -3.0))
    }

    @Test
    fun `hsl converts a grey and a colour back to the colour it came from`() {
        val grey = Hsl.of(0.5, 0.5, 0.5)
        assertEquals(0.0, grey.s, 1e-9)
        assertEquals(0xFF808080.toInt(), grey.toArgb())
        val orange = Hsl.of(1.0, 0.5, 0.0)
        assertEquals(30.0, orange.h, 1e-6)
        assertEquals(0xFFFF8000.toInt(), orange.toArgb())
    }
}
