package moe.boundless.core.common

import kotlin.math.ceil
import kotlin.math.max

/**
 * The column rule of every cover grid, so Android and Apple lay out the same number of columns at the same width. Tiles
 * have a maximum width, not a minimum: the grid takes as many columns as it needs to keep every tile at or under it. It is
 * the Flutter app's `SliverGridDelegateWithMaxCrossAxisExtent`, with the gaps counted so the maximum really holds. All
 * sizes are in dp or points.
 */
public object AdaptiveGrid {
    /** The widest a cover gets on a phone: three across at about 360. */
    public const val PHONE_TILE_WIDTH: Double = 130.0

    /** The widest a cover gets on a tablet, a foldable unfolded, an iPad or a Mac window. */
    public const val TABLET_TILE_WIDTH: Double = 180.0

    /** From this width on a window counts as a tablet, which is the start of the medium window size class. */
    public const val TABLET_MIN_WIDTH: Double = 600.0

    /** The widest cover for a window [windowWidth] wide, before any reader scale. */
    public fun maxTileWidth(windowWidth: Double): Double = if (windowWidth >= TABLET_MIN_WIDTH) TABLET_TILE_WIDTH else PHONE_TILE_WIDTH

    /** The widest cover for a window [windowWidth] wide after the reader's Browse grid size [scale]: 1 leaves it as it is. */
    public fun scaledTileWidth(
        windowWidth: Double,
        scale: Double,
    ): Double = maxTileWidth(windowWidth) * scale

    /** How many columns fit [availableWidth] when no tile may pass [maxTileWidth]. At least one. */
    public fun columnCount(
        availableWidth: Double,
        maxTileWidth: Double,
        spacing: Double,
    ): Int {
        if (availableWidth <= 0.0 || maxTileWidth <= 0.0) return 1
        return max(1, ceil((availableWidth + spacing) / (maxTileWidth + spacing)).toInt())
    }

    /** The width of one tile when [columns] columns share [availableWidth] with [spacing] between them. */
    public fun tileWidth(
        availableWidth: Double,
        columns: Int,
        spacing: Double,
    ): Double {
        val count = max(1, columns)
        return (availableWidth - spacing * (count - 1)) / count
    }
}
