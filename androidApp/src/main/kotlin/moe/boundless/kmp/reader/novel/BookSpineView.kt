package moe.boundless.kmp.reader.novel

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import moe.boundless.core.model.reader.SpineStyle
import moe.boundless.core.model.reader.SpineWidth
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** What the spine of a spread looks like: the setting, the page colour's tone and the gutter the columns leave, in dp. */
internal data class SpineLook(
    val style: SpineStyle,
    val width: SpineWidth,
    val pageEdges: Boolean,
    val tone: BookSpineTone,
    val rtl: Boolean,
    val gutter: Double,
    val outerMargin: Double,
)

/**
 * The centre of a two page spread, drawn once behind the columns (ported from `BookSpinePainter`). It fills the screen, takes no
 * touch, and paints inside the gutter around the centre and, with page edges, inside the outer margins. It is never repainted by a
 * scroll or a page turn, because a screen of the pager owns its own.
 */
internal class BookSpineView(
    context: Context,
) : View(context) {
    private val density = context.resources.displayMetrics.density
    private val paint = Paint()

    /** The look to draw, or null for none. */
    var look: SpineLook? = null
        set(value) {
            if (field == value) return
            field = value
            visibility = if (value == null || value.style == SpineStyle.Off) GONE else VISIBLE
            invalidate()
        }

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onDraw(canvas: Canvas) {
        val spine = look ?: return
        if (spine.style == SpineStyle.Off || width <= 0 || height <= 0) return
        canvas.save()
        canvas.scale(density, density)
        SpinePainter(canvas, paint, 1.0 / density).draw(spine, width / density.toDouble(), height / density.toDouble())
        canvas.restore()
    }
}

