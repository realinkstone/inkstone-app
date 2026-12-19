package moe.boundless.core.model.design

import kotlin.test.Test
import kotlin.test.assertEquals

class PanelRadiiTest {
    @Test
    fun `Normal radii equal the Dart scale`() {
        assertEquals(3.0, PanelRadii.PILL)
        assertEquals(4.0, PanelRadii.BUTTON)
        assertEquals(6.0, PanelRadii.TILE)
        assertEquals(8.0, PanelRadii.CARD)
        assertEquals(10.0, PanelRadii.BIG)
    }

    @Test
    fun `Liquid Glass radii are three times plus eight`() {
        assertEquals(17.0, PanelRadii.PILL_GLASS)
        assertEquals(20.0, PanelRadii.BUTTON_GLASS)
        assertEquals(26.0, PanelRadii.TILE_GLASS)
        assertEquals(32.0, PanelRadii.CARD_GLASS)
        assertEquals(38.0, PanelRadii.BIG_GLASS)
    }

    @Test
    fun `glassRadius agrees with the named glass radii`() {
        assertEquals(PanelRadii.PILL_GLASS, PanelRadii.glassRadius(PanelRadii.PILL))
        assertEquals(PanelRadii.BUTTON_GLASS, PanelRadii.glassRadius(PanelRadii.BUTTON))
        assertEquals(PanelRadii.TILE_GLASS, PanelRadii.glassRadius(PanelRadii.TILE))
        assertEquals(PanelRadii.CARD_GLASS, PanelRadii.glassRadius(PanelRadii.CARD))
        assertEquals(PanelRadii.BIG_GLASS, PanelRadii.glassRadius(PanelRadii.BIG))
    }

    @Test
    fun `poster covers have a fixed glass radius`() {
        assertEquals(16.0, PanelRadii.COVER_GLASS)
    }
}

class MetricsTest {
    @Test
    fun `gutters and gaps equal section 3 point 6`() {
        assertEquals(20.0, Metrics.SCREEN_GUTTER)
        assertEquals(Insets(20.0, 12.0, 20.0, 4.0), Metrics.tabHeaderPadding)
        assertEquals(22.0, Metrics.SECTION_GAP)
        assertEquals(12.0, Metrics.SECTION_GAP_MIN)
        assertEquals(32.0, Metrics.SECTION_GAP_MAX)
        assertEquals(10.0, Metrics.EYEBROW_GAP)
        assertEquals(20.0, Metrics.PANEL_CARD_PADDING)
    }

    @Test
    fun `settings rows differ between Normal and Liquid Glass`() {
        assertEquals(Padding2(14.0, 12.0), Metrics.settingsRowPadding(liquidGlass = false))
        assertEquals(Padding2(16.0, 13.0), Metrics.settingsRowPadding(liquidGlass = true))
        assertEquals(28.0, Metrics.iconMark(liquidGlass = false))
        assertEquals(30.0, Metrics.iconMark(liquidGlass = true))
        assertEquals(PanelRadii.BUTTON, Metrics.iconMarkRadius(liquidGlass = false))
        assertEquals(10.0, Metrics.iconMarkRadius(liquidGlass = true))
        assertEquals(16.0, Metrics.ICON_GLYPH)
        assertEquals(12.0, Metrics.iconLabelGap(liquidGlass = false))
        assertEquals(13.0, Metrics.iconLabelGap(liquidGlass = true))
    }

    @Test
    fun `dividers are a hairline in Normal and half a point on glass`() {
        assertEquals(1.0, Metrics.DIVIDER_FLAT)
        assertEquals(0.5, Metrics.DIVIDER_GLASS)
        assertEquals(0.10, Metrics.DIVIDER_GLASS_ALPHA)
    }

    @Test
    fun `grids chips and buttons equal the table`() {
        assertEquals(12.0, Metrics.GRID_GAP_ACROSS)
        assertEquals(16.0, Metrics.GRID_GAP_DOWN)
        assertEquals(12.0, Metrics.GRID_GAP_DOWN_COMPACT)
        assertEquals(Insets(20.0, 0.0, 20.0, 10.0), Metrics.chipRowPadding)
        assertEquals(8.0, Metrics.CHIP_GAP)
        assertEquals(Padding2(14.0, 8.0), Metrics.chipPadding)
        assertEquals(Padding2(20.0, 14.0), Metrics.buttonPadding)
    }

    @Test
    fun `a cover is two wide for three tall and a readable column is 720`() {
        assertEquals(2.0, Metrics.COVER_ASPECT * 3.0, 1e-12)
        assertEquals(720.0, Metrics.READABLE_MAX_WIDTH)
    }
}
