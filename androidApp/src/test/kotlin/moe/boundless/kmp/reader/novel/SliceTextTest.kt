package moe.boundless.kmp.reader.novel

import moe.boundless.core.model.reader.novel.LineMetric
import moe.boundless.core.model.reader.novel.ParagraphMeasurer
import moe.boundless.core.model.reader.novel.ProseDecoration
import moe.boundless.core.model.reader.novel.ProsePagination
import moe.boundless.core.model.reader.novel.ProseSlice
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Slices to the text of a page and back: the map every selection, mark and find hit goes through. */
class SliceTextTest {
    private val paragraphs = listOf("First paragraph of the page.", "Second one, short.", "Third paragraph closes it.")

    private fun slice(
        paragraph: Int,
        start: Int = 0,
        end: Int = paragraphs[paragraph].length,
    ) = ProseSlice(
        paragraph,
        start,
        end,
        top = 0.0,
        height = 20.0,
        startsParagraph = start == 0,
        endsParagraph =
            end == paragraphs[paragraph].length,
    )

    @Test
    fun `a page is its slices text with a line break between paragraphs`() {
        val page = SliceText.of(listOf(slice(0), slice(1)), paragraphs)

        assertEquals(paragraphs[0] + "\n" + paragraphs[1], page.text)
        assertEquals(2, page.segments.size)
        assertEquals(0, page.segments[0].textStart)
        assertEquals(paragraphs[0].length, page.segments[0].textEnd)
        assertEquals(paragraphs[0].length + 1, page.segments[1].textStart)
        assertEquals(page.text.length, page.segments[1].textEnd)
    }

    @Test
    fun `a slice that starts mid paragraph shows only its lines`() {
        val page = SliceText.of(listOf(slice(2, start = 6, end = paragraphs[2].length)), paragraphs)

        assertEquals("paragraph closes it.", page.text)
        assertEquals(6, page.segments[0].start)
    }

    @Test
    fun `only the segments before the last are followed by a paragraph gap`() {
        val page = SliceText.of(listOf(slice(0), slice(1), slice(2)), paragraphs)

        assertEquals(listOf(true, true, false), page.segments.map { it.spacingAfter })
        assertEquals(
            false,
            SliceText
                .whole(paragraphs, 1)
                .segments
                .single()
                .spacingAfter,
        )
    }

    @Test
    fun `a place of the page maps to its paragraph and offset and back`() {
        val page = SliceText.of(listOf(slice(1), slice(2, start = 6)), paragraphs)

        val inSecond = assertNotNull(page.segmentAt(page.text.indexOf("closes")))
        assertEquals(2, inSecond.paragraph)
        assertEquals(paragraphs[2].indexOf("closes"), page.paragraphOffset(inSecond, page.text.indexOf("closes")))
        assertEquals(page.text.indexOf("closes"), page.textOffset(2, paragraphs[2].indexOf("closes")))
        assertEquals(0, page.textOffset(1, 0))
        assertNull(page.textOffset(0, 3))
        assertNull(page.textOffset(2, 2))
    }

    @Test
    fun `the offset at the end of a paragraph belongs to that paragraph`() {
        val page = SliceText.of(listOf(slice(0), slice(1)), paragraphs)

        assertEquals(0, page.segmentAt(paragraphs[0].length)?.let { page.segments.indexOf(it) })
        assertEquals(1, page.segmentAt(paragraphs[0].length + 1)?.let { page.segments.indexOf(it) })
        assertEquals(paragraphs[0].length, page.paragraphOffset(page.segments[0], paragraphs[0].length + 5))
    }

    @Test
    fun `an empty page has no segments and no place`() {
        val page = SliceText.of(emptyList(), paragraphs)

        assertEquals("", page.text)
        assertNull(page.segmentAt(0))
        assertNull(page.textOffset(0, 0))
    }

    @Test
    fun `a decoration is moved into the page and cut to what the page shows`() {
        val page = SliceText.of(listOf(slice(1), slice(2, start = 6)), paragraphs)
        val byParagraph =
            mapOf(
                1 to listOf(ProseDecoration(7, 11, "a")),
                2 to listOf(ProseDecoration(0, 14, "b"), ProseDecoration(0, 3, "gone")),
            )

        val moved = SliceText.decorations(page, byParagraph)

        assertEquals(listOf("a", "b"), moved.map { it.tag })
        assertEquals(7, moved[0].start)
        assertEquals(11, moved[0].end)
        // Paragraph 2 starts at 6 on this page, which is at text offset 19, so the cut 0..14 shows 6..14.
        assertEquals(page.segments[1].textStart, moved[1].start)
        assertEquals(page.segments[1].textStart + (14 - 6), moved[1].end)
        assertTrue(SliceText.decorations(page, emptyMap()).isEmpty())
    }

    @Test
    fun `pages of a paginated chapter join to the chapter and break lines where measured`() {
        // Eight characters to a line, 10 high, a page of 30 holds three lines.
        val measurer =
            ParagraphMeasurer { text, _ ->
                (text.indices step 8).map { start -> LineMetric(start, minOf(start + 8, text.length), 10.0) }
            }
        val chapter = listOf("aaaaaaaabbbbbbbbcc", "dddddddd", "eeeeeeeeffffffffgggggggghh")
        val pages = ProsePagination.paginate(chapter, measurer, 80.0, 30.0, 0.0)

        val texts = pages.map { SliceText.of(it, chapter) }

        val joined = StringBuilder()
        for (text in texts) {
            for (segment in text.segments) joined.append(chapter[segment.paragraph], segment.start, segment.end)
        }
        assertEquals(chapter.joinToString(""), joined.toString())
        // A page never holds more lines than its height allows, counted from the slices the text came from.
        for ((page, slices) in texts.zip(pages)) {
            assertEquals(slices.size, page.segments.size)
            assertTrue(slices.sumOf { it.height } <= 30.5)
        }
    }
}
