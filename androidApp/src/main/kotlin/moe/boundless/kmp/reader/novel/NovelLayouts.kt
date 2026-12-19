package moe.boundless.kmp.reader.novel

import android.annotation.SuppressLint
import android.graphics.Typeface
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.util.TypedValue
import android.view.View
import android.widget.TextView

/**
 * The one place a novel's text engine is configured. The measurer builds its `StaticLayout` with [build] and a page or paragraph
 * view is set up with [apply], both from the same [LayoutSpec], so a page breaks its lines where the paginator measured (ADR 0017).
 */
internal object NovelLayouts {
    /** A paint for the measuring thread: its own copy, so a view drawing on the main thread never shares it. */
    fun measuringPaint(
        typeface: Typeface,
        spec: LayoutSpec,
    ): TextPaint =
        TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            textSize = spec.textSizePx
        }

    /** The layout of [text] [widthPx] wide, as a page lays the same text out. */
    @SuppressLint("WrongConstant") // The spec holds LineBreaker's own constants; lint cannot follow them through the property.
    fun build(
        text: CharSequence,
        paint: TextPaint,
        widthPx: Int,
        spec: LayoutSpec,
    ): StaticLayout {
        val builder =
            StaticLayout.Builder
                .obtain(text, 0, text.length, paint, widthPx)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR)
                .setLineSpacing(0f, spec.lineSpacing)
                .setIncludePad(spec.includeFontPadding)
                .setBreakStrategy(spec.breakStrategy)
                .setHyphenationFrequency(spec.hyphenation)
                .setJustificationMode(spec.justification)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) builder.setUseLineSpacingFromFallbacks(spec.fallbackLineSpacing)
        return builder.build()
    }

    /** Sets a text view up so its own layout equals [build]'s for the same text and width. */
    @SuppressLint("WrongConstant") // As in [build].
    fun apply(
        view: TextView,
        typeface: Typeface,
        spec: LayoutSpec,
    ) {
        view.typeface = typeface
        view.setTextSize(TypedValue.COMPLEX_UNIT_PX, spec.textSizePx)
        view.setLineSpacing(0f, spec.lineSpacing)
        view.includeFontPadding = spec.includeFontPadding
        view.breakStrategy = spec.breakStrategy
        view.hyphenationFrequency = spec.hyphenation
        view.justificationMode = spec.justification
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) view.isFallbackLineSpacing = spec.fallbackLineSpacing
        view.layoutDirection = View.LAYOUT_DIRECTION_LTR
        view.textDirection = View.TEXT_DIRECTION_FIRST_STRONG_LTR
        view.textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        view.letterSpacing = 0f
    }
}
