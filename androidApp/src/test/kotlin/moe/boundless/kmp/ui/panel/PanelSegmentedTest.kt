package moe.boundless.kmp.ui.panel

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import moe.boundless.core.model.design.AccentPalettes
import moe.boundless.core.model.design.AppearanceMode
import moe.boundless.core.model.design.Argb
import moe.boundless.core.model.design.ChromeFinish
import moe.boundless.kmp.ui.theme.PanelTheme
import moe.boundless.kmp.ui.theme.PreviewLooks
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The selection math and the look of the segmented control. */
class PanelSegmentedTest {
    private val flat = PreviewLooks.of(ChromeFinish.Flat, AppearanceMode.Dark)
    private val glass = PreviewLooks.of(ChromeFinish.Glass, AppearanceMode.Dark)

    @Test
    fun `segments share the track inside its padding`() {
        assertEquals(98f, SegmentedGeometry.cellWidth(trackWidth = 300f, padding = 3f, count = 3))
        assertEquals(147f, SegmentedGeometry.cellWidth(trackWidth = 300f, padding = 3f, count = 2))
        assertEquals(0f, SegmentedGeometry.cellWidth(trackWidth = 300f, padding = 3f, count = 0))
        assertEquals(0f, SegmentedGeometry.cellWidth(trackWidth = 4f, padding = 3f, count = 2), "a track narrower than its padding")
    }

    @Test
    fun `the thumb sits on the selected segment and slides between`() {
        assertEquals(3f, SegmentedGeometry.thumbLeft(300f, 3f, 3, 0f))
        assertEquals(101f, SegmentedGeometry.thumbLeft(300f, 3f, 3, 1f))
        assertEquals(199f, SegmentedGeometry.thumbLeft(300f, 3f, 3, 2f))
        assertEquals(150f, SegmentedGeometry.thumbLeft(300f, 3f, 3, 1.5f))
        // The last thumb ends at the inner edge of the track.
        assertEquals(300f - 3f, SegmentedGeometry.thumbLeft(300f, 3f, 3, 2f) + SegmentedGeometry.cellWidth(300f, 3f, 3))
    }

    @Test
    fun `the segments sit 4 dp in from a normal track and 3 dp in from a glass one`() {
        assertEquals(4f, SegmentedGeometry.insetDp(SurfaceMaterial.Flat))
        assertEquals(3f, SegmentedGeometry.insetDp(SurfaceMaterial.Glass))
        assertEquals(3f, SegmentedGeometry.insetDp(SurfaceMaterial.Etched))
    }

    @Test
    fun `no value selected finds no index`() {
        assertEquals(-1, SegmentedGeometry.indexOf(listOf("a", "b"), "c"))
        assertEquals(1, SegmentedGeometry.indexOf(listOf("a", "b"), "b"))
    }

    @Test
    fun `the thumb radius is the pill in normal and the glass tile less the padding in liquid glass`() {
        assertEquals(3f, SegmentedGeometry.thumbRadiusDp(liquidGlass = false))
        assertEquals(23f, SegmentedGeometry.thumbRadiusDp(liquidGlass = true))
    }

    @Test
    fun `the thumb slides longer in liquid glass`() {
        assertEquals(200, SegmentedGeometry.slideMillis(liquidGlass = false))
        assertEquals(320, SegmentedGeometry.slideMillis(liquidGlass = true))
    }

    @Test
    fun `a segment is at least 48 dp`() {
        assertEquals(48, SegmentedGeometry.TARGET_DP)
    }

    @Test
    fun `the normal thumb is the accent gradient`() {
        val spec = SegmentedGeometry.thumbSpec(flat, flat.accent)
        assertEquals(flat.accent.accent, spec.fillGradient)
        assertEquals(3f, spec.radiusDp)
        assertNull(spec.shadow)
        assertEquals(0, spec.hairline)
    }

    @Test
    fun `the glass thumb is the selection gradient with a rim and a shadow`() {
        val spec = SegmentedGeometry.thumbSpec(glass, glass.accent)
        assertEquals(listOf(glass.accent.tint, glass.accent.accent.last()), spec.fillGradient)
        assertEquals(Argb.withAlpha(Argb.WHITE, 0.22), spec.hairline)
        assertEquals(0.5f, spec.hairlineDp)
        assertNotNull(spec.shadow)
        assertEquals(23f, spec.radiusDp)
    }

    @Test
    fun `the track is a bordered card in normal etched on glass and a neutral fill over the page`() {
        val card = SegmentedGeometry.trackSpec(flat, SurfaceMaterial.Flat)
        assertEquals(flat.surface.surfaceSolid, card.fill)
        assertEquals(flat.surface.border, card.hairline)
        assertEquals(4f, card.radiusDp)
        val etched = SegmentedGeometry.trackSpec(glass, SurfaceMaterial.Etched)
        assertEquals(glass.surface.glassInk(0.06), etched.fill)
        assertEquals(glass.surface.glassInk(0.12), etched.hairline)
        assertEquals(26f, etched.radiusDp)
        val neutral = SegmentedGeometry.trackSpec(glass, SurfaceMaterial.Glass)
        assertEquals(GlassFills.spec(glass, moe.boundless.kmp.ui.theme.PanelRadius.Tile, neutral = true), neutral)
    }

    @Test
    fun `normal labels are semibold muted and on accent`() {
        val theme = PanelTheme(flat)
        val labels = SegmentLabels.of(theme, flat.accent)
        assertEquals(FontWeight(600), labels.idle.fontWeight)
        assertEquals(FontWeight(600), labels.selected.fontWeight)
        assertEquals(theme.textMuted, labels.idle.color)
        assertEquals(Color(flat.accent.onAccent), labels.selected.color)
        assertNull(labels.selected.shadow)
        assertEquals(0.sp, labels.selected.letterSpacing)
    }

    @Test
    fun `glass labels are bigger and the selected one is bold with a halo on light ink`() {
        val theme = PanelTheme(glass)
        val labels = SegmentLabels.of(theme, glass.accent)
        assertEquals(12.5.sp, labels.selected.fontSize)
        assertEquals(0.1.sp, labels.selected.letterSpacing)
        assertEquals(FontWeight(700), labels.selected.fontWeight)
        assertEquals(FontWeight(600), labels.idle.fontWeight)
        assertEquals(theme.text.copy(alpha = 0.7f), labels.idle.color)
        assertNotNull(labels.selected.shadow, "white ink gets a dark halo")
        assertEquals(
            0x4D,
            (
                labels.selected.shadow
                    ?.color
                    ?.toArgb() ?: 0
            ) ushr 24 and 0xFF,
            "30 percent black",
        )
    }

    @Test
    fun `a dark ink on the thumb gets no halo`() {
        val mono = PreviewLooks.of(ChromeFinish.Glass, AppearanceMode.Dark, AccentPalettes.MONOCHROME_ID)
        assertTrue(Argb.luminance(mono.accent.onAccent) < 0.5, "silver with dark ink")
        assertNull(SegmentLabels.of(PanelTheme(mono), mono.accent).selected.shadow)
    }
}
