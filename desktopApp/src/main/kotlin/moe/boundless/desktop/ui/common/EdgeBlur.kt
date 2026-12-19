package moe.boundless.desktop.ui.common

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.skiaCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import moe.boundless.desktop.ui.shell.LocalReduceMotion
import moe.boundless.kmp.ui.panel.fadingEdges
import org.jetbrains.skia.BlendMode
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.ImageFilter
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * One edge of a progressive blur. Distances run from the edge into the content, in dp. The content is gone nearer than [clearDp] and
 * whole from [fadeDp] on when [fade] is set (the soft end of scrolling content), and the blur reaches [spanDp] into the content,
 * strongest at the edge ([sigmaDp] there) and none at the far end. A blur with no fade keeps the content under a bar in view.
 */
internal data class BlurEdge(
    val spanDp: Float,
    val fadeDp: Float,
    val clearDp: Float = 0f,
    val fade: Boolean = true,
    val sigmaDp: Float = EdgeBlurSpec.SIGMA_DP,
) {
    companion object {
        /**
         * The edge of scrolling content that fades over [fadeDp] and is blurred a little further in. With a [reachDp] of nothing the
         * blur ends where the fade ends, for content that holds still just past the fade (a pinned header): it is never blurred.
         */
        fun scrolling(
            fadeDp: Float,
            clearDp: Float = 0f,
            reachDp: Float = EdgeBlurSpec.REACH_DP,
            strength: Float = 1f,
        ): BlurEdge =
            BlurEdge(
                spanDp = EdgeBlurSpec.spanFor(fadeDp, reachDp * strength),
                fadeDp = fadeDp,
                clearDp = clearDp,
                sigmaDp = EdgeBlurSpec.SIGMA_DP * strength,
            )

        /** The edge under a bar: blurred over [spanDp], never faded away. */
        fun backdrop(
            spanDp: Float,
            sigmaDp: Float = EdgeBlurSpec.SIGMA_DP,
        ): BlurEdge = BlurEdge(spanDp = spanDp, fadeDp = 0f, fade = false, sigmaDp = sigmaDp)
    }
}

/**
 * The numbers of the progressive blur. Pure, so a test pins them, and the shader below computes the same functions per pixel. At a
 * distance `d` from the edge the blur [position] runs from `blurs` at the edge to 0 at the far end of the band, and the content is the
 * mix of the sharp copy and the blurred copies that position lies between ([weights]).
 */
internal object EdgeBlurSpec {
    /** The blur radius at the edge, in dp. A radius this size softens a cover into a haze while a line of text stays a smudge. */
    const val SIGMA_DP = 11f

    /** How fast the radius grows toward the edge: the copies are spread so the radius grows faster near the edge than far from it. */
    const val CURVE = 1.5f

    /** How far the blur reaches past the end of the fade, in dp. */
    const val REACH_DP = 32f

    /** The smallest and the largest band, in dp. */
    const val MIN_SPAN_DP = 48f
    const val MAX_SPAN_DP = 96f

    /** Strengths below this draw the plain content: nothing of the effect can be seen. */
    const val MIN_STRENGTH = 0.004f

    /**
     * The band for a fade of [fadeDp]: the fade, the reach past it, kept between the smallest and the largest band. With no reach the
     * band is the fade itself, so nothing past the fade is blurred.
     */
    fun spanFor(
        fadeDp: Float,
        reachDp: Float = REACH_DP,
    ): Float = if (reachDp <= 0f) fadeDp.coerceAtLeast(1f) else (fadeDp + reachDp).coerceIn(MIN_SPAN_DP, MAX_SPAN_DP)

    /** The radii of the [blurs] blurred copies, in px: the last is [sigmaPx], the others grow along [CURVE]. */
    fun sigmas(
        blurs: Int,
        sigmaPx: Float,
    ): FloatArray = FloatArray(blurs) { k -> sigmaPx * ((k + 1f) / blurs).pow(CURVE) }

    /** Where in the band a pixel at [distance] from the edge lies, from 0 (the far end, sharp) to [blurs] (at the clear distance). */
    fun position(
        distance: Float,
        clear: Float,
        span: Float,
        blurs: Int,
    ): Float = (1f - (distance - clear) / max(span - clear, 1f)).coerceIn(0f, 1f) * blurs

