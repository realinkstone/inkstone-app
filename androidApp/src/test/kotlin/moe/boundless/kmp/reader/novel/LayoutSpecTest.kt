package moe.boundless.kmp.reader.novel

import android.text.Layout
import moe.boundless.core.model.reader.NovelReaderSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** The parameters the measurer's `StaticLayout` and the page's `TextView` share (ADR 0017): they cannot drift from one value. */
class LayoutSpecTest {
    @Test
    fun `lines break greedily with no hyphenation and no font padding`() {
        val spec = LayoutSpec.of(NovelReaderSettings(), 48f)
        assertEquals(Layout.BREAK_STRATEGY_SIMPLE, spec.breakStrategy)
        assertEquals(Layout.HYPHENATION_FREQUENCY_NONE, spec.hyphenation)
        assertFalse(spec.includeFontPadding)
        assertFalse(spec.fallbackLineSpacing)
    }

    @Test
    fun `justify chooses inter word justification and nothing else`() {
        assertEquals(Layout.JUSTIFICATION_MODE_NONE, LayoutSpec.of(NovelReaderSettings(), 48f).justification)
        assertEquals(Layout.JUSTIFICATION_MODE_INTER_WORD, LayoutSpec.of(NovelReaderSettings(justify = true), 48f).justification)
    }

    @Test
    fun `the spec carries the size and the line spacing of the settings`() {
        val spec = LayoutSpec.of(NovelReaderSettings(lineSpacing = 1.4), 52.5f)
        assertEquals(52.5f, spec.textSizePx)
        assertEquals(1.4f, spec.lineSpacing)
    }

    @Test
    fun `a size under one pixel is held to one`() {
        assertEquals(1f, LayoutSpec.of(NovelReaderSettings(), 0f).textSizePx)
    }

    @Test
    fun `the paragraph gap inside a page is divided by the multiplier that will scale it`() {
        assertEquals(14, LayoutSpec(48f, 1f, false).spacingSpanPx(14))
        assertEquals(10, LayoutSpec(48f, 1.4f, false).spacingSpanPx(14))
        assertEquals(28, LayoutSpec(48f, 0.5f, false).spacingSpanPx(14))
        assertEquals(0, LayoutSpec(48f, 1f, false).spacingSpanPx(0))
    }

    @Test
    fun `two specs of equal values are equal so the measurers are shared`() {
        assertEquals(LayoutSpec(48f, 1f, true), LayoutSpec(48f, 1f, true))
    }
}
