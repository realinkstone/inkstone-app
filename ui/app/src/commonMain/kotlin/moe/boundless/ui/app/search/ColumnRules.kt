package moe.boundless.ui.app.search

import moe.boundless.core.common.AdaptiveGrid
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** The columns of the results grid. */
internal object ColumnRules {
    /** The gap between two covers across the grid, and between two rows of them. */
    const val GAP_ACROSS_DP: Int = 12
    const val GAP_DOWN_DP: Int = 18

    /** The narrowest a cover gets, in dp: two lines of a title fit at this width. */
    const val MIN_TILE_DP: Double = 104.0

    private const val EPSILON = 1e-6

    /**
     * How many columns a grid [availableDp] wide has in a window [windowDp] wide when the reader's grid size is [scale]. The rule is
     * the shared one (a phone cover is 130 dp at most and a tablet one 180, times the scale), cut back where it would leave a cover
     * under [MIN_TILE_DP]. At least one.
     */
    fun columnsOf(
        availableDp: Double,
        windowDp: Double,
        scale: Double,
    ): Int {
        val widest = AdaptiveGrid.scaledTileWidth(windowDp, scale)
        val rule = AdaptiveGrid.columnCount(availableDp, widest, GAP_ACROSS_DP.toDouble())
        if (availableDp <= 0.0) return max(1, rule)
        val narrowest = min(MIN_TILE_DP, widest)
        val fit = floor((availableDp + GAP_ACROSS_DP) / (narrowest + GAP_ACROSS_DP) + EPSILON).toInt()
        return max(1, min(rule, fit))
    }
}
