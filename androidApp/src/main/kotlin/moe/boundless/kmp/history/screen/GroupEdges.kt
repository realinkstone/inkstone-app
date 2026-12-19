package moe.boundless.kmp.history.screen

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Where a row sits in the card of its day. A lazy list cannot wrap its rows in one card, so each row draws its own slice of it:
 * the first row carries the top corners, the last the bottom corners, and the rows between are straight (Flutter's `_CardEdgeClip`).
 */
internal enum class GroupEdge {
    /** The only row of its card: all four corners. */
    Only,

    /** The first of several: the top corners. */
    First,

    /** Neither first nor last: no corners. */
    Middle,

    /** The last of several: the bottom corners. */
    Last,
}

/** The pure rules of the day card. */
internal object GroupEdges {
    /** The edge of the row at [index] in a card of [count] rows. */
    fun of(
        index: Int,
        count: Int,
    ): GroupEdge =
        when {
            count <= 1 -> GroupEdge.Only
            index <= 0 -> GroupEdge.First
            index >= count - 1 -> GroupEdge.Last
            else -> GroupEdge.Middle
        }

    /** Whether the row rounds its top corners. */
    fun roundsTop(edge: GroupEdge): Boolean = edge == GroupEdge.Only || edge == GroupEdge.First

    /** Whether the row rounds its bottom corners. */
    fun roundsBottom(edge: GroupEdge): Boolean = edge == GroupEdge.Only || edge == GroupEdge.Last

    /** Whether a 1 dp divider sits on the top edge of the row, between it and the row above. */
    fun dividerAbove(edge: GroupEdge): Boolean = edge == GroupEdge.Middle || edge == GroupEdge.Last

    /** Whether the row draws a border line along its top edge. */
    fun borderTop(edge: GroupEdge): Boolean = roundsTop(edge)

    /** Whether the row draws a border line along its bottom edge. */
    fun borderBottom(edge: GroupEdge): Boolean = roundsBottom(edge)
}

/** The four clip shapes of a card of corner [radius], made once so a list reuses them. */
@Immutable
internal class GroupShapes(
    /** The corner radius of the card. */
    val radius: Dp,
) {
    private val only = RoundedCornerShape(radius)
    private val first = RoundedCornerShape(topStart = radius, topEnd = radius, bottomEnd = 0.dp, bottomStart = 0.dp)
    private val last = RoundedCornerShape(topStart = 0.dp, topEnd = 0.dp, bottomEnd = radius, bottomStart = radius)
    private val middle = RoundedCornerShape(0.dp)

    /** The clip of a row at [edge]. */
    fun of(edge: GroupEdge): RoundedCornerShape =
        when (edge) {
            GroupEdge.Only -> only
            GroupEdge.First -> first
            GroupEdge.Last -> last
            GroupEdge.Middle -> middle
        }
}

/**
 * Draws the slice of the card border that belongs to a row at [edge]: the sides always, the top and its corners on the first row,
 * the bottom and its corners on the last, and a divider along the top of every row after the first. The path is built once per
 * size, never per frame.
 */
internal fun Modifier.groupBorder(
    edge: GroupEdge,
    radius: Dp,
    color: Color,
    width: Dp,
): Modifier =
    drawWithCache {
        val stroke = width.toPx()
        val half = stroke / 2f
        val outline = sidePath(size.width, size.height, half, radius.toPx(), GroupEdges.borderTop(edge), GroupEdges.borderBottom(edge))
        val divider = GroupEdges.dividerAbove(edge)
        val style = Stroke(width = stroke)
        val across = size.width
        onDrawWithContent {
            drawContent()
            drawPath(path = outline, color = color, style = style)
            if (divider) drawLine(color = color, start = Offset(0f, half), end = Offset(across, half), strokeWidth = stroke)
        }
    }

// The open outline of a row's slice of the card: its two sides, with arcs where the card turns the corner.
private fun sidePath(
    w: Float,
    h: Float,
    half: Float,
    r: Float,
    top: Boolean,
    bottom: Boolean,
): Path {
    val arc = 2 * (r - half)
    val path = Path()
    if (top) {
        path.moveTo(half, r)
        path.arcTo(Rect(half, half, half + arc, half + arc), 180f, 90f, false)
        path.lineTo(w - r, half)
        path.arcTo(Rect(w - half - arc, half, w - half, half + arc), 270f, 90f, false)
        path.lineTo(w - half, if (bottom) h - r else h)
    } else {
        path.moveTo(w - half, 0f)
        path.lineTo(w - half, if (bottom) h - r else h)
    }
    if (bottom) {
        path.arcTo(Rect(w - half - arc, h - half - arc, w - half, h - half), 0f, 90f, false)
        path.lineTo(r, h - half)
        path.arcTo(Rect(half, h - half - arc, half + arc, h - half), 90f, 90f, false)
        path.lineTo(half, if (top) r else 0f)
    } else {
        path.moveTo(half, h)
        path.lineTo(half, if (top) r else 0f)
    }
    return path
}
