package moe.boundless.kmp.reader.novel

import android.graphics.text.LineBreaker
import android.text.Layout
import moe.boundless.core.model.reader.NovelReaderSettings
import kotlin.math.max

/**
 * What decides where a line breaks, in one value (ADR 0017): the size, the spacing multiplier and justification, with the fixed
 * choices the paginator measured with (simple breaking, no hyphenation, no font padding, no fallback line spacing). The measurer's
 * `StaticLayout` and the page's `TextView` are both set up from this, through [NovelLayouts], so they cannot drift apart.
 */
internal data class LayoutSpec(
    val textSizePx: Float,
    val lineSpacing: Float,
    val justify: Boolean,
) {
    /** Simple breaking: the greedy rule the paginator's line metrics are built on. */
    val breakStrategy: Int get() = LineBreaker.BREAK_STRATEGY_SIMPLE

    /** Words are never hyphenated, so a page breaks where the paginator measured. */
    val hyphenation: Int get() = Layout.HYPHENATION_FREQUENCY_NONE

    /** Inter word justification when Justify is on. */
    val justification: Int get() = if (justify) Layout.JUSTIFICATION_MODE_INTER_WORD else Layout.JUSTIFICATION_MODE_NONE

    /** The font padding adds height to the first and last line only; the paginator's arithmetic has none. */
    val includeFontPadding: Boolean get() = false

    /** A fallback font's own line height would change a line the paginator measured with the first face's. */
    val fallbackLineSpacing: Boolean get() = false

    /** Companion of the spec: how a setting becomes it. */
    companion object {
        /** The spec for [settings] at a text size of [textSizePx] pixels, which the caller converts from sp. */
        fun of(
            settings: NovelReaderSettings,
            textSizePx: Float,
        ): LayoutSpec = LayoutSpec(max(1f, textSizePx), settings.lineSpacing.toFloat(), settings.justify)
    }
}
