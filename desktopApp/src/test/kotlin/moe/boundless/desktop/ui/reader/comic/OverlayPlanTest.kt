package moe.boundless.desktop.ui.reader.comic

import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.DimmerColor
import moe.boundless.core.model.reader.FlashColor
import moe.boundless.core.model.reader.TintBlendMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class OverlayPlanTest {
    @Test
    fun `the dimmer is off by default`() {
        assertNull(OverlayPlan.dimmer(ComicReaderSettings()))
    }

    @Test
    fun `the dimmer carries its opacity in the alpha byte`() {
        val plan =
            assertNotNull(
                OverlayPlan.dimmer(ComicReaderSettings(dimmerEnabled = true, dimmerOpacity = 40.0, dimmerColor = DimmerColor.Black)),
            )
        assertEquals(102, plan.argb ushr 24)
        assertEquals(0x000000, plan.argb and 0xFFFFFF)
    }

    @Test
    fun `the dimmer keeps the tint of the colour and the blend of the setting`() {
        val plan =
            assertNotNull(
                OverlayPlan.dimmer(
                    ComicReaderSettings(
                        dimmerEnabled = true,
                        dimmerOpacity = 50.0,
                        dimmerColor = DimmerColor.Warm,
                        tintBlendMode = TintBlendMode.Multiply,
                    ),
                ),
            )
        assertEquals(DimmerColor.Warm.argb and 0xFFFFFF, plan.argb and 0xFFFFFF)
        assertEquals(TintBlendMode.Multiply, plan.blend)
    }

    @Test
    fun `the dimmer opacity is held to 80 percent`() {
        val plan = assertNotNull(OverlayPlan.dimmer(ComicReaderSettings(dimmerEnabled = true, dimmerOpacity = 400.0)))
        assertEquals(204, plan.argb ushr 24)
    }

    @Test
    fun `the flash is white unless the reader chose black`() {
        assertEquals(FlashColor.White.argb, OverlayPlan.flash(ComicReaderSettings()).argb)
        assertEquals(FlashColor.Black.argb, OverlayPlan.flash(ComicReaderSettings(flashColor = FlashColor.Black)).argb)
    }

    @Test
    fun `the flash fades for 60 ms and holds for the setting`() {
        val plan = OverlayPlan.flash(ComicReaderSettings(flashDurationMs = 300))
        assertEquals(60, plan.fadeMillis)
        assertEquals(300, plan.holdMillis)
    }

    @Test
    fun `the hold is held to its range`() {
        assertEquals(50, OverlayPlan.flash(ComicReaderSettings(flashDurationMs = 5)).holdMillis)
        assertEquals(1000, OverlayPlan.flash(ComicReaderSettings(flashDurationMs = 9000)).holdMillis)
    }
}
