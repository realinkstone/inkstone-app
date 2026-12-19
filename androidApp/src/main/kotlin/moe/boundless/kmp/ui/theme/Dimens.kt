package moe.boundless.kmp.ui.theme

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.Insets
import moe.boundless.core.model.design.Metrics
import moe.boundless.core.model.design.Padding2

/**
 * The few sizes every screen shares, so a gap is decided once. The first group is the original scale; the rest are the metrics
 * of the Flutter look (design 3.6), converted from [Metrics] so Android and Apple read one table.
 */
internal object Dimens {
    val spaceXs: Dp = 4.dp
    val spaceS: Dp = 8.dp
    val spaceM: Dp = 12.dp
    val spaceL: Dp = 16.dp
    val spaceXl: Dp = 24.dp

    /** The gap between covers in a grid, both ways. */
    val gridSpacing: Dp = 12.dp

    /** The widest a block of text or a form grows, so a line stays readable on a tablet or an unfolded foldable. */
    val readableMaxWidth: Dp = Metrics.READABLE_MAX_WIDTH.dp

    /** The gutter either side of a screen. */
    val screenGutter: Dp = Metrics.SCREEN_GUTTER.dp

    /** The padding around a tab header. */
    val tabHeaderPadding: PaddingValues = Metrics.tabHeaderPadding.toPadding()

    /** The gap between sections. */
    val sectionGap: Dp = Metrics.SECTION_GAP.dp

    /** The smallest section gap, for a layout that squeezes it. */
    val sectionGapMin: Dp = Metrics.SECTION_GAP_MIN.dp

    /** The largest section gap, for a layout that stretches it. */
    val sectionGapMax: Dp = Metrics.SECTION_GAP_MAX.dp

    /** The gap from an eyebrow label to its group. */
    val eyebrowGap: Dp = Metrics.EYEBROW_GAP.dp

    /** The padding of a card. */
    val panelCardPadding: Dp = Metrics.PANEL_CARD_PADDING.dp

    /** The glyph inside a row icon mark. */
    val iconGlyph: Dp = Metrics.ICON_GLYPH.dp

    /** The width of a flat divider, drawn in `border`. */
    val dividerFlat: Dp = Metrics.DIVIDER_FLAT.dp

    /** The width of a divider on glass, drawn in `glassInk(0.10)` and inset past the icon mark. */
    val dividerGlass: Dp = Metrics.DIVIDER_GLASS.dp

    /** The gap between grid columns. */
    val gridGapAcross: Dp = Metrics.GRID_GAP_ACROSS.dp

    /** The gap between grid rows. */
    val gridGapDown: Dp = Metrics.GRID_GAP_DOWN.dp

    /** The gap between grid rows when compact. */
    val gridGapDownCompact: Dp = Metrics.GRID_GAP_DOWN_COMPACT.dp

    /** The padding around a row of chips. */
    val chipRowPadding: PaddingValues = Metrics.chipRowPadding.toPadding()

    /** The gap between chips. */
    val chipGap: Dp = Metrics.CHIP_GAP.dp

    /** The padding inside a chip. */
    val chipPadding: PaddingValues = Metrics.chipPadding.toPadding()

    /** The padding inside a button. */
    val buttonPadding: PaddingValues = Metrics.buttonPadding.toPadding()

    /** A cover's width over its height, 2:3. */
    val coverAspect: Float = Metrics.COVER_ASPECT.toFloat()

    /** The side of a row icon mark: 28 in Normal, 30 in Liquid Glass. */
    fun iconMark(liquidGlass: Boolean): Dp = Metrics.iconMark(liquidGlass).dp

    /** The corner radius of a row icon mark: the button radius in Normal, 10 in Liquid Glass. */
    fun iconMarkRadius(liquidGlass: Boolean): Dp = Metrics.iconMarkRadius(liquidGlass).dp

    /** The gap between a row icon mark and its label: 12 in Normal, 13 in Liquid Glass. */
    fun iconLabelGap(liquidGlass: Boolean): Dp = Metrics.iconLabelGap(liquidGlass).dp

    /** The padding of a settings row: 14 by 12 in Normal, 16 by 13 in Liquid Glass. */
    fun settingsRowPadding(liquidGlass: Boolean): PaddingValues = Metrics.settingsRowPadding(liquidGlass).toPadding()

    private fun Insets.toPadding(): PaddingValues = PaddingValues(left.dp, top.dp, right.dp, bottom.dp)

    private fun Padding2.toPadding(): PaddingValues = PaddingValues(horizontal.dp, vertical.dp)
}