// The painter works in dp, the unit the Flutter painter used in logical pixels, so every number reads the same as in the original.
private class SpinePainter(
    private val canvas: Canvas,
    private val paint: Paint,
    private val pixel: Double,
) {
    fun draw(
        look: SpineLook,
        width: Double,
        height: Double,
    ) {
        val cx = width / 2
        val tone = look.tone
        if (look.style == SpineStyle.Soft) {
            val x = snap(cx)
            hairline(x, height, withAlpha(tone.shade, tone.shadeAlpha * SOFT_SHADE))
            hairline(x, height, withAlpha(tone.lift, tone.liftAlpha))
            return
        }
        val g = BookSpineTone.gutterOf(width, look.gutter)
        val half = min(BookSpineTone.halfExtent(g, look.width), cx)
        if (half > 0) crease(look, height, cx, half)
        if (look.pageEdges) edges(tone, width, height, look.outerMargin)
    }

    private fun crease(
        look: SpineLook,
        height: Double,
        cx: Double,
        half: Double,
    ) {
        val tone = look.tone
        // The page that lies under the turning leaf takes the heavier shade.
        val under = if (look.rtl) 1.0 else -1.0
        val core = kotlin.math.max(4.0, half * 0.28)
        // A black page keeps a dark core between its lit slopes.
        val glow = 1 - 0.75 * tone.relief
        for (dir in doubleArrayOf(-1.0, 1.0)) {
            val strength = if (dir == under) 1.0 else 0.82
            fade(cx, dir, half, tone.shade, tone.shadeAlpha * 0.6 * strength, 1.7, height)
            fade(cx, dir, core, tone.shade, tone.shadeAlpha * 0.4 * strength, 2.6, height)
            fade(cx, dir, half, tone.lift, tone.liftAlpha * 0.5 * glow, 1.7, height)
            if (tone.relief > 0) {
                slope(cx, dir, half, tone.lift, tone.relief * SLOPE_ALPHA * (if (dir == under) 0.8 else 1.0), height)
            }
        }
        val x = snap(cx)
        hairline(x, height, withAlpha(tone.shade, tone.shadeAlpha * 0.3))
        hairline(x, height, withAlpha(tone.lift, tone.liftAlpha))
        val light = 0.22 * min(1.0, tone.shadeAlpha / 0.3)
        hairline(x + pixel, height, withAlpha(tone.lift, light + tone.liftAlpha * 0.6))
    }

    private fun edges(
        tone: BookSpineTone,
        width: Double,
        height: Double,
        margin: Double,
    ) {
        val extent = min(16.0, margin * 0.55)
        if (extent <= 0) return
        // A dark page shows its edges less, so they are drawn stronger.
        val boost = 1 + 0.5 * tone.relief
        for ((color, peak) in listOf(tone.shade to tone.shadeAlpha, tone.lift to tone.liftAlpha)) {
            for (left in booleanArrayOf(true, false)) {
                val edge = if (left) 0.0 else width
                val dir = if (left) 1.0 else -1.0
                fade(edge, dir, extent, color, min(1.0, peak * 0.7 * boost), 2.0, height)
                for (i in 0 until 4) {
                    val inset = i * 5.0
                    val x = snap(edge + dir * (3 + i * 2.5))
                    hairline(x, height - inset, withAlpha(color, min(1.0, peak * (0.9 - i * 0.2) * boost)), top = inset)
                }
            }
        }
    }

    private fun gradient(
        from: Double,
        dir: Double,
        extent: Double,
        color: Int,
        height: Double,
        steps: Int,
        alphaAt: (Double) -> Double,
    ) {
        val colors = IntArray(steps + 1) { withAlpha(color, alphaAt(it.toDouble() / steps)) }
        val stops = FloatArray(steps + 1) { it.toFloat() / steps }
        val to = from + dir * extent
        paint.shader = LinearGradient(from.toFloat(), 0f, to.toFloat(), 0f, colors, stops, Shader.TileMode.CLAMP)
        canvas.drawRect(min(from, to).toFloat(), 0f, kotlin.math.max(from, to).toFloat(), height.toFloat(), paint)
        paint.shader = null
    }

    private fun fade(
        from: Double,
        dir: Double,
        extent: Double,
        color: Int,
        alpha: Double,
        power: Double,
        height: Double,
    ) {
        if (alpha <= 0 || extent <= 0) return
        gradient(from, dir, extent, color, height, STEPS) { u -> alpha * (1 - u).pow(power) }
    }

    // A lit slope: nothing at the centre, its peak 40 percent of the way out, then gone at the end, with no edge anywhere.
    private fun slope(
        from: Double,
        dir: Double,
        extent: Double,
        color: Int,
        alpha: Double,
        height: Double,
    ) {
        if (alpha <= 0 || extent <= 0) return
        gradient(from, dir, extent, color, height, SLOPE_STEPS) { u -> alpha * smooth(0.05, 0.4, u) * (1 - smooth(0.4, 1.0, u)).pow(1.7) }
    }

    private fun snap(x: Double): Double = (floor(x / pixel) + 0.5) * pixel

    private fun hairline(
        x: Double,
        bottom: Double,
        argb: Int,
        top: Double = 0.0,
    ) {
        if ((argb ushr ALPHA_SHIFT) == 0 || bottom <= top) return
        paint.color = argb
        canvas.drawRect((x - pixel / 2).toFloat(), top.toFloat(), (x + pixel / 2).toFloat(), bottom.toFloat(), paint)
    }

    private fun smooth(
        a: Double,
        b: Double,
        x: Double,
    ): Double {
        val t = ((x - a) / (b - a)).coerceIn(0.0, 1.0)
        return t * t * (3 - 2 * t)
    }

    private fun withAlpha(
        argb: Int,
        alpha: Double,
    ): Int = ((alpha.coerceIn(0.0, 1.0) * BYTE).roundToInt() shl ALPHA_SHIFT) or (argb and RGB_MASK)

    private companion object {
        const val STEPS = 10
        const val SLOPE_STEPS = 20
        const val SLOPE_ALPHA = 0.08
        const val SOFT_SHADE = 0.34
        const val BYTE = 255
        const val ALPHA_SHIFT = 24
        const val RGB_MASK = 0x00FFFFFF
    }
}
