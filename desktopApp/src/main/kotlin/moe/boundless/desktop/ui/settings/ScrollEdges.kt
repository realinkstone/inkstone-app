package moe.boundless.desktop.ui.settings

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.boundless.desktop.ui.common.BlurEdge
import moe.boundless.desktop.ui.common.blurEdges
import moe.boundless.desktop.ui.common.rememberEdgeBlurKit
import moe.boundless.kmp.ui.panel.FadingEdges

/** The numbers of the soft edges a scrolling page ends in. Pure, so a test pins them. */
internal object ScrollEdges {
    /** How far the top of a page fades in once its content has moved under the header. */
    val TOP: Dp = 20.dp

    /** How far the foot of a page fades out while more of it lies below. */
    val BOTTOM: Dp = 28.dp

    /** A distance that stands for "much more than any fade", for a list with rows beyond the viewport. */
    const val FAR = 100_000f

    /** How much of a fade is on when [distancePx] of the content is hidden past the edge: none at the edge, whole at [rampPx]. */
    fun strength(
        distancePx: Float,
        rampPx: Float,
    ): Float = if (rampPx <= 0f) 0f else (distancePx / rampPx).coerceIn(0f, 1f)

    /** The content of a plain scroll hidden above the viewport. */
    fun above(state: ScrollState): Float = state.value.toFloat()

    /** The content of a plain scroll hidden below the viewport; none before the first layout, when the range is unknown. */
    fun below(state: ScrollState): Float = if (state.maxValue == Int.MAX_VALUE) 0f else (state.maxValue - state.value).toFloat()

    /** The content of a lazy list hidden above the viewport. */
    fun above(state: LazyListState): Float = if (state.firstVisibleItemIndex > 0) FAR else state.firstVisibleItemScrollOffset.toFloat()

    /** The content of a lazy list hidden below the viewport: what the last row overhangs, or [FAR] while rows lie past it. */
    fun below(state: LazyListState): Float {
        val info = state.layoutInfo
        val last = info.visibleItemsInfo.lastOrNull() ?: return 0f
        if (last.index < info.totalItemsCount - 1) return FAR
        return (last.offset + last.size - (info.viewportEndOffset - info.afterContentPadding)).toFloat().coerceAtLeast(0f)
    }

    /** The content of a lazy grid hidden above the viewport. */
    fun above(state: LazyGridState): Float = if (state.firstVisibleItemIndex > 0) FAR else state.firstVisibleItemScrollOffset.toFloat()

    /** The content of a lazy grid hidden below the viewport: what the last row overhangs, or [FAR] while rows lie past it. */
    fun below(state: LazyGridState): Float {
        val info = state.layoutInfo
        val last = info.visibleItemsInfo.lastOrNull() ?: return 0f
        if (last.index < info.totalItemsCount - 1) return FAR
        return (last.offset.y + last.size.height - (info.viewportEndOffset - info.afterContentPadding)).toFloat().coerceAtLeast(0f)
    }
}

/**
 * Fades the content of a plain scrolling column out under the header and out at the foot, only while there is more to see in that
 * direction, so it never ends in a hard line. The strength is read while drawing, so a scroll frame redraws and never recomposes, and
 * the offscreen layer is only asked for while a fade is on.
 *
 * Give this to the scrolling container itself and to nothing that holds a control which stays in place (a toolbar, a bar of buttons, a
 * field): the effect records and replays everything under it, so such a control would be blurred in the band. Keep those beside the
 * scrolling container, not inside it. A page never fades its content as a whole for the same reason.
 */
@Composable
internal fun Modifier.scrollEdgeFade(
    state: ScrollState,
    top: Dp = ScrollEdges.TOP,
    bottom: Dp = ScrollEdges.BOTTOM,
): Modifier = softEdges(top, bottom, { ScrollEdges.above(state) }, { ScrollEdges.below(state) })

/** [scrollEdgeFade] for a lazy list. */
@Composable
internal fun Modifier.listEdgeFade(
    state: LazyListState,
    top: Dp = ScrollEdges.TOP,
    bottom: Dp = ScrollEdges.BOTTOM,
): Modifier = softEdges(top, bottom, { ScrollEdges.above(state) }, { ScrollEdges.below(state) })

/** [scrollEdgeFade] for a lazy grid. */
@Composable
internal fun Modifier.gridEdgeFade(
    state: LazyGridState,
    top: Dp = ScrollEdges.TOP,
    bottom: Dp = ScrollEdges.BOTTOM,
): Modifier = softEdges(top, bottom, { ScrollEdges.above(state) }, { ScrollEdges.below(state) })

/** The soft edges as a progressive blur where the window has one, and as the painted fade where it does not. */
@Composable
private fun Modifier.softEdges(
    top: Dp,
    bottom: Dp,
    above: () -> Float,
    below: () -> Float,
): Modifier {
    val kit = rememberEdgeBlurKit(BlurEdge.scrolling(top.value), BlurEdge.scrolling(bottom.value))
    if (kit == null) return edgeFade(top, bottom, above, below)
    val topPx = with(LocalDensity.current) { top.toPx() }
    val bottomPx = with(LocalDensity.current) { bottom.toPx() }
    return blurEdges(
        kit,
        topStrength = { ScrollEdges.strength(above(), topPx) },
        bottomStrength = { ScrollEdges.strength(below(), bottomPx) },
    )
}

private fun Modifier.edgeFade(
    top: Dp,
    bottom: Dp,
    above: () -> Float,
    below: () -> Float,
): Modifier =
    this
        .graphicsLayer {
            val on = above() > 0f || below() > 0f
            compositingStrategy = if (on) CompositingStrategy.Offscreen else CompositingStrategy.Auto
        }.drawWithCache {
            val topPx = top.toPx()
            val bottomPx = bottom.toPx()
            val stops = FadingEdges.stops(1f)
            // One brush for each edge, built once for the size: the strength moves the ramp past the edge and allocates nothing.
            val topBrush =
                Brush.verticalGradient(
                    *Array(stops.size) { i -> stops[i].first to Color.Black.copy(alpha = stops[i].second) },
                    startY = 0f,
                    endY = topPx.coerceAtLeast(1f),
                )
            val bottomBrush =
                Brush.verticalGradient(
                    *Array(stops.size) { i -> stops[i].first to Color.Black.copy(alpha = stops[stops.size - 1 - i].second) },
                    startY = 0f,
                    endY = bottomPx.coerceAtLeast(1f),
                )
            onDrawWithContent {
                drawContent()
                val t = ScrollEdges.strength(above(), topPx)
                if (t > 0f) {
                    translate(top = -(1f - t) * topPx) {
                        drawRect(topBrush, size = Size(size.width, topPx), blendMode = BlendMode.DstIn)
                    }
                }
                val b = ScrollEdges.strength(below(), bottomPx)
                if (b > 0f) {
                    translate(top = size.height - bottomPx + (1f - b) * bottomPx) {
                        drawRect(bottomBrush, size = Size(size.width, bottomPx), blendMode = BlendMode.DstIn)
                    }
                }
            }
        }
