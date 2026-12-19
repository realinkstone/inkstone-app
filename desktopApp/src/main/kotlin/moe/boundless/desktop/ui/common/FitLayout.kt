package moe.boundless.desktop.ui.common

import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.boundless.desktop.ui.browse.RailArrows
import moe.boundless.kmp.ui.theme.Dimens
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

/**
 * The one rule every list, grid and shelf of the desktop app lays its tiles out by, so a window of any width is used to its edges.
 * The columns come from the width and the narrowest a tile may be; the tile is then stretched so the columns fill the row exactly
 * (the pixels that do not divide go to the first tiles, one each); the stretch stops at a widest tile so a cover never becomes a
 * poster, and past that cap the grid adds a column instead. The gaps never change. Sizes are in dp unless a name says pixels.
 */
internal object FitMath {
    /** The widest and narrowest a tile of [minTile]..[maxTile] gets, with [gap] between tiles. The cap wins over the minimum. */
    data class Rule(
        val minTile: Double,
        val maxTile: Double,
        val gap: Double,
    ) {
        val cap: Double get() = max(maxTile, minTile)
    }

    /**
     * How many columns [available] holds under [rule], at least one. Count the columns the minimum tile allows; if stretching that
     * many to the full width would pass the cap, take the fewest columns that keep every tile at or under it.
     */
    fun columns(
        available: Double,
        rule: Rule,
    ): Int {
        if (available <= 0.0 || rule.minTile <= 0.0) return 1
        val byMinimum = max(1, floor((available + rule.gap) / (rule.minTile + rule.gap) + EPSILON).toInt())
        if (tile(available, byMinimum, rule.gap) <= rule.cap + EPSILON) return byMinimum
        return max(byMinimum, ceil((available + rule.gap) / (rule.cap + rule.gap) - EPSILON).toInt())
    }

    /** The width of one tile when [columns] columns share [available] with [gap] between them. */
    fun tile(
        available: Double,
        columns: Int,
        gap: Double,
    ): Double {
        val count = max(1, columns)
        return (available - gap * (count - 1)) / count
    }

    /**
     * The widths in pixels of [columns] tiles that fill [available] pixels with [gap] pixels between them: the sum of the widths and
     * the gaps is exactly [available], and the pixels left over go to the first tiles, one each.
     */
    fun sizes(
        available: Int,
        columns: Int,
        gap: Int,
    ): List<Int> {
        val count = max(1, columns)
        return List(count) { index -> sizeAt(index, available, count, gap) }
    }

    /** The width in pixels of the tile at [index] of a row of [columns] tiles; a shelf past its first screen repeats the pattern. */
    fun sizeAt(
        index: Int,
        available: Int,
        columns: Int,
        gap: Int,
    ): Int {
        val count = max(1, columns)
        val room = max(0, available - gap * (count - 1))
        val extra = room % count
        return room / count + if (index % count < extra) 1 else 0
    }

    /** What a shelf of a few tiles takes: how many columns it shows and how wide the row of them is. */
    data class ShelfFit(
        val columns: Int,
        val width: Double,
    )

    /**
     * The columns of a shelf that holds only [count] tiles. A shelf with fewer tiles than the window has columns stretches them to
     * fill the row, up to the cap; past the cap the tiles stay at it and the row ends short of the edge, which is better than
     * posters. A shelf with enough tiles is the plain [columns] rule over all of [available].
     */
    fun shelf(
        available: Double,
        rule: Rule,
        count: Int,
    ): ShelfFit {
        val columns = max(1, minOf(columns(available, rule), count))
        val stretched = tile(available, columns, rule.gap)
        val width = if (stretched <= rule.cap + EPSILON) available else rule.cap * columns + rule.gap * (columns - 1)
        return ShelfFit(columns, width)
    }

    private const val EPSILON = 1e-9
}

/**
 * The tiles of one place: no narrower than [min] where the width allows, and never wider than [max]. A cap over twice the minimum
 * keeps both promises at every width.
 */
@Immutable
internal data class FitSpec(
    val min: Dp,
    val max: Dp,
) {
    /** The rule for tiles with [gap] between them. */
    fun rule(gap: Dp): FitMath.Rule = FitMath.Rule(min.value.toDouble(), max.value.toDouble(), gap.value.toDouble())

    /** How many columns a row [width] wide holds; a shelf of only [count] tiles shows no more columns than tiles. */
    fun columns(
        width: Dp,
        gap: Dp = Dimens.gridGapAcross,
        count: Int = Int.MAX_VALUE,
    ): Int = FitMath.shelf(width.value.toDouble(), rule(gap), count).columns

    companion object {
        /** Tiles that are [target] wide when the width divides well, from a little under it to the cap that keeps covers covers. */
        fun around(
            target: Dp,
            shrink: Float = SHRINK,
            grow: Float = GROW,
        ): FitSpec = FitSpec(target * shrink, target * grow)

        private const val SHRINK = 0.86f
        private const val GROW = 1.55f
    }
}

