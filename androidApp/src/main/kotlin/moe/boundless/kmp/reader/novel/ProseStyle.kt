package moe.boundless.kmp.reader.novel

import android.graphics.Typeface
import moe.boundless.core.model.reader.novel.ProseSlice
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/** How far a page view reaches past its text so glyphs that stick out of the line box are not cut, in dp. */
internal data class PageBleed(
    val horizontal: Double,
    val top: Double,
    val bottom: Double,
)

/** The bleed of pages and paragraphs. Only ever widens a view's bounds: the text itself is placed by the paginator's arithmetic. */
internal object Bleed {
    /** The reach to each side, for the italic or swash glyph that leans over a margin. */
    const val SIDE_DP: Double = 3.0

    /** The bleed of a page made of [slices]: the widest window any of its slices asks for. */
    fun of(slices: List<ProseSlice>): PageBleed {
        var top = 0.0
        var bottom = 0.0
        for (slice in slices) {
            top = max(top, -slice.clipTop)
            bottom = max(bottom, slice.clipBottom)
        }
        return PageBleed(SIDE_DP, top, bottom)
    }

    /** The bleed of a scrolling paragraph, from the face's own bounds against the box its lines are built from (in px). */
    fun ofFont(
        ascent: Float,
        top: Float,
        descent: Float,
        bottom: Float,
        density: Float,
    ): PageBleed = PageBleed(SIDE_DP, max(0f, ascent - top) / density.toDouble(), max(0f, bottom - descent) / density.toDouble())

    /** [dp] in whole pixels, rounded up so a view is never narrower than its bleed. */
    fun px(
        dp: Double,
        density: Float,
    ): Int = ceil(dp * density).toInt()
}

/**
 * What a page or paragraph view needs to set itself up, in pixels: the face, the layout spec, the colours, the width the text breaks
 * at and the paragraph gap. Everything that changes where a line breaks is in [spec] and [widthPx], the two the paginator measured.
 */
internal class ProseStyle(
    val typeface: Typeface,
    val spec: LayoutSpec,
    val ink: Int,
    val darkPage: Boolean,
    /** The width the text breaks at, the same the measurer was given. */
    val widthPx: Int,
    /** The gap between two paragraphs of a page, in px. */
    val paragraphGapPx: Int,
) {
    /** The same style in other colours. Nothing that moves a line changes. */
    fun recolored(
        ink: Int,
        darkPage: Boolean,
    ): ProseStyle = ProseStyle(typeface, spec, ink, darkPage, widthPx, paragraphGapPx)

    /** The extra descent that makes a paragraph gap exactly [paragraphGapPx] once the line spacing multiplier has scaled it. */
    val gapSpanPx: Int get() = spec.spacingSpanPx(paragraphGapPx)
}

/** Pure arithmetic of the gap between paragraphs inside one text view. */
internal fun LayoutSpec.spacingSpanPx(gapPx: Int): Int = (gapPx / lineSpacing.coerceAtLeast(MIN_MULTIPLIER)).roundToInt()

private const val MIN_MULTIPLIER = 0.1f
