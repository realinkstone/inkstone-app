package moe.boundless.kmp.ui.panel

import moe.boundless.core.model.design.Argb
import moe.boundless.core.model.design.Metrics
import moe.boundless.core.model.design.TextRole
import moe.boundless.kmp.ui.theme.Dimens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The numbers of the poster cover parts, the progress track, the brand mark, the top bar and the inline empty state. */
class PosterPartsTest {
    private fun alphaOf(color: Int): Double = Argb.alpha(color) / 255.0

    @Test
    fun `a cover is 2 by 3 with the tile radius and 16 in glass`() {
        assertEquals(2f / 3f, PosterCovers.ASPECT)
        assertEquals(2f / 3f, Dimens.coverAspect, 0.0001f)
        assertEquals(6.0, PosterCovers.radiusDp(liquidGlass = false))
        assertEquals(16.0, PosterCovers.radiusDp(liquidGlass = true))
    }

    @Test
    fun `the cover rim is white at 13 percent on dark and black at 8 on light`() {
        val dark = PosterCovers.rimColor(dark = true)
        assertEquals(Argb.WHITE and 0x00FFFFFF, dark and 0x00FFFFFF)
        assertEquals(0.13, alphaOf(dark), 0.005)
        val light = PosterCovers.rimColor(dark = false)
        assertEquals(Argb.BLACK and 0x00FFFFFF, light and 0x00FFFFFF)
        assertEquals(0.08, alphaOf(light), 0.005)
    }

    @Test
    fun `a chosen cover gets a tint scrim at 35 percent and the ring only in glass`() {
        val tint = 0xFF4B3AED.toInt()
        val scrim = PosterCovers.scrimColor(tint)
        assertEquals(tint and 0x00FFFFFF, scrim and 0x00FFFFFF)
        assertEquals(0.35, alphaOf(scrim), 0.005)
        assertEquals(2f, PosterCovers.SELECTION_RING_DP)
        assertTrue(PosterCovers.hasRing(liquidGlass = true, selected = true))
        assertFalse(PosterCovers.hasRing(liquidGlass = true, selected = false))
        assertFalse(PosterCovers.hasRing(liquidGlass = false, selected = true))
    }

    @Test
    fun `the caption sits 7 dp under the cover and the glass meta line is 1 dp lower`() {
        assertEquals(7, PosterCaptions.TITLE_GAP_DP)
        assertEquals(2, PosterCaptions.metaGapDp(liquidGlass = false))
        assertEquals(3, PosterCaptions.metaGapDp(liquidGlass = true))
        assertEquals(2, PosterCaptions.TITLE_MAX_LINES)
    }

    @Test
    fun `the progress fill is clamped and never negative`() {
        assertEquals(0f, ProgressTracks.clamp(-0.5f))
        assertEquals(0.4f, ProgressTracks.clamp(0.4f))
        assertEquals(1f, ProgressTracks.clamp(3f))
        assertEquals(0f, ProgressTracks.clamp(Float.NaN))
        assertEquals(50f, ProgressTracks.fillWidth(200f, 0.25f))
        assertEquals(2.0, ProgressTracks.RADIUS_DP.toDouble())
        assertEquals(0.18, ProgressTracks.TRACK_ALPHA)
    }

    @Test
    fun `the brand tile corner is 22 percent of its side`() {
        assertEquals(0.22f, BrandMarks.CORNER_FRACTION)
        assertEquals(6.16f, BrandMarks.cornerRadius(28f), 0.001f)
        assertEquals(14.08f, BrandMarks.cornerRadius(64f), 0.001f)
    }

    @Test
    fun `a title with no navigation icon is brought to the 20 dp gutter`() {
        assertEquals(4, PanelTopBars.titleInsetDp)
        assertEquals(Metrics.SCREEN_GUTTER.toInt(), PanelTopBars.STOCK_TITLE_INSET_DP + PanelTopBars.titleInsetDp)
    }

    @Test
    fun `the title role is the title and the larger h1 only for a prominent glass title`() {
        assertEquals(TextRole.Title, PanelTopBars.titleRole(liquidGlass = false, prominent = true))
        assertEquals(TextRole.Title, PanelTopBars.titleRole(liquidGlass = true, prominent = false))
        assertEquals(TextRole.H1, PanelTopBars.titleRole(liquidGlass = true, prominent = true))
        assertEquals(28, PanelTopBars.MARK_DP)
        assertEquals(10, PanelTopBars.MARK_GAP_DP)
    }

    @Test
    fun `the inline empty state keeps the Flutter spacing`() {
        assertEquals(20, InlineEmptyStates.VERTICAL_PADDING_DP)
        assertEquals(32, InlineEmptyStates.ICON_DP)
        assertEquals(10, InlineEmptyStates.ICON_GAP_DP)
        assertEquals(6, InlineEmptyStates.BODY_GAP_DP)
        assertEquals(16, InlineEmptyStates.ACTION_GAP_DP)
    }
}