/** The columns of a [FitSpec] for a lazy vertical grid. The grid's own spacing is the gap, so the count and the layout agree. */
@Immutable
internal class FitCells(
    private val spec: FitSpec,
) : GridCells {
    override fun Density.calculateCrossAxisCellSizes(
        availableSize: Int,
        spacing: Int,
    ): List<Int> {
        val columns = spec.columns(availableSize.toDp(), spacing.toDp())
        return FitMath.sizes(availableSize, columns, spacing)
    }

    // The grid compares its cells to decide whether to measure again, so equal rules must be equal.
    override fun equals(other: Any?): Boolean = other is FitCells && other.spec == spec

    override fun hashCode(): Int = spec.hashCode()
}

/**
 * A lazy grid whose tiles fill its width: the columns of [spec], the gaps constant, the last row at the same tile width and
 * aligned left. Each row is as tall as its tiles are, so a cover keeps its shape at every width.
 */
@Composable
internal fun FitGrid(
    spec: FitSpec,
    modifier: Modifier = Modifier,
    state: LazyGridState = rememberLazyGridState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    gapAcross: Dp = Dimens.gridGapAcross,
    gapDown: Dp = Dimens.gridGapDown,
    userScrollEnabled: Boolean = true,
    content: LazyGridScope.() -> Unit,
) {
    val cells = remember(spec) { FitCells(spec) }
    LazyVerticalGrid(
        columns = cells,
        modifier = modifier,
        state = state,
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(gapAcross),
        verticalArrangement = Arrangement.spacedBy(gapDown),
        userScrollEnabled = userScrollEnabled,
        content = content,
    )
}

/** The widths of the tiles of a [FitShelf]: [columns] of them fill the row, and the ones past the first screen repeat the pattern. */
@Immutable
internal class FitWidths(
    private val density: Density,
    private val available: Int,
    private val gap: Int,
    val columns: Int,
) {
    /** The width of the tile at [index]. */
    fun at(index: Int): Dp = with(density) { FitMath.sizeAt(index, available, columns, gap).toDp() }

    /** The width of a tile in pixels, for the tests. */
    fun pixelsAt(index: Int): Int = FitMath.sizeAt(index, available, columns, gap)
}

/**
 * A shelf that shows as many tiles as fit and scrolls on past them: the tiles are stretched so the first screenful fills the row to
 * its edge (see [FitMath]), with the arrows of [RailArrows] over it for the pointer unless [arrows] is off. [content] adds the lazy items and sizes each one
 * with [FitWidths.at]; the vertical size is the item's own, so the row follows the cover shape.
 */
@Composable
internal fun FitShelf(
    spec: FitSpec,
    modifier: Modifier = Modifier,
    gap: Dp = Dimens.gridGapAcross,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(),
    verticalAlignment: Alignment.Vertical = Alignment.Top,
    arrows: Boolean = true,
    rowModifier: Modifier = Modifier,
    fling: FlingBehavior? = null,
    count: Int = Int.MAX_VALUE,
    content: LazyListScope.(FitWidths) -> Unit,
) {
    val row: @Composable () -> Unit = {
        BoxWithConstraints {
            val density = LocalDensity.current
            val direction = LocalLayoutDirection.current
            val widths =
                remember(spec, gap, count, constraints.maxWidth, contentPadding, density, direction) {
                    val gapPx = with(density) { gap.roundToPx() }
                    val sides = contentPadding.calculateLeftPadding(direction) + contentPadding.calculateRightPadding(direction)
                    val inside = max(0, constraints.maxWidth - with(density) { sides.roundToPx() })
                    val insideDp = with(density) { inside.toDp() }
                    val fit = FitMath.shelf(insideDp.value.toDouble(), spec.rule(gap), count)
                    // A short shelf stops at the cap: its row is as wide as its tiles make it, and the rest of the line is left empty.
                    val row = if (fit.width >= insideDp.value - 1e-6) inside else with(density) { fit.width.dp.roundToPx() }
                    FitWidths(density, row, gapPx, fit.columns)
                }
            LazyRow(
                modifier = rowModifier,
                state = state,
                contentPadding = contentPadding,
                horizontalArrangement = Arrangement.spacedBy(gap),
                verticalAlignment = verticalAlignment,
                flingBehavior = fling ?: ScrollableDefaults.flingBehavior(),
            ) { content(widths) }
        }
    }
    if (arrows) RailArrows(state, modifier, row) else Box(modifier) { row() }
}
