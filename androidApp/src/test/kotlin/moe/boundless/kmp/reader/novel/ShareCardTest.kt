package moe.boundless.kmp.reader.novel

import moe.boundless.core.model.reader.MarkColor
import moe.boundless.core.model.reader.NovelFont
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.TextBackground
import moe.boundless.core.model.reader.novel.ExcerptCard
import moe.boundless.core.model.reader.novel.ExcerptTemplate
import moe.boundless.feature.reader.ShareCardRequest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The editor's state and the card's layout math: the cases of `novel_excerpt_card_test` that do not need a canvas. */
class ShareCardTest {
    private fun plainState() = ShareCardState(ExcerptTemplate.Plain, NovelFont.System, TextBackground.Paper, "")

    private val request = ShareCardRequest("A short quote.", "The Novel", "Chapter 3", MarkColor.Green)

    @Test
    fun `the content takes the accent from the mark and cleans the quote again`() {
        val content = ShareCardContent.of(request.copy(quote = "  two   words \n "), plainState())

        assertEquals("two words", content.quote)
        assertEquals(MarkColor.Green.argb, content.accentArgb)
        assertEquals(21.0, content.quoteSize)
    }

    @Test
    fun `the quote is set smaller as it gets longer`() {
        val state = plainState()
        val sizes = listOf(100, 300, 700, 1100).map { ShareCardContent.of(request.copy(quote = "x".repeat(it)), state).quoteSize }

        assertEquals(listOf(21.0, 18.0, 16.0, 14.5), sizes)
    }

    @Test
    fun `the label joins the title and the chapter and leaves out what is blank`() {
        assertEquals("The Novel  ·  Chapter 3", ShareCardTexts.label("The Novel", "Chapter 3"))
        assertEquals("The Novel", ShareCardTexts.label(" The Novel ", ""))
        assertEquals("Chapter 3", ShareCardTexts.label("", " Chapter 3"))
        assertEquals("", ShareCardTexts.label(" ", ""))
    }

    @Test
    fun `sharing needs a quote`() {
        val state = plainState()

        assertTrue(ShareCardTexts.canShare(ShareCardContent.of(request, state)))
        assertFalse(ShareCardTexts.canShare(ShareCardContent.of(request.copy(quote = "  "), state)))
    }

    @Test
    fun `the card is 360 wide rendered at three times that and its names are the foundation's`() {
        assertEquals(360.0, ExcerptCard.WIDTH)
        assertEquals(3, ExcerptCard.SHARE_SCALE)
        assertEquals(300.0, ShareCardLayout.contentWidth)
        assertEquals(280.0, ShareCardLayout.quoteWidth(ExcerptTemplate.Margin))
        assertEquals(300.0, ShareCardLayout.quoteWidth(ExcerptTemplate.Plain))
        assertEquals(300.0, ShareCardLayout.quoteWidth(ExcerptTemplate.Folio))
    }

    @Test
    fun `plain stacks an accent bar the quote a hairline a label and the footer`() {
        val plan = ShareCardLayout.plan(ExcerptTemplate.Plain, quoteHeight = 100.0, labelHeight = 17.0)

        val bar = assertNotNull(plan.accentBar)
        assertEquals(34.0, bar.top)
        assertEquals(38.0, bar.width)
        assertEquals(4.0, bar.height)
        assertEquals(34.0 + 4 + 22, plan.quote.top)
        assertEquals(30.0, plan.quote.left)
        assertEquals(100.0, plan.quote.height)
        val divider = assertNotNull(plan.divider)
        assertEquals(plan.quote.bottom + 26, divider.top)
        assertEquals(1.0, divider.height)
        val label = assertNotNull(plan.label)
        assertEquals(divider.bottom + 14, label.top)
        assertEquals(label.bottom + 4, plan.footer.top)
        assertEquals(plan.footer.bottom + 26, plan.height)
        assertNull(plan.topRule)
        assertNull(plan.marginBar)
        assertNull(plan.bottomRule)
        assertFalse(plan.centered)
    }

    @Test
    fun `margin sets the quote beside a bar the height of the quote`() {
        val plan = ShareCardLayout.plan(ExcerptTemplate.Margin, quoteHeight = 90.0, labelHeight = 0.0)

        val bar = assertNotNull(plan.marginBar)
        assertEquals(4.0, bar.width)
        assertEquals(plan.quote.top, bar.top)
        assertEquals(90.0, bar.height)
        assertEquals(30.0 + 4 + 16, plan.quote.left)
        assertEquals(280.0, plan.quote.width)
        assertNull(plan.accentBar)
        assertEquals(34.0, plan.quote.top)
    }

    @Test
    fun `folio centres a rule over and under the quote and has no hairline`() {
        val plan = ShareCardLayout.plan(ExcerptTemplate.Folio, quoteHeight = 60.0, labelHeight = 0.0)

        val top = assertNotNull(plan.topRule)
        val bottom = assertNotNull(plan.bottomRule)
        assertEquals(120.0, top.width)
        assertEquals(120.0, top.left)
        assertEquals(34.0 + 14 + 22, plan.quote.top)
        assertEquals(plan.quote.bottom + 22, bottom.top)
        assertNull(plan.divider)
        assertTrue(plan.centered)
        assertEquals(bottom.bottom + 14 + 4, plan.footer.top)
    }

    @Test
    fun `no label takes no room`() {
        val with = ShareCardLayout.plan(ExcerptTemplate.Plain, 100.0, 17.0)
        val without = ShareCardLayout.plan(ExcerptTemplate.Plain, 100.0, 0.0)

        assertNull(without.label)
        assertEquals(17.0, with.height - without.height)
    }

    @Test
    fun `the footer row is one line of 1 35 times 12 5 and the name gives way to the brand`() {
        assertEquals(12.5 * 1.35, ShareCardLayout.footerHeight, 1e-9)
        assertEquals(300.0 - 60.0, ShareCardLayout.nameWidth(brandWidth = 60.0, centered = false))
        assertEquals(300.0 - 60.0 - 10.0, ShareCardLayout.nameWidth(brandWidth = 60.0, centered = true))
        assertEquals(0.0, ShareCardLayout.nameWidth(brandWidth = 400.0, centered = false))
    }

    @Test
    fun `the card is as wide as it is built for whatever its template`() {
        for (template in ExcerptTemplate.entries) {
            assertEquals(360.0, ShareCardLayout.plan(template, 80.0, 17.0).width)
        }
    }

    @Test
    fun `cards are written under the share directory with a stamped name and older cards are deleted first`() {
        val plan = ShareCardFiles.plan(existing = listOf("card_1.png", "card_2.png", "notes.txt", "card_x.png", "card_9.png"), stamp = 9)

        assertEquals("reader_share", plan.directory)
        assertEquals("card_9.png", plan.name)
        assertEquals(listOf("card_1.png", "card_2.png"), plan.delete)
    }

    @Test
    fun `an empty directory has nothing to delete`() {
        assertEquals(emptyList(), ShareCardFiles.plan(emptyList(), 5).delete)
    }

    @Test
    fun `the provider authority and the intent come from the foundation's names`() {
        assertEquals("moe.boundless.kmp.reader.share", ShareCardFiles.authority("moe.boundless.kmp"))
        val spec = ShareCardFiles.intentSpec()
        assertEquals("image/png", spec.mimeType)
        assertTrue(spec.grantRead)
    }
}
