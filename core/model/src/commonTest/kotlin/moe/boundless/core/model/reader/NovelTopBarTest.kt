package moe.boundless.core.model.reader

import kotlin.test.Test
import kotlin.test.assertEquals

/** What the novel top bar writes: the font step and the layout switch that remembers the paged direction. */
class NovelTopBarTest {
    @Test
    fun `a font step moves ten percent`() {
        val bigger = NovelReaderSettings().withFontStep(increase = true)
        val smaller = NovelReaderSettings().withFontStep(increase = false)

        assertEquals(110.0, bigger.fontSize)
        assertEquals(90.0, smaller.fontSize)
    }

    @Test
    fun `a font step stops at eighty and at one hundred sixty`() {
        assertEquals(80.0, NovelReaderSettings(fontSize = 80.0).withFontStep(increase = false).fontSize)
        assertEquals(80.0, NovelReaderSettings(fontSize = 85.0).withFontStep(increase = false).fontSize)
        assertEquals(160.0, NovelReaderSettings(fontSize = 160.0).withFontStep(increase = true).fontSize)
        assertEquals(160.0, NovelReaderSettings(fontSize = 155.0).withFontStep(increase = true).fontSize)
    }

    @Test
    fun `a size outside the range comes back inside it on the first step`() {
        assertEquals(80.0, NovelReaderSettings(fontSize = 50.0).withFontStep(increase = true).fontSize)
        assertEquals(160.0, NovelReaderSettings(fontSize = 200.0).withFontStep(increase = false).fontSize)
    }

    @Test
    fun `the layout switch returns to the direction the paged reader last had`() {
        val rtl = NovelReaderSettings().withLayout(paged = true).withDirection(rtl = true)
        val scrolled = rtl.withLayout(paged = false)

        assertEquals(NovelReadingMode.Scroll, scrolled.readingMode)
        assertEquals(NovelReadingMode.PagedRtl, scrolled.withLayout(paged = true).readingMode)
    }
}
