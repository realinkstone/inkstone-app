package moe.boundless.desktop.ui.reader.comic

import moe.boundless.core.model.reader.StripGeometry
import kotlin.math.roundToInt

/** A place in the strip as the layout manager takes it: a row and how far into the row the viewport top is. */
internal data class StripPlace(
    val row: Int,
    val intoRow: Int,
)

/** Where a command or a landing puts the strip. All in pixels of the list. */
internal object ScrollTargets {
    /** A key or the menu step in the reader's Mac sense: 72 logical pixels, the Flutter line. */
    const val LINE_DP: Int = 72

    /** The distance a viewport share scrolls, signed. */
    fun viewportPx(
        forward: Boolean,
        share: Double,
        viewportHeightPx: Int,
    ): Int = ((if (forward) 1 else -1) * share * viewportHeightPx).roundToInt()

    /** The distance of one line, signed. */
    fun linePx(
        forward: Boolean,
        density: Float,
    ): Int = ((if (forward) 1 else -1) * LINE_DP * density).roundToInt()

    /** The offset a share of the strip stands for, held to the scrollable range. */
    fun fractionOffsetPx(
        fraction: Double,
        extentPx: Double,
    ): Double = (if (fraction.isNaN()) 0.0 else fraction.coerceIn(0.0, 1.0)) * extentPx

    /** The row at [offsetPx] and the distance into it. An offset past the end is the end of the last row. */
    fun placeAt(
        geometry: StripGeometry,
        offsetPx: Double,
    ): StripPlace {
        if (geometry.pageCount == 0) return StripPlace(0, 0)
        val row = geometry.pageForOffset(offsetPx)
        val into = (offsetPx - geometry.offsetForPage(row)).roundToInt().coerceAtLeast(0)
        return StripPlace(row, into)
    }
}
