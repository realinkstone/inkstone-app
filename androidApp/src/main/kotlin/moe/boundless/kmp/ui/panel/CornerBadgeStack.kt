package moe.boundless.kmp.ui.panel

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.ParentDataModifier
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import moe.boundless.core.model.library.PosterBadgeCorner
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel
import kotlin.math.max
import kotlin.math.min

/** The four corners of a cover a badge can sit in. Start and end follow the reading direction. */
internal enum class BadgeCorner(
    /** Whether the corner is on the top edge. */
    val isTop: Boolean,
    /** Whether the corner is on the start edge. */
    val isStart: Boolean,
) {
    /** Top start. */
    TopStart(isTop = true, isStart = true),

    /** Top end. */
    TopEnd(isTop = true, isStart = false),

    /** Bottom start. */
    BottomStart(isTop = false, isStart = true),

    /** Bottom end. */
    BottomEnd(isTop = false, isStart = false),
}

/** The corner of the stack for the corner the settings name: left and right follow the reading direction. */
internal fun PosterBadgeCorner.toStack(): BadgeCorner =
    when (this) {
        PosterBadgeCorner.TopLeft -> BadgeCorner.TopStart
        PosterBadgeCorner.TopRight -> BadgeCorner.TopEnd
        PosterBadgeCorner.BottomLeft -> BadgeCorner.BottomStart
        PosterBadgeCorner.BottomRight -> BadgeCorner.BottomEnd
    }

/** The placement rules of the corner stack (`CornerBadgeStack` in `poster_badges.dart`). Pure, in pixels, so a test pins them. */
internal object CornerStacks {
    /** The distance from the cover edge to the first chip in Normal. */
    const val INSET_DP = 6

    /** The distance from the cover edge to the first chip in Liquid Glass. */
    const val INSET_GLASS_DP = 8

    /** The space between two chips in one corner. */
    const val GAP_DP = 4

    /** The inset for the look in use. */
    fun insetDp(liquidGlass: Boolean): Int = if (liquidGlass) INSET_GLASS_DP else INSET_DP

    /** The widest a chip may be in a stack [width] wide: the width less an inset on each side. */
    fun room(
        width: Int,
        inset: Int,
    ): Int = max(0, width - inset * 2)

    /**
     * The widest a chip of each corner (in [BadgeCorner] order) may be, given the width each corner's widest chip wants. Two corners
     * on one edge share its [room]: the wider one gives way, down to half of it, so their chips never overlap.
     */
    fun limits(
        wanted: IntArray,
        room: Int,
        gap: Int,
    ): IntArray {
        val limit = IntArray(wanted.size) { room }
        for ((start, end) in listOf(BadgeCorner.TopStart to BadgeCorner.TopEnd, BadgeCorner.BottomStart to BadgeCorner.BottomEnd)) {
            val startWidth = wanted[start.ordinal]
            val endWidth = wanted[end.ordinal]
            if (startWidth <= 0 || endWidth <= 0 || startWidth + gap + endWidth <= room) continue
            val half = (room - gap) / 2
            if (startWidth >= endWidth) {
                limit[start.ordinal] = max(half, room - gap - endWidth)
                limit[end.ordinal] = minOf(endWidth, room - gap - limit[start.ordinal])
            } else {
                limit[end.ordinal] = max(half, room - gap - startWidth)
                limit[start.ordinal] = minOf(startWidth, room - gap - limit[end.ordinal])
            }
        }
        return limit
    }

    /** Where a chip [itemWidth] wide starts across: [inset] from its corner's side edge. */
    fun x(
        corner: BadgeCorner,
        width: Int,
        inset: Int,
        itemWidth: Int,
        rtl: Boolean = false,
    ): Int = if (corner.isStart != rtl) inset else width - inset - itemWidth

    /**
     * Where a chip [itemHeight] tall starts down. [stacked] is the height and gaps of the chips of its corner placed before it, so
     * chips stack away from the edge in list order: the first chip of a bottom corner sits lowest. Bottom corners ride up by [lift]
     * to clear a bar or a title band.
     */
    fun y(
        corner: BadgeCorner,
        height: Int,
        inset: Int,
        lift: Int,
        itemHeight: Int,
        stacked: Int,
    ): Int = if (corner.isTop) inset + stacked else height - inset - lift - stacked - itemHeight
}

/** Marks a chip with the corner it belongs in, inside a [CornerBadgeStack]. */
@Stable
internal interface CornerBadgeScope {
    /** Puts this chip in [corner]. A chip with no corner goes top start. */
    fun Modifier.corner(corner: BadgeCorner): Modifier
}

