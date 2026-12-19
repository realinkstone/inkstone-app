package moe.boundless.kmp.series.page

import moe.boundless.kmp.ui.adaptive.WindowWidthClass

/** How a series page lays itself out. */
internal enum class SeriesLayout {
    /** One list: the details, the Continue button, the sticky Chapters header, the chapters. */
    SinglePane,

    /** The details on the left and the chapters on the right, each scrolling alone. */
    TwoPane,
}

/** The layout for a window of this class: two panes from the expanded class (840 dp), one list below it. */
internal fun seriesLayoutFor(widthClass: WindowWidthClass): SeriesLayout =
    if (widthClass ==
        WindowWidthClass.Expanded
    ) {
        SeriesLayout.TwoPane
    } else {
        SeriesLayout.SinglePane
    }

/** The layout for a window [widthDp] wide. The window decides, not the device: a foldable and a split screen are windows too. */
internal fun seriesLayoutForWidthDp(widthDp: Int): SeriesLayout = seriesLayoutFor(WindowWidthClass.fromWidthDp(widthDp))

private const val INFO_PANE_FRACTION = 0.34f
private const val INFO_PANE_MIN_DP = 360f
private const val INFO_PANE_MAX_DP = 420f

/**
 * The width of the details pane in a window [windowWidthDp] wide: a third of it, within the width the details need to read
 * like a phone page and the width past which they only waste room the chapters could use (the Flutter app's rule).
 */
internal fun infoPaneWidthDp(windowWidthDp: Float): Float =
    (windowWidthDp * INFO_PANE_FRACTION).coerceIn(INFO_PANE_MIN_DP, INFO_PANE_MAX_DP)

/** Lines of the synopsis while it is collapsed. */
internal const val SYNOPSIS_COLLAPSED_LINES: Int = 4
