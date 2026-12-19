package moe.boundless.kmp.ui.panel

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The numbers of the progressive blur at the edge of a scrolling page. The blur is a stack of [BANDS] strips from the edge inward:
 * each is a blurred copy of the page, faded out toward the far end of its strip, and the strips are shorter and blurrier the nearer
 * the edge, so the blur grows a little at a time and there is no line where it starts. Pure, so a test pins the curve.
 */
internal object EdgeBlurBands {
    const val BANDS = 5

    /** The blur radius at the edge at a strength of one, in dp. */
    val RADIUS: Dp = 10.dp

    /** How far in from the edge the blur reaches at a strength of one. */
    val REACH: Dp = 56.dp

    /** How far the reach grows with the strength: a strong blur reaches further as well as blurring more. */
    private const val REACH_GROWTH = 0.5f

    /** The blur radius of band [index] (0 is the longest and softest) at [strength], in dp. */
    fun radiusDp(
        index: Int,
        strength: Float,
    ): Float = RADIUS.value * strength * (index + 1) / BANDS

    /** How far band [index] runs in from the edge at [strength], in dp. The first is the whole reach, the last a fifth of it. */
    fun reachDp(
        index: Int,
        strength: Float,
    ): Float = REACH.value * (1f + (strength - 1f) * REACH_GROWTH).coerceAtLeast(0f) * (BANDS - index) / BANDS

    /** How much of the blurred copy shows at fraction [t] of a band, 0 at the edge and 1 at the far end: whole at the edge, none past. */
    fun shown(t: Float): Float {
        val c = t.coerceIn(0f, 1f)
        val eased = c * c * (3f - 2f * c)
        return 1f - eased
    }

    /** The stops of the fade of one band, as pairs of a place (0 to 1 from the edge) and how much of the blur shows there. */
    val stops: List<Pair<Float, Float>> = List(STEPS + 1) { (it / STEPS.toFloat()).let { at -> at to shown(at) } }

    /** Whether this device can blur a layer at all: before Android 12 a layer has no blur effect. */
    fun supported(sdk: Int = Build.VERSION.SDK_INT): Boolean = sdk >= Build.VERSION_CODES.S

    private const val STEPS = 6
}

/** How much of a blur is on at the top and bottom of a lazy list. Pure arithmetic on the layout, read while drawing. */
internal object EdgeStrength {
    /** A distance that stands for "much more than any ramp", for a list with rows beyond the viewport. */
    const val FAR = 100_000f

    /** The top blur: none at the top of the list, whole once the first row has left by [rampPx]. */
    fun top(
        firstIndex: Int,
        firstOffsetPx: Int,
        rampPx: Float,
    ): Float =
        if (firstIndex >
            0
        ) {
            1f
        } else if (rampPx <= 0f) {
            (if (firstOffsetPx > 0) 1f else 0f)
        } else {
            (firstOffsetPx / rampPx).coerceIn(0f, 1f)
        }

    /** The bottom blur: none when the end of the list is in view, whole when [hiddenPx] or more lies below. */
    fun bottom(
        hiddenPx: Float,
        rampPx: Float,
    ): Float = if (rampPx <= 0f) 0f else (hiddenPx / rampPx).coerceIn(0f, 1f)

    /** How much of the list lies below the viewport: [FAR] while rows lie past the last one shown, else what the last row overhangs. */
    fun hiddenBelow(
        lastIndex: Int?,
        lastBottomPx: Int,
        total: Int,
        viewportEndPx: Int,
    ): Float =
        when {
            lastIndex == null -> 0f
            lastIndex < total - 1 -> FAR
            else -> max(0, lastBottomPx - viewportEndPx).toFloat()
        }
}

/**
 * A progressive blur at the top and bottom edge of a scrolling page. The page is recorded once into a layer and drawn from it, whole
 * in the middle and again in each edge's bands, so the cost is the size of the bands. [topStrength] and [bottomStrength] (0 to 1) are
 * read while drawing, so a scroll frame redraws and never recomposes. [strength] (0 is off) scales the radius and the reach. Where
 * the device cannot blur a layer, or [strength] is 0, the page is drawn as it is.
 */
@Composable
internal fun Modifier.progressiveEdgeBlur(
    strength: Float,
    topReach: Boolean = true,
    bottomReach: Boolean = true,
    topStrength: () -> Float = { 1f },
    bottomStrength: () -> Float = { 1f },
): Modifier {
    if (strength <= 0f || !EdgeBlurBands.supported()) return this
    val context = LocalGraphicsContext.current
    val page = rememberGraphicsLayer()
    val top = remember(context) { List(EdgeBlurBands.BANDS) { context.createGraphicsLayer() } }
    val bottom = remember(context) { List(EdgeBlurBands.BANDS) { context.createGraphicsLayer() } }
    DisposableEffect(context) {
        onDispose {
            top.forEach(context::releaseGraphicsLayer)
            bottom.forEach(context::releaseGraphicsLayer)
        }
    }
    return drawWithContent {
        val content = this
        page.record { content.drawContent() }
        drawLayer(page)
        val reach = size.height / 2f
        val topShown = if (topReach) topStrength().coerceIn(0f, 1f) else 0f
        val bottomShown = if (bottomReach) bottomStrength().coerceIn(0f, 1f) else 0f
        for (index in 0 until EdgeBlurBands.BANDS) {
            val depth = min(reach, EdgeBlurBands.reachDp(index, strength).dp.toPx())
            val radius = EdgeBlurBands.radiusDp(index, strength).dp.toPx()
            if (depth < 1f || radius < 0.5f) continue
            if (topShown > 0f) drawBand(page, top[index], depth, radius, topShown, atTop = true)
            if (bottomShown > 0f) drawBand(page, bottom[index], depth, radius, bottomShown, atTop = false)
        }
    }
}

private fun DrawScope.drawBand(
    page: GraphicsLayer,
    band: GraphicsLayer,
    depth: Float,
    radius: Float,
    shown: Float,
    atTop: Boolean,
) {
    val height = max(1, depth.roundToInt())
    val width = max(1, size.width.roundToInt())
    val y = if (atTop) 0f else size.height - height
    band.compositingStrategy = CompositingStrategy.Offscreen
    band.renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
    band.alpha = shown
    band.record(size = IntSize(width, height)) {
        translate(top = -y) { drawLayer(page) }
        val stops = EdgeBlurBands.stops
        val brushStops =
            Array(stops.size) { i ->
                stops[i].first to
                    Color.Black.copy(alpha = if (atTop) stops[i].second else stops[stops.size - 1 - i].second)
            }
        drawRect(
            brush = Brush.verticalGradient(*brushStops, startY = 0f, endY = height.toFloat()),
            size = Size(size.width, size.height),
            blendMode = BlendMode.DstIn,
        )
    }
    translate(top = y) { drawLayer(band) }
}
