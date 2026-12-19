package moe.boundless.kmp.reader.novel

import moe.boundless.core.model.reader.ChapterNavigationMode
import moe.boundless.core.model.reader.ChapterNavigationSettings
import moe.boundless.core.model.reader.DimmerColor
import moe.boundless.core.model.reader.FlashColor
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.TintBlendMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NovelOverlaysTest {
    @Test
    fun `the dimmer is off by default`() {
        assertNull(NovelOverlays.dimmer(NovelReaderSettings()))
    }

    @Test
    fun `the dimmer is a plain wash of its colour at its opacity in the alpha byte`() {
        val plan = NovelOverlays.dimmer(NovelReaderSettings(dimmerEnabled = true, dimmerOpacity = 40.0, dimmerColor = DimmerColor.Warm))!!

        assertEquals(TintBlendMode.Normal, plan.blend)
        assertEquals(102, plan.argb ushr 24)
        assertEquals(DimmerColor.Warm.argb and 0xFFFFFF, plan.argb and 0xFFFFFF)
    }

    @Test
    fun `the opacity is held to zero to 100 percent`() {
        assertEquals(255, NovelOverlays.dimmer(NovelReaderSettings(dimmerEnabled = true, dimmerOpacity = 400.0))!!.argb ushr 24)
        assertEquals(0, NovelOverlays.dimmer(NovelReaderSettings(dimmerEnabled = true, dimmerOpacity = -5.0))!!.argb ushr 24)
    }

    @Test
    fun `the flash is white or black with the clamped hold under a fixed fade`() {
        val white = NovelOverlays.flash(NovelReaderSettings())
        val black = NovelOverlays.flash(NovelReaderSettings(flashColor = FlashColor.Black, flashDurationMs = 5000))

        assertEquals(FlashColor.White.argb, white.argb)
        assertEquals(300, white.holdMillis)
        assertEquals(60, white.fadeMillis)
        assertEquals(FlashColor.Black.argb, black.argb)
        assertEquals(1000, black.holdMillis)
    }

    @Test
    fun `e-ink needs the mode and the hardware`() {
        assertTrue(NovelOverlays.einkActive(NovelReaderSettings(einkMode = true), supportsEink = true))
        assertFalse(NovelOverlays.einkActive(NovelReaderSettings(einkMode = true), supportsEink = false))
        assertFalse(NovelOverlays.einkActive(NovelReaderSettings(einkMode = false), supportsEink = true))
    }

    @Test
    fun `a text shorter than its viewport still pulls in Pull Auto Advance and Infinite Scroll`() {
        for (mode in ChapterNavigationMode.entries) {
            val expected = mode != ChapterNavigationMode.Buttons
            assertEquals(expected, NovelOverlays.overscrollsShortContent(ChapterNavigationSettings(mode = mode)), mode.name)
        }
    }
}
