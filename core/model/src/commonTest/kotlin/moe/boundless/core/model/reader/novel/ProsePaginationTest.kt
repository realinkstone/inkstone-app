package moe.boundless.core.model.reader.novel

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Pagination over a fake text engine that breaks every [perLine] characters and gives each line [LINE] points. */
class ProsePaginationTest {
    private val perLine = 20

    private fun measurer(
        bleedAbove: Double = 0.0,
        bleedBelow: Double = 0.0,
    ) = ParagraphMeasurer { text, width ->
        val chars = maxOf(1, (perLine * width / 200).toInt())
        if (text.isEmpty()) {
            emptyList()
        } else {
            (text.indices step chars).map { start ->
                LineMetric(start, minOf(text.length, start + chars), LINE, bleedAbove, bleedBelow)
            }
        }
    }

    private fun text(
        lines: Int,
        fill: Char = 'a',
    ) = fill.toString().repeat(lines * perLine)

    private fun paginate(
        paragraphs: List<String>,
        height: Double,
        spacing: Double = 0.0,
        m: ParagraphMeasurer = measurer(),
    ) = ProsePagination.paginate(paragraphs, m, maxWidth = 200.0, maxHeight = height, paragraphSpacing = spacing)

    @Test
    fun `no paragraphs is one empty page`() {
        val pages = paginate(emptyList(), 100.0)

        assertEquals(1, pages.size)
        assertTrue(pages.single().isEmpty())
    }

    @Test
    fun `short prose fits one page with each paragraph whole`() {
        val pages = paginate(listOf(text(2), text(3)), 200.0, spacing = 8.0)

        assertEquals(1, pages.size)
        assertEquals(2, pages.single().size)
        assertTrue(pages.single().all { it.startsParagraph && it.endsParagraph })
        assertEquals(0, pages.single()[0].startOffset)
        assertEquals(2 * perLine, pages.single()[0].endOffset)
    }

    @Test
    fun `a paragraph taller than a page splits at line boundaries`() {
        val pages = paginate(listOf(text(10)), 40.0)

        assertEquals(3, pages.size)
        assertEquals(4 * perLine, pages[0].single().endOffset)
        assertEquals(4 * perLine, pages[1].single().startOffset)
        assertEquals(false, pages[1].single().startsParagraph)
        assertEquals(true, pages[2].single().endsParagraph)
        assertEquals(10 * perLine, pages[2].single().endOffset)
    }

    @Test
    fun `no page leaves one line of a paragraph alone at a break`() {
        // Page room is 5 lines: the second paragraph has 4 lines, so one line would stay on page one without the rule.
        val pages = paginate(listOf(text(4), text(4)), 50.0)

        assertEquals(2, pages.size)
        assertEquals(1, pages[0].size)
        assertEquals(4 * perLine, pages[1].single().endOffset)
    }

    @Test
    fun `a lone last line on the next page takes one more line along`() {
        val pages = paginate(listOf(text(8)), 70.0)

        assertEquals(2, pages.size)
        assertTrue(pages[1].single().endOffset - pages[1].single().startOffset >= 2 * perLine)
    }

    @Test
    fun `a line taller than the page still gets shown`() {
        val pages = paginate(listOf(text(2)), 5.0)

        assertEquals(2, pages.size)
        assertEquals(1, pages[0].single().let { (it.endOffset - it.startOffset) / perLine })
    }

    @Test
    fun `a zero width does not fail`() {
        val pages = ProsePagination.paginate(listOf(text(2)), measurer(), 0.0, 100.0, 0.0)

        assertTrue(pages.isNotEmpty())
    }

    @Test
    fun `paragraph spacing counts between paragraphs and not at the top of a page`() {
        val pages = paginate(listOf(text(2), text(2)), 45.0, spacing = 30.0)

        // 20 + 30 + 20 = 70 does not fit 45: the second paragraph starts page two with no spacing above it.
        assertEquals(2, pages.size)
        assertEquals(LINE * 2, pages[1].single().height)
    }

    @Test
    fun `glyph bleed moves the cut by at most a share of a line`() {
        val capped = paginate(listOf(text(10)), 40.0, m = measurer(bleedAbove = 50.0, bleedBelow = 50.0))
        val slice = capped[1].single()

        assertEquals(LINE * 0.3, slice.clipTop)
        assertEquals(LINE * 0.3, slice.clipBottom)
        assertEquals(-LINE * 0.3, capped[0].single().clipTop)
    }

    @Test
    fun `the anchor of a page is its first character and the page of an anchor survives a reflow`() {
        val paragraphs = listOf(text(10), text(6))
        val wide = paginate(paragraphs, 40.0)
        val anchor = ProsePagination.anchorAt(wide, 3)

        val narrowMeasurer = ParagraphMeasurer { t, _ -> (t.indices step 10).map { LineMetric(it, minOf(t.length, it + 10), LINE) } }
        val narrow = ProsePagination.paginate(paragraphs, narrowMeasurer, 200.0, 40.0, 0.0)
        val page = ProsePagination.reflowedPageIndex(wide, 3, narrow)

        assertTrue(narrow[page].any { it.paragraph == anchor.paragraph && it.startOffset <= anchor.offset && it.endOffset > anchor.offset })
        assertEquals(0, ProsePagination.reflowedPageIndex(wide, 0, narrow))
    }

    @Test
    fun `an anchor past the end maps to the end of the last paragraph and the last page`() {
        val pages = paginate(listOf(text(3)), 200.0)

        assertEquals(ProseAnchor(0, 3 * perLine), ProsePagination.anchorAt(pages, 9))
        assertEquals(0, ProsePagination.pageOf(pages, ProseAnchor(5, 0)))
        assertEquals(0, ProsePagination.pageOf(emptyList(), ProseAnchor(0, 0)))
    }

    @Test
    fun `a resume page recovers the page from the trailing edge fraction`() {
        for (page in 0 until 7) {
            assertEquals(page, ProsePagination.resumePage((page + 1).toDouble() / 7, 7))
        }
        assertEquals(0, ProsePagination.resumePage(0.0, 7))
        assertEquals(6, ProsePagination.resumePage(1.0, 7))
        assertEquals(0, ProsePagination.resumePage(0.5, 1))
    }

    @Test
    fun `a character fraction does not move when the layout does`() {
        val doc = ProseDocument(listOf("aaaa", "bbbbbbbb", "cc"))

        assertEquals(14, doc.length)
        assertEquals(0.0, doc.fractionOf(ProseAnchor(0, 0)))
        assertEquals(4.0 / 14, doc.fractionOf(ProseAnchor(1, 0)))
        assertEquals(1.0, doc.fractionOf(ProseAnchor(2, 2)))
        assertEquals(ProseAnchor(1, 0), doc.anchorAt(4.0 / 14))
        assertEquals(ProseAnchor(2, 2), doc.anchorAt(1.0))
        assertEquals(ProseAnchor(0, 0), ProseDocument(emptyList()).anchorAt(0.5))
    }

    private companion object {
        const val LINE = 10.0
    }
}
