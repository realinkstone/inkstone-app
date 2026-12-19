package moe.boundless.kmp.ui.adaptive

import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.boundless.core.common.AdaptiveGrid
import moe.boundless.kmp.ui.theme.Dimens
import kotlin.math.max

/**
 * Grid columns by the one rule both platforms share: as many as it takes to keep every tile at or under [maxTileWidth]
 * ([AdaptiveGrid.columnCount]). The grid must lay its cells out with the same [spacing] (`Arrangement.spacedBy`), which is
 * counted in the rule, so the maximum really holds.
 */
@Immutable
internal class AdaptiveGridCells(
    private val maxTileWidth: Dp,
    private val spacing: Dp,
) : GridCells {
    override fun Density.calculateCrossAxisCellSizes(
        availableSize: Int,
        spacing: Int,
    ): List<Int> {
        val columns =
            AdaptiveGrid.columnCount(
                availableWidth = availableSize.toDp().value.toDouble(),
                maxTileWidth = maxTileWidth.value.toDouble(),
                spacing = this@AdaptiveGridCells.spacing.value.toDouble(),
            )
        return splitCrossAxis(availableSize, columns, spacing)
    }

    // The grid compares its cells to decide whether to measure again, so equal rules must be equal.
    override fun equals(other: Any?): Boolean = other is AdaptiveGridCells && other.maxTileWidth == maxTileWidth && other.spacing == spacing

    override fun hashCode(): Int = 31 * maxTileWidth.hashCode() + spacing.hashCode()
}

/** The sizes of [columns] cells sharing [availableSize] pixels with [spacing] between them. The leftover pixels go to the first ones. */
internal fun splitCrossAxis(
    availableSize: Int,
    columns: Int,
    spacing: Int,
): List<Int> {
    val count = max(1, columns)
    val room = max(0, availableSize - spacing * (count - 1))
    val extra = room % count
    return List(count) { index -> room / count + if (index < extra) 1 else 0 }
}

/**
 * The cells for a grid in this window: tiles up to 130 dp on a phone and 180 dp from 600 dp wide, by [AdaptiveGrid.maxTileWidth], times
 * the reader's Browse grid size [scale].
 */
@Composable
internal fun rememberAdaptiveGridCells(
    spacing: Dp = Dimens.gridSpacing,
    scale: Float = 1f,
): AdaptiveGridCells {
    val maxTileWidth = AdaptiveGrid.scaledTileWidth(rememberWindowWidthDp().value.toDouble(), scale.toDouble()).dp
    return remember(maxTileWidth, spacing) { AdaptiveGridCells(maxTileWidth, spacing) }
}
