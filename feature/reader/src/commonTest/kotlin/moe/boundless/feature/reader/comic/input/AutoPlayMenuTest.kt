package moe.boundless.feature.reader.comic.input

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AutoPlayMenuTest {
    private val strip = AutoPlayMenu(AutoPlayKind.Strip, value = 80.0, min = 20.0, max = 600.0, step = 5.0, playing = false)
    private val pages = AutoPlayMenu(AutoPlayKind.Pages, value = 6.0, min = 1.0, max = 60.0, step = 1.0, playing = true)

    @Test
    fun `a value on a named speed is that preset and one between them is none`() {
        assertEquals(AutoPlayPreset.Medium, strip.preset)
        assertEquals(AutoPlayPreset.Medium, pages.preset)
        assertNull(strip.copy(value = 100.0).preset)
        assertEquals(AutoPlayPreset.Fast, pages.copy(value = 3.0).preset)
    }

    @Test
    fun `the presets run from slow to fast in both kinds`() {
        assertTrue(strip.speedOf(AutoPlayPreset.Slow) < strip.speedOf(AutoPlayPreset.Fast))
        // A paged comic is faster with a shorter wait.
        assertTrue(pages.speedOf(AutoPlayPreset.Slow) > pages.speedOf(AutoPlayPreset.Fast))
    }

    @Test
    fun `a slider value is held to the range and the step`() {
        assertEquals(20.0, strip.snapped(3.0))
        assertEquals(600.0, strip.snapped(999.0))
        assertEquals(85.0, strip.snapped(84.0))
        assertEquals(8.0, pages.snapped(7.6))
    }

    @Test
    fun `a paged comic whose interval is Off has nothing to run`() {
        assertTrue(pages.copy(value = 0.0).off)
        assertFalse(pages.off)
        assertFalse(strip.copy(value = 0.0).off)
    }
}
