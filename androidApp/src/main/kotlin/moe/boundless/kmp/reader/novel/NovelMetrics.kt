package moe.boundless.kmp.reader.novel

import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.feature.reader.rules.NovelBreakGeometry
import kotlin.math.max
import kotlin.math.min

/** The padding above and below the text of a page, in dp. */
internal data class VerticalInsets(
    val top: Double,
    val bottom: Double,
)

/** The columns of a paged screen, in dp (ported from `_buildBody`): one page, or a spread of two with a gutter between them. */
internal data class PageGeometry(
    val perScreen: Int,
    val columnWidth: Double,
    val gutter: Double,
    /** The distance from the window edge to the first column. */
    val side: Double,
    /** The height the paginator may fill, the window less both insets. */
    val textHeight: Double,
    val insets: VerticalInsets,
) {
    /** Whether two columns share the screen. */
    val spread: Boolean get() = perScreen == 2
}

/** The column of the scrolling text, in dp. */
internal data class ScrollGeometry(
    val side: Double,
    val textWidth: Double,
    val insets: VerticalInsets,
)

/**
 * The margin and column arithmetic of the novel text area (design 11.1, ported from `proseVerticalInsets` and `_buildBody`). Every
 * number is dp, so the same setting reads the same on every device. Pure.
 */
internal object NovelMetrics {
    private const val CONTENT_TOP_DP = 64.0
    private const val CONTENT_BOTTOM_DP = 88.0
    private const val CUTOUT_CLEARANCE_DP = 8.0
    private const val BASE_SIZE_DP = 16.0
    private const val LARGE_SIZE_DP = 18.0
    private const val SIDE_MARGIN_DP = 24.0
    private const val SPREAD_MARGIN_DP = 48.0
    private const val MEASURE_DP = 700.0
    private const val PERCENT = 100.0

    /** A window this wide, in landscape on a large screen, shows two columns. */
    const val SPREAD_MIN_WIDTH_DP: Double = 900.0

    /**
     * The padding above and below the text at [marginsVertical] percent. With full screen on the page runs under a cutout, so the
     * top never shrinks below the cutout plus 8 dp, capped at the 100 percent inset so the slider stays monotonic and 100 changes
     * nothing.
     */
    fun verticalInsets(
        marginsVertical: Double,
        fullScreen: Boolean,
        cutoutTopDp: Double,
    ): VerticalInsets {
        val scale = marginsVertical / PERCENT
        var top = CONTENT_TOP_DP * scale
        if (fullScreen && scale < 1) {
            val floor = min(CONTENT_TOP_DP, cutoutTopDp + CUTOUT_CLEARANCE_DP)
            top = max(top, floor)
        }
        return VerticalInsets(top, CONTENT_BOTTOM_DP * scale)
    }

    /** The text size in sp: 16 (18 on a large window) times the Font Size percent times the face's own scale. */
    fun textSizeSp(
        settings: NovelReaderSettings,
        largeWindow: Boolean,
    ): Double = (if (largeWindow) LARGE_SIZE_DP else BASE_SIZE_DP) * settings.fontSize / PERCENT * settings.font.sizeScale

    /** The padding left and right of the text on a phone, in dp. */
    fun sideMargin(settings: NovelReaderSettings): Double = SIDE_MARGIN_DP * settings.margins / PERCENT

    /** The widest a line gets: 700 dp on a large window, scaled the other way by Margins, and no limit on a phone. */
    fun measure(
        settings: NovelReaderSettings,
        largeWindow: Boolean,
    ): Double = if (largeWindow) MEASURE_DP * PERCENT / max(settings.margins, 1.0) else Double.POSITIVE_INFINITY

    /** Whether a window shows a spread: a large window wider than it is tall and at least 900 dp wide. */
    fun spreadFits(
        widthDp: Double,
        heightDp: Double,
        largeWindow: Boolean,
    ): Boolean = largeWindow && widthDp > heightDp && widthDp >= SPREAD_MIN_WIDTH_DP

    /** The columns of a paged screen in a window of [widthDp] by [heightDp]. */
    fun paged(
        widthDp: Double,
        heightDp: Double,
        settings: NovelReaderSettings,
        largeWindow: Boolean,
        windowWidthDp: Double = widthDp,
        windowHeightDp: Double = heightDp,
        cutoutTopDp: Double = 0.0,
    ): PageGeometry {
        val spread = settings.dualPage && spreadFits(windowWidthDp, windowHeightDp, largeWindow)
        val perScreen = if (spread) 2 else 1
        val outer = if (spread) SPREAD_MARGIN_DP * settings.margins / PERCENT else sideMargin(settings)
        val gutter = outer * 2
        val room = (widthDp - gutter * (perScreen - 1) - outer * 2) / perScreen
        val column = max(1.0, min(room, measure(settings, largeWindow)))
        val side = (widthDp - column * perScreen - gutter * (perScreen - 1)) / 2
        val insets = verticalInsets(settings.marginsVertical, settings.fullScreen, cutoutTopDp)
        return PageGeometry(perScreen, column, gutter, side, max(1.0, heightDp - insets.top - insets.bottom), insets)
    }

    /**
     * The column of the scrolling text in a window [widthDp] wide. The text fills the width, so taps and drags reach the edges. The
     * bottom inset holds the room the break card comes up in ([NovelBreakGeometry]).
     */
    fun scrolled(
        widthDp: Double,
        settings: NovelReaderSettings,
        largeWindow: Boolean,
        cutoutTopDp: Double = 0.0,
        withCard: Boolean = true,
    ): ScrollGeometry {
        val side = max(sideMargin(settings), (widthDp - measure(settings, largeWindow)) / 2)
        val insets = verticalInsets(settings.marginsVertical, settings.fullScreen, cutoutTopDp)
        // The room under the last line is where the break card sits, so the card never covers a line of text. Pull mode has no card.
        val bottom = NovelBreakGeometry.bottomInset(insets.bottom, withCard)
        return ScrollGeometry(side, max(1.0, widthDp - side * 2), VerticalInsets(insets.top, bottom))
    }
}
