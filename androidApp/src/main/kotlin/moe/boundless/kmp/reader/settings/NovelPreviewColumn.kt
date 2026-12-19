package moe.boundless.kmp.reader.settings

import android.content.Context
import android.util.TypedValue
import android.view.ViewGroup
import android.widget.LinearLayout
import moe.boundless.kmp.reader.novel.Bleed
import moe.boundless.kmp.reader.novel.DecorationSet
import moe.boundless.kmp.reader.novel.LayoutSpec
import moe.boundless.kmp.reader.novel.NovelFontFaces
import moe.boundless.kmp.reader.novel.NovelLayouts
import moe.boundless.kmp.reader.novel.ProsePageHost
import moe.boundless.kmp.reader.novel.ProsePageView
import moe.boundless.kmp.reader.novel.ProseStyle
import moe.boundless.kmp.reader.novel.SelectionAction
import moe.boundless.kmp.reader.novel.SliceText
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The sample of the novel preview, built from the reader's own paragraph views: the same face, size in px from sp, line spacing,
 * justification, bleed and paragraph gap, in a column of the width the reader gives its text. A line breaks in the preview where the
 * reader breaks it, because it is the same view with the same spec, not a second drawing of it.
 */
internal class NovelPreviewColumn(
    context: Context,
) : LinearLayout(context) {
    private val host =
        object : ProsePageHost {
            override fun selectionChanged(
                paragraph: Int,
                start: Int,
                end: Int,
            ) = Unit

            override fun selectionAction(
                action: SelectionAction,
                paragraph: Int,
                start: Int,
                end: Int,
                text: String,
            ) = Unit
        }

    init {
        orientation = VERTICAL
    }

    /** Lays the sample out for [style] in a card [widthDp] wide. */
    fun show(
        style: NovelPreviewStyle,
        widthDp: Double,
    ) {
        removeAllViews()
        val metrics = resources.displayMetrics
        val density = metrics.density
        val textPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, style.points.toFloat(), metrics)
        val spec = LayoutSpec(max(1f, textPx), style.lineSpacing.toFloat(), style.justify)
        val typeface = NovelFontFaces.typeface(context, style.font)
        val paint = NovelLayouts.measuringPaint(typeface, spec).fontMetrics
        val bleed = Bleed.ofFont(paint.ascent, paint.top, paint.descent, paint.bottom, density)
        val bleedX = Bleed.px(bleed.horizontal, density)
        val bleedTop = Bleed.px(bleed.top, density)
        val bleedBottom = Bleed.px(bleed.bottom, density)
        val sidePx = (style.side(widthDp) * density).roundToInt()
        val gapPx = (style.paragraphSpacing * density).roundToInt()
        val textWidthPx = ((widthDp * density).roundToInt() - 2 * sidePx).coerceAtLeast(1)
        val page = style.page
        val prose = ProseStyle(typeface, spec, page.foreground, page.isDark, textWidthPx, gapPx)
        style.paragraphs.forEachIndexed { index, _ ->
            val paragraph = ProsePageView(context, host)
            val params = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            // The bleed widens the view and the margins take it back, so the text keeps the column it was measured for.
            val above = if (index == 0) 0 else gapPx
            params.setMargins(sidePx - bleedX, above - bleedTop, sidePx - bleedX, -bleedBottom)
            paragraph.layoutParams = params
            paragraph.bind(SliceText.whole(style.paragraphs, index), prose, bleed, DecorationSet.None, false)
            addView(paragraph)
        }
    }
}