private object CornerBadgeScopeImpl : CornerBadgeScope {
    override fun Modifier.corner(corner: BadgeCorner): Modifier = this.then(CornerData(corner))
}

private data class CornerData(
    val corner: BadgeCorner,
) : ParentDataModifier {
    override fun Density.modifyParentData(parentData: Any?): Any = corner
}

private class CornerStackPolicy(
    private val inset: Dp,
    private val gap: Dp,
    private val lift: Dp,
) : MeasurePolicy {
    override fun MeasureScope.measure(
        measurables: List<Measurable>,
        constraints: Constraints,
    ): MeasureResult {
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else constraints.minWidth
        val height = if (constraints.hasBoundedHeight) constraints.maxHeight else constraints.minHeight
        val insetPx = inset.roundToPx()
        val gapPx = gap.roundToPx()
        val liftPx = lift.roundToPx()
        val room = CornerStacks.room(width, insetPx)
        val corners = measurables.map { it.parentData as? BadgeCorner ?: BadgeCorner.TopStart }
        // A measurable may be measured once, so the width each chip wants is asked for as an intrinsic and every chip is measured only at its final width.
        val natural = measurables.map { min(it.maxIntrinsicWidth(Constraints.Infinity), room) }
        val wanted = IntArray(BadgeCorner.entries.size)
        for (i in natural.indices) wanted[corners[i].ordinal] = max(wanted[corners[i].ordinal], natural[i])
        val limit = CornerStacks.limits(wanted, room, gapPx)
        // A chip wider than its corner may be is measured at the width it has, so its text is cut short and nothing overlaps.
        val placeables: List<Placeable> =
            measurables.mapIndexed {
                i,
                measurable,
                ->
                measurable.measure(Constraints(maxWidth = limit[corners[i].ordinal]))
            }
        val rtl = layoutDirection == LayoutDirection.Rtl
        return layout(width, height) {
            val stacked = IntArray(BadgeCorner.entries.size)
            for (i in placeables.indices) {
                val corner = corners[i]
                val placeable = placeables[i]
                placeable.place(
                    x = CornerStacks.x(corner, width, insetPx, placeable.width, rtl),
                    y = CornerStacks.y(corner, height, insetPx, liftPx, placeable.height, stacked[corner.ordinal]),
                )
                stacked[corner.ordinal] += placeable.height + gapPx
            }
        }
    }
}

/**
 * Lays chips over a cover, several to a corner. Mark each chip with `Modifier.corner(...)`. Chips of one corner stack away from the
 * cover edge in the order written, so the first chip of a bottom corner sits lowest; none overlap. A chip is never wider than the
 * cover less its insets. Fill the cover with it: it takes the size it is given. [inset] is the distance from the edge (6 dp, or 8 dp in
 * Liquid Glass, when left out), [gap] the space between chips, [lift] how far the bottom corners ride up. It draws nothing of its own.
 */
@Composable
internal fun CornerBadgeStack(
    modifier: Modifier = Modifier,
    inset: Dp = Dp.Unspecified,
    gap: Dp = CornerStacks.GAP_DP.dp,
    lift: Dp = 0.dp,
    content: @Composable CornerBadgeScope.() -> Unit,
) {
    val glass = MaterialTheme.panel.isGlass
    val edge = if (inset.isSpecified) inset else CornerStacks.insetDp(glass).dp
    val policy = remember(edge, gap, lift) { CornerStackPolicy(edge, gap, lift) }
    Layout(content = { CornerBadgeScopeImpl.content() }, modifier = modifier, measurePolicy = policy)
}

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun CornerBadgeStackPreview() =
    PreviewLooks {
        Box(Modifier.padding(24.dp).size(width = 120.dp, height = 180.dp).background(Color.DarkGray)) {
            CornerBadgeStack(modifier = Modifier.matchParentSize(), lift = 10.dp) {
                Text("tl 1", color = Color.White, modifier = Modifier.corner(BadgeCorner.TopStart))
                Text("tl 2", color = Color.White, modifier = Modifier.corner(BadgeCorner.TopStart))
                Text("tr", color = Color.White, modifier = Modifier.corner(BadgeCorner.TopEnd))
                Text("bl", color = Color.White, modifier = Modifier.corner(BadgeCorner.BottomStart))
                Text("br 1", color = Color.White, modifier = Modifier.corner(BadgeCorner.BottomEnd))
                Text("br 2", color = Color.White, modifier = Modifier.corner(BadgeCorner.BottomEnd))
            }
        }
    }
