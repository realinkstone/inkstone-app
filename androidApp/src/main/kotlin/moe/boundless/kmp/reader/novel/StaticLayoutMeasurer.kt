package moe.boundless.kmp.reader.novel

import android.text.TextPaint
import moe.boundless.core.model.reader.novel.LineMetric
import moe.boundless.core.model.reader.novel.ParagraphMeasurer
import kotlin.math.roundToInt

/**
 * The shared `ParagraphMeasurer` on Android (ADR 0017): each paragraph is laid out as a [android.text.StaticLayout] built by
 * [NovelLayouts.build] from the same [LayoutSpec] the page views use, and its lines become `LineMetric` values in dp. The answer for a
 * paragraph and a width is kept, so a rotation back to a known width, a resume and a mark placement repeat no layout. The cache holds
 * the last [MAX_WIDTHS] widths. Called from the pagination thread; the lock only matters if a second caller ever shares it.
 */
internal class StaticLayoutMeasurer(
    private val paint: TextPaint,
    private val spec: LayoutSpec,
    private val density: Float,
) : ParagraphMeasurer {
    private val cache =
        object : LinkedHashMap<Int, HashMap<String, List<LineMetric>>>(MAX_WIDTHS + 1, 1f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, HashMap<String, List<LineMetric>>>?): Boolean =
                size > MAX_WIDTHS
        }

    // How far glyphs reach past the line box: a font's extreme bounds against the ascent and descent the line is built from.
    private val bleedAbove: Double
    private val bleedBelow: Double

    init {
        val metrics = paint.fontMetrics
        bleedAbove = ((metrics.ascent - metrics.top).coerceAtLeast(0f) / density).toDouble()
        bleedBelow = ((metrics.bottom - metrics.descent).coerceAtLeast(0f) / density).toDouble()
    }

    @Synchronized
    override fun lines(
        text: String,
        width: Double,
    ): List<LineMetric> {
        if (text.isEmpty()) return emptyList()
        val px = pixels(width, density)
        val byText = cache.getOrPut(px) { HashMap() }
        return byText.getOrPut(text) { measure(text, px) }
    }

    private fun measure(
        text: String,
        widthPx: Int,
    ): List<LineMetric> {
        val layout = NovelLayouts.build(text, paint, widthPx, spec)
        val out = ArrayList<LineMetric>(layout.lineCount)
        for (i in 0 until layout.lineCount) {
            val height = (layout.getLineBottom(i) - layout.getLineTop(i)) / density.toDouble()
            out.add(LineMetric(layout.getLineStart(i), layout.getLineEnd(i), height, bleedAbove, bleedBelow))
        }
        return out
    }

    /** The widths and measures of the module. */
    companion object {
        /** The widths whose answers are kept: a portrait and a landscape one, and a spread. */
        const val MAX_WIDTHS: Int = 4

        /** The width in pixels the paginator's [width] in dp stands for, at least 1. */
        fun pixels(
            width: Double,
            density: Float,
        ): Int = (width * density).roundToInt().coerceAtLeast(1)
    }
}