    /** How much each copy counts at [position]: the sharp copy first, then the blurred ones. The weights add up to 1. */
    fun weights(
        position: Float,
        blurs: Int,
    ): FloatArray = FloatArray(blurs + 1) { k -> max(0f, 1f - abs(position - k)) }

    /** How much of the content shows at [distance] when the edge fades: nothing up to [clear], all of it from [fadeTo], eased between. */
    fun alpha(
        distance: Float,
        clear: Float,
        fadeTo: Float,
    ): Float {
        val t = ((distance - clear) / max(fadeTo - clear, 1f)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}

/**
 * The shader that mixes the copies. One runtime effect per number of blurred copies; the edge, the band and the fade are uniforms,
 * so the same compiled program serves every edge. Coordinates are local to the canvas at the moment the layer is saved, so a page
 * that is moved or animated needs no new shader, and the bottom edge draws with the canvas turned so its edge is at 0 and the
 * content lies at negative y (`dir` is -1 there).
 */
internal object EdgeBlurShader {
    fun source(blurs: Int): String =
        buildString {
            for (k in 0..blurs) appendLine("uniform shader c$k;")
            appendLine("uniform float dir;")
            appendLine("uniform float clearTo;")
            appendLine("uniform float fadeTo;")
            appendLine("uniform float span;")
            appendLine("uniform float fade;")
            appendLine("half4 main(float2 p) {")
            appendLine("    float d = p.y * dir;")
            appendLine("    float w = clamp(1.0 - (d - clearTo) / max(span - clearTo, 1.0), 0.0, 1.0);")
            appendLine("    float x = w * $blurs.0;")
            appendLine("    half4 c = half4(0.0);")
            for (k in 0..blurs) appendLine("    c += c$k.eval(p) * half(max(0.0, 1.0 - abs(x - $k.0)));")
            appendLine("    float a = fade > 0.5 ? smoothstep(clearTo, max(fadeTo, clearTo + 1.0), d) : 1.0;")
            appendLine("    return c * half(a);")
            appendLine("}")
        }
}

/** The compiled shaders, built once, and whether this machine can build them at all. */
internal object EdgeBlurEngine {
    private val effects = ConcurrentHashMap<Int, RuntimeEffect>()

    fun effect(blurs: Int): RuntimeEffect = effects.getOrPut(blurs) { RuntimeEffect.makeForShader(EdgeBlurShader.source(blurs)) }

    private val works: Boolean by lazy {
        runCatching {
            effect(EdgeBlurModes.FULL)
            effect(EdgeBlurModes.LIGHT)
        }.isSuccess
    }

    /** False when the shader does not compile here: the soft edges are then the painted fade. */
    fun available(): Boolean = works
}

/**
 * What one scrolling area needs to draw its edges as a progressive blur, built for a number of blurred copies, a density and the
 * edges: the filters (the blurred copies and the shader that mixes them, one for each edge) and the paints. They are made once and
 * only a paint's strength changes from frame to frame, so a frame allocates nothing native. The filters are closed when the area leaves
 * the composition.
 */
internal class EdgeBlurKit private constructor(
    private val density: Float,
    private val top: BlurEdge?,
    private val bottom: BlurEdge?,
    private val topFilter: ImageFilter?,
    private val bottomFilter: ImageFilter?,
    private val owned: List<AutoCloseable>,
) : RememberObserver {
    private val sharp = Paint()
    private val topPaint = topFilter?.let { filterPaint(it, BlendMode.PLUS) }
    private val topDirect = topFilter?.let { filterPaint(it, BlendMode.SRC_OVER) }
    private val bottomPaint = bottomFilter?.let { filterPaint(it, BlendMode.PLUS) }
    private val bottomDirect = bottomFilter?.let { filterPaint(it, BlendMode.SRC_OVER) }

    private var sizeW = -1f
    private var sizeH = -1f
    private var topBand = Rect.makeLTRB(0f, 0f, 0f, 0f)
    private var bottomBand = Rect.makeLTRB(0f, 0f, 0f, 0f)
    private var whole = Rect.makeLTRB(0f, 0f, 0f, 0f)
    private var turned = Rect.makeLTRB(0f, 0f, 0f, 0f)

    private fun filterPaint(
        filter: ImageFilter,
        blend: BlendMode,
    ): Paint =
        Paint().also {
            it.imageFilter = filter
            it.blendMode = blend
        }

    /** The depth of the band of [edge] in px, never more than half of [extent]. */
    private fun bandPx(
        edge: BlurEdge?,
        extent: Float,
    ): Int = if (edge == null) 0 else min(ceil(edge.spanDp * density), extent / 2f).toInt()

    private fun fit(
        w: Float,
        h: Float,
        topPx: Int,
        bottomPx: Int,
    ) {
        if (w == sizeW && h == sizeH && topBand.bottom == topPx.toFloat() && bottomBand.top == h - bottomPx) return
        sizeW = w
        sizeH = h
        topBand = Rect.makeLTRB(0f, 0f, w, topPx.toFloat())
        bottomBand = Rect.makeLTRB(0f, h - bottomPx, w, h)
        whole = Rect.makeLTRB(0f, 0f, w, h)
        turned = Rect.makeLTRB(0f, -h, w, 0f)
    }

    /**
     * Draws the content of [scope] into [layer] and then onto the scope: the middle as it is, and each edge whose strength is above
     * nothing as the mix of the sharp content and the blurred copies, in a layer of its own that the band clips. The strength moves the
     * mix, so the edge grows out of the sharp content as the scrolling begins. With neither edge on, the content is drawn directly.
     */
    fun draw(
        scope: ContentDrawScope,
        layer: GraphicsLayer,
        topStrength: Float,
        bottomStrength: Float,
        guard: BlurGuard?,
    ) {
        val topOn = top != null && topStrength > EdgeBlurSpec.MIN_STRENGTH
        val bottomOn = bottom != null && bottomStrength > EdgeBlurSpec.MIN_STRENGTH
        if (!topOn && !bottomOn) {
            scope.drawContent()
            return
        }
        val w = scope.size.width
        val h = scope.size.height
        if (w < 1f || h < 1f) return
        val topPx = if (topOn) bandPx(top, h) else 0
        val bottomPx = if (bottomOn) bandPx(bottom, h) else 0
        fit(w, h, topPx, bottomPx)
        val recording = System.nanoTime()
        with(scope) { layer.record(IntSize(w.roundToInt(), h.roundToInt())) { scope.drawContent() } }
        EdgeBlurStats.addRecord(System.nanoTime() - recording)
        val started = System.nanoTime()
        with(scope) {
            clipRect(0f, topPx.toFloat(), w, h - bottomPx) { drawLayer(layer) }
            if (topOn) edge(layer, topPaint, topDirect, topBand, topStrength.coerceAtMost(1f), turnedAt = null)
            if (bottomOn) edge(layer, bottomPaint, bottomDirect, bottomBand, bottomStrength.coerceAtMost(1f), turnedAt = h)
        }
        val spent = System.nanoTime() - started
        EdgeBlurStats.add(spent)
        guard?.record(spent)
    }

    /**
     * One edge: in a layer that starts clear, the sharp content at the share the strength leaves it and the blurred mix at the
     * strength, added to it. With the strength at 1 the sharp content is gone, and with the strength at 0 the mix is. The blurred
     * mix is made from the whole content, so the blur at the band's inner end sees the content beyond it. A bottom edge draws with the
     * canvas moved to the bottom edge, where the shader expects it.
     */
    private fun DrawScope.edge(
        layer: GraphicsLayer,
        added: Paint?,
        direct: Paint?,
        band: Rect,
        strength: Float,
        turnedAt: Float?,
    ) {
        if (added == null || direct == null) return
        val canvas = drawContext.canvas.skiaCanvas
        clipRect(band.left, band.top, band.right, band.bottom) {
            if (strength >= WHOLE) {
                // The edge is all blur: the mix goes straight onto the page, with no layer to add it to.
                blurred(canvas, layer, direct, turnedAt)
            } else {
                canvas.saveLayer(band, null)
                try {
                    sharp.setAlphaf(1f - strength)
                    canvas.saveLayer(band, sharp)
                    drawLayer(layer)
                    canvas.restore()
                    added.setAlphaf(strength)
                    blurred(canvas, layer, added, turnedAt)
                } finally {
                    canvas.restore()
                }
            }
        }
    }

    /** The content of [layer] through the filter of [paint], in a layer of its own. */
    private fun DrawScope.blurred(
        canvas: Canvas,
        layer: GraphicsLayer,
        paint: Paint,
        turnedAt: Float?,
    ) {
        if (turnedAt == null) {
            canvas.saveLayer(whole, paint)
            drawLayer(layer)
            canvas.restore()
        } else {
            translate(0f, turnedAt) {
                canvas.saveLayer(turned, paint)
                translate(0f, -turnedAt) { drawLayer(layer) }
                canvas.restore()
            }
        }
    }

    override fun onRemembered() = Unit

    override fun onForgotten() = close()

    override fun onAbandoned() = close()

    private fun close() {
        sharp.close()
        topPaint?.close()
        topDirect?.close()
        bottomPaint?.close()
        bottomDirect?.close()
        owned.forEach { runCatching { it.close() } }
    }

    companion object {
        /** The kit for these edges, or null when the shader cannot be built (the caller then draws the painted fade). */
        fun create(
            blurs: Int,
            density: Float,
            top: BlurEdge?,
            bottom: BlurEdge?,
        ): EdgeBlurKit? =
            runCatching {
                val owned = ArrayList<AutoCloseable>()
                val sigma = max(top?.sigmaDp ?: 0f, bottom?.sigmaDp ?: 0f) * density
                val copies: List<ImageFilter?> =
                    listOf<ImageFilter?>(null) +
                        EdgeBlurSpec.sigmas(blurs, sigma).map { s ->
                            ImageFilter.makeBlur(s, s, FilterTileMode.CLAMP).also { owned += it }
                        }
                val names = Array(blurs + 1) { "c$it" }
                val inputs = copies.toTypedArray()

                fun mix(
                    edge: BlurEdge?,
                    dir: Float,
                ): ImageFilter? {
                    if (edge == null) return null
                    val builder = RuntimeShaderBuilder(EdgeBlurEngine.effect(blurs)).also { owned += it }
                    builder.uniform("dir", dir)
                    builder.uniform("clearTo", edge.clearDp * density)
                    builder.uniform("fadeTo", edge.fadeDp * density)
                    builder.uniform("span", edge.spanDp * density)
                    builder.uniform("fade", if (edge.fade) 1f else 0f)
                    return ImageFilter.makeRuntimeShader(builder, names, inputs).also { owned += it }
                }
                EdgeBlurKit(density, top, bottom, mix(top, 1f), mix(bottom, -1f), owned)
            }.getOrNull()
    }
}

/**
 * The kit for these edges when the soft edges are a progressive blur in this window, or null when they are the painted fade: the
 * person chose it, Reduce Motion or Reduce Visual Effects is on, the processor draws, the shader cannot be built, or the guard found
 * the blur slow on this machine.
 */
@Composable
internal fun rememberEdgeBlurKit(
    top: BlurEdge?,
    bottom: BlurEdge?,
): EdgeBlurKit? {
    val blurs = LocalEdgeBlur.current.blurs(LocalReduceMotion.current)
    val density = LocalDensity.current.density
    if (blurs <= 0) return null
    return remember(blurs, density, top, bottom) { EdgeBlurKit.create(blurs, density, top, bottom) }
}

/**
 * Draws the content with its edges as the progressive blur of [kit]. The strengths (0 to 1) are read while drawing, so a scroll frame
 * redraws and never recomposes. The content is recorded once into a layer and drawn from it: in the middle as it is, and again in each
 * edge's band, clipped to it, so the work of the blur is the size of the bands and not of the window.
 */
@Composable
internal fun Modifier.blurEdges(
    kit: EdgeBlurKit,
    topStrength: () -> Float = { 0f },
    bottomStrength: () -> Float = { 0f },
): Modifier {
    val layer = rememberGraphicsLayer()
    val guard = LocalEdgeBlur.current.guard
    return this
        .graphicsLayer { }
        .drawWithContent { kit.draw(this, layer, topStrength(), bottomStrength(), guard) }
}

/**
 * [fadingEdges] as a progressive blur: the same arguments, the same strengths and the same distances, so a list that ended in a
 * painted fade now dissolves into a blur that grows toward its edge. Where the soft edges are the painted fade (see
 * [rememberEdgeBlurKit]) this is [fadingEdges] itself. [bottomStrength] lets a list ease the bottom blur out as its end comes near, where the
 * painted fade is always whole (the list pads its end for that). A [topReach] of nothing keeps the blur from reaching past the top
 * fade, for a list with something pinned just under that fade.
 */
@Composable
internal fun Modifier.progressiveFadingEdges(
    topOpaqueFrom: Dp = 0.dp,
    topClearUntil: Dp = 0.dp,
    topStrength: () -> Float = { 1f },
    bottomFade: Dp = 0.dp,
    bottomStrength: () -> Float = { 1f },
    topReach: Dp = EdgeBlurSpec.REACH_DP.dp,
    strength: Float = 1f,
): Modifier {
    val topEdge =
        if (topOpaqueFrom > 0.dp) BlurEdge.scrolling(topOpaqueFrom.value, topClearUntil.value, topReach.value, strength) else null
    val bottomEdge = if (bottomFade > 0.dp) BlurEdge.scrolling(bottomFade.value, strength = strength) else null
    // A strength of nothing is the painted fade, which a person can choose for one page as for the whole window.
    val kit = if (strength > 0f) rememberEdgeBlurKit(topEdge, bottomEdge) else null
    return if (kit != null) {
        blurEdges(kit, topStrength = topStrength, bottomStrength = bottomStrength)
    } else {
        fadingEdges(topOpaqueFrom, topClearUntil, topStrength, bottomFade)
    }
}

/**
 * How much content lies hidden past the bottom edge of a lazy list or grid, so the bottom blur can grow as the end moves away and be
 * gone at the end itself, where the last row is to be read whole. Pure arithmetic on the layout, read while drawing.
 */
internal object EdgeReach {
    /** A distance that stands for "much more than any fade", for a list with rows beyond the viewport. */
    const val FAR = 100_000f

    /** The content of a lazy list hidden below the viewport: what the last row overhangs, or [FAR] while rows lie past it. */
    fun below(state: LazyListState): Float {
        val info = state.layoutInfo
        val last = info.visibleItemsInfo.lastOrNull() ?: return 0f
        if (last.index < info.totalItemsCount - 1) return FAR
        return (last.offset + last.size - (info.viewportEndOffset - info.afterContentPadding)).toFloat().coerceAtLeast(0f)
    }

    /** [below] for a lazy grid. */
    fun below(state: LazyGridState): Float {
        val info = state.layoutInfo
        val last = info.visibleItemsInfo.lastOrNull() ?: return 0f
        if (last.index < info.totalItemsCount - 1) return FAR
        return (last.offset.y + last.size.height - (info.viewportEndOffset - info.afterContentPadding)).toFloat().coerceAtLeast(0f)
    }

    /** How much of the bottom blur is on when [hiddenPx] of the content lies past the edge: none at the end, whole at [rampPx]. */
    fun strength(
        hiddenPx: Float,
        rampPx: Float,
    ): Float = if (rampPx <= 0f) 0f else (hiddenPx / rampPx).coerceIn(0f, 1f)
}

/** What the draw of the bands cost, kept only while `BOUNDLESS_PERF` is set, for the numbers the wheel probe writes. */
internal object EdgeBlurStats {
    private val on = !System.getenv("BOUNDLESS_PERF").isNullOrBlank()
    private val ring = LongArray(CAPACITY)
    private var count = 0

    private var recSum = 0L
    private var recCount = 0

    fun addRecord(nanos: Long) {
        if (!on) return
        recSum += nanos
        recCount++
    }

    fun add(nanos: Long) {
        if (!on) return
        ring[count++ % CAPACITY] = nanos
    }

    /** One short line about the frames since the last call, or null when there were none. */
    fun takeSummary(): String? {
        if (!on || count == 0) return null
        val n = min(count, CAPACITY)
        val sorted = ring.copyOf(n).also { it.sort() }
        val mean = sorted.average() / NANOS_PER_MILLI
        val p95 = sorted[((n - 1) * P95).toInt()] / NANOS_PER_MILLI
        val record = if (recCount > 0) recSum / recCount / NANOS_PER_MILLI else 0.0
        recSum = 0L
        recCount = 0
        count = 0
        return "band n=$n rec=${"%.2f".format(
            record,
        )}ms avg=${"%.2f".format(mean)}ms p95=${"%.2f".format(p95)}ms max=${"%.2f".format(sorted.last() / NANOS_PER_MILLI)}ms"
    }

    private const val CAPACITY = 2048
    private const val P95 = 0.95
    private const val NANOS_PER_MILLI = 1_000_000.0
}

/** From this strength on an edge is all blur and needs no sharp part to mix with. */
private const val WHOLE = 0.999f
