package moe.boundless.kmp.ui.panel

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min

/** The curve of the soft edges that content scrolls under. Pure, so a test pins it. */
internal object FadingEdges {
    /** How far a bar's color runs on past its bottom edge, so the bar never ends in a straight line. */
    val BAR_EXTENSION: Dp = 24.dp

    /** How far a list fades in from the edge it is cut at. */
    val LIST_FADE: Dp = 24.dp

    /** How far a page's scrolling content fades in from the bottom edge it is cut at, above the system gesture area. */
    val PAGE_FADE: Dp = 16.dp

    private const val STEPS = 8

    /** A smooth ramp from 0 to 1 with no kink at either end, so no line shows where a fade starts or stops. */
    fun ease(t: Float): Float {
        val c = t.coerceIn(0f, 1f)
        return c * c * (3f - 2f * c)
    }

    /** How much of the content shows at fraction [t] of a fade from hidden to shown, when [strength] of the effect is on. */
    fun shown(
        t: Float,
        strength: Float,
    ): Float = 1f - strength.coerceIn(0f, 1f) * (1f - ease(t))

    /** The stops of a fade from hidden to shown, as pairs of a place (0 to 1) and how much shows there. */
    fun stops(strength: Float): List<Pair<Float, Float>> {
        val places = List(STEPS + 1) { it / STEPS.toFloat() }
        return places.map { it to shown(it, strength) }
    }
}

/**
 * Fades the content of the box out toward its top edge, so a list that is cut there ends softly. Rows are hidden above
 * [clearUntil], shown fully from [opaqueFrom] down, and eased between. [strength] (0 to 1) is read while drawing and scales the
 * effect, so a hero that sits at the top at rest can be left whole until the list moves. It masks the content itself, so it works
 * over any ground: a flat page, a backdrop or an image.
 */
internal fun Modifier.fadingTopEdge(
    opaqueFrom: Dp,
    clearUntil: Dp = 0.dp,
    strength: () -> Float = { 1f },
): Modifier = fadingEdges(topOpaqueFrom = opaqueFrom, topClearUntil = clearUntil, topStrength = strength)

/**
 * [fadingTopEdge] and, with [bottomFade], the same fade at the bottom edge: the last [bottomFade] of the box eases out to nothing, so
 * rows that run on under a floating bar and the system gesture area end in a fade and not under the handle. One layer serves both.
 */
internal fun Modifier.fadingEdges(
    topOpaqueFrom: Dp = 0.dp,
    topClearUntil: Dp = 0.dp,
    topStrength: () -> Float = { 1f },
    bottomFade: Dp = 0.dp,
): Modifier =
    this
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val s = topStrength().coerceIn(0f, 1f)
            val to = min(size.height, topOpaqueFrom.toPx())
            val from = min(to, max(0f, topClearUntil.toPx()))
            if (s > 0f && to > 0f) {
                val stops = FadingEdges.stops(s)
                drawRect(
                    brush =
                        Brush.verticalGradient(
                            *Array(stops.size) { i -> stops[i].first to Color.Black.copy(alpha = stops[i].second) },
                            startY = from,
                            endY = max(to, from + 1f),
                        ),
                    size = Size(size.width, to),
                    blendMode = BlendMode.DstIn,
                )
            }
            val bottom = min(size.height, bottomFade.toPx())
            if (bottom > 0f) {
                val top = size.height - bottom
                val stops = FadingEdges.stops(1f)
                drawRect(
                    brush =
                        Brush.verticalGradient(
                            *Array(stops.size) { i -> stops[i].first to Color.Black.copy(alpha = stops[stops.size - 1 - i].second) },
                            startY = top,
                            endY = size.height,
                        ),
                    topLeft = Offset(0f, top),
                    size = Size(size.width, bottom),
                    blendMode = BlendMode.DstIn,
                )
            }
        }

/**
 * Paints [color] behind a bar and on past its bottom edge by [FadingEdges.BAR_EXTENSION], eased out to nothing, so the bar that
 * covers a list as it scrolls ends in a fade and not a straight line. [alpha] is read while drawing. The bar itself stays fully
 * covered down to [plateau] above its bottom edge, where its buttons sit.
 */
internal fun Modifier.fadingBarBackdrop(
    color: Color,
    plateau: Dp,
    alpha: () -> Float,
): Modifier =
    drawWithCache {
        val extension = FadingEdges.BAR_EXTENSION.toPx()
        val total = size.height + extension
        val hold = max(0f, size.height - plateau.toPx()) / total
        val stops = FadingEdges.stops(strength = 1f).map { (at, shown) -> (hold + (1f - hold) * at) to color.copy(alpha = 1f - shown) }
        val brush = Brush.verticalGradient(*(listOf(0f to color) + stops).toTypedArray(), startY = 0f, endY = total)
        onDrawBehind {
            val a = alpha().coerceIn(0f, 1f)
            if (a > 0f) drawRect(brush = brush, size = Size(size.width, total), alpha = a)
        }
    }
