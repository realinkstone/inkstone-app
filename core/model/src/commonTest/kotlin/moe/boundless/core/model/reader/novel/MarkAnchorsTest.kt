package moe.boundless.core.model.reader.novel

import moe.boundless.core.model.reader.MarkColor
import moe.boundless.core.model.reader.MarkStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The cases of `novel_marks_anchor_test`, `prose_find_test` and `prose_decorations_test`. */
class MarkAnchorsTest {
    private val paragraphs =
        listOf(
            "The fox ran over the hill and the fox ran back.",
            "A quiet night followed, and the fox slept.",
            "The fox ran over the hill and the fox ran back.",
        )

    private fun mark(
        quote: String,
        prefix: String = "",
        occurrence: Int = 0,
        paragraph: Int = 0,
        kind: MarkKind = MarkKind.Highlight,
    ) = NovelMark(id = "m", chapterId = "c", kind = kind, quote = quote, prefix = prefix, occurrence = occurrence, paragraph = paragraph)

    @Test
    fun `an anchor keeps the quote and the text before it and the paragraph`() {
        val anchor = assertNotNull(MarkAnchors.build(paragraphs, 1, 2, 7))

        assertEquals("quiet", anchor.quote)
        assertEquals("A ", anchor.prefix)
        assertEquals(1, anchor.paragraph)
        assertEquals(0, anchor.occurrence)
    }

    @Test
    fun `an anchor keeps about 24 characters of context and not more`() {
        val long = listOf("0123456789012345678901234567890123456789 target here")
        val anchor = assertNotNull(MarkAnchors.build(long, 0, 41, 47))

        assertEquals("target", anchor.quote)
        assertEquals(MarkAnchors.PREFIX_LENGTH, anchor.prefix.length)
    }

    @Test
    fun `a selection that grabbed spaces is trimmed and one of only spaces has no anchor`() {
        assertEquals("quiet", assertNotNull(MarkAnchors.build(paragraphs, 1, 1, 8)).quote)
        assertNull(MarkAnchors.build(listOf("a    b"), 0, 1, 4))
        assertNull(MarkAnchors.build(paragraphs, 9, 0, 3))
    }

    @Test
    fun `an anchor counts which of identical quotes in a paragraph it was`() {
        val anchor = assertNotNull(MarkAnchors.build(paragraphs, 0, 34, 37))

        assertEquals("fox", anchor.quote)
        assertEquals(1, anchor.occurrence)
    }

    @Test
    fun `a line wrap or double space inside the quote collapses`() {
        val anchor = assertNotNull(MarkAnchors.build(listOf("one  two\nthree four"), 0, 0, 14))

        assertEquals("one two three", anchor.quote)
    }

    @Test
    fun `a quote found once lands exactly on its text`() {
        val span = assertNotNull(MarkAnchors.locate(paragraphs, mark("quiet night", paragraph = 1)))

        assertEquals(MarkSpan(1, 2, 13), span)
    }

    @Test
    fun `identical quotes in one paragraph are told apart by occurrence`() {
        val second = assertNotNull(MarkAnchors.locate(paragraphs, mark("fox", prefix = "hill and the ", occurrence = 1, paragraph = 0)))

        assertEquals(MarkSpan(0, 34, 37), second)
    }

    @Test
    fun `the prefix picks the right one when the occurrence has shifted`() {
        val span = assertNotNull(MarkAnchors.locate(paragraphs, mark("fox", prefix = "The ", occurrence = 5, paragraph = 0)))

        assertEquals(MarkSpan(0, 4, 7), span)
    }

    @Test
    fun `identical paragraphs are told apart by the paragraph hint`() {
        val third = assertNotNull(MarkAnchors.locate(paragraphs, mark("ran over", prefix = "The fox ", paragraph = 2)))

        assertEquals(2, third.paragraph)
    }

    @Test
    fun `a quote that spans two paragraphs is not found and a quote whose text is gone is flagged`() {
        assertNull(MarkAnchors.locate(paragraphs, mark("back. A quiet")))

        val placed = MarkAnchors.place(paragraphs, listOf(mark("not in the text anywhere")))
        assertFalse(placed.single().isLocated)
        assertEquals("m", placed.single().mark.id)
    }

    @Test
    fun `a quote saved with the indent on is found with it off and back`() {
        val indented = listOf("  He walked home, slowly.")
        val plain = listOf("He walked home, slowly.")
        val quote = mark("walked home")

        assertNotNull(MarkAnchors.locate(indented, quote))
        assertNotNull(MarkAnchors.locate(plain, quote))
        assertEquals(MarkSpan(0, 5, 16), MarkAnchors.locate(indented, quote))
    }

    @Test
    fun `a mark with an empty quote is unlocated and bookmarks are not placed in the text`() {
        assertFalse(MarkAnchors.place(paragraphs, listOf(mark(""))).single().isLocated)
        assertTrue(MarkAnchors.place(paragraphs, listOf(mark("fox", kind = MarkKind.Bookmark))).isEmpty())
    }

    @Test
    fun `several marks are placed in one pass`() {
        val placed = MarkAnchors.place(paragraphs, listOf(mark("quiet"), mark("slept", paragraph = 1), mark("missing")))

        assertEquals(listOf(true, true, false), placed.map { it.isLocated })
    }

    @Test
    fun `a bookmark excerpt starts at the offset and is collapsed and cut at a word`() {
        val text = "Alpha beta gamma delta " + "word ".repeat(40)
        val excerpt = MarkAnchors.bookmarkExcerpt(text, 6)

        assertTrue(excerpt.startsWith("beta gamma"))
        assertTrue(excerpt.length <= MarkAnchors.BOOKMARK_EXCERPT_LENGTH)
        assertEquals("Hi there", MarkAnchors.bookmarkExcerpt("  Hi   there ", 0))
        assertEquals("Hi", MarkAnchors.bookmarkExcerpt("Hi", 50))
    }

    @Test
    fun `locating a bookmark finds the excerpt by text preferring its paragraph`() {
        val bookmark = mark("A quiet night followed", paragraph = 1, kind = MarkKind.Bookmark)

        assertEquals(MarkSpan(1, 0, 22), MarkAnchors.locateBookmark(paragraphs, bookmark))
        assertEquals(1, MarkAnchors.locateBookmark(paragraphs, bookmark.copy(paragraph = 7))?.paragraph)
        assertNull(MarkAnchors.locateBookmark(paragraphs, bookmark.copy(quote = "nothing like this")))
    }

    @Test
    fun `find ignores case and reports offsets into the paragraph`() {
        val matches = ProseFind.find(paragraphs, "FOX")

        assertEquals(ProseMatch(0, 4, 7), matches.first())
        assertEquals(5, matches.size)
        assertEquals(1, matches.count { it.paragraph == 1 })
    }

    @Test
    fun `find sees overlapping occurrences and nothing for an empty or absent query`() {
        assertEquals(listOf(ProseMatch(0, 0, 2), ProseMatch(0, 1, 3)), ProseFind.find(listOf("aaa"), "aa"))
        assertTrue(ProseFind.find(paragraphs, "").isEmpty())
        assertTrue(ProseFind.find(paragraphs, "zebra").isEmpty())
    }

    @Test
    fun `find does not match across a paragraph boundary and whitespace in the query matches single spaces`() {
        assertTrue(ProseFind.find(listOf("end", "start"), "end start").isEmpty())
        assertEquals(1, ProseFind.find(listOf("quiet night"), "  quiet \n night ").size)
    }

    @Test
    fun `find stops at the cap`() {
        val many = listOf("a".repeat(ProseFind.MAX_MATCHES + 500))

        assertEquals(ProseFind.MAX_MATCHES, ProseFind.find(many, "a").size)
    }

    @Test
    fun `the first match starts at the reader and wraps once`() {
        val matches = listOf(ProseMatch(0, 0, 1), ProseMatch(2, 0, 1), ProseMatch(5, 0, 1))

        assertEquals(1, ProseFind.firstMatchFrom(matches, 1))
        assertEquals(0, ProseFind.firstMatchFrom(matches, 9))
        assertEquals(2, ProseFind.step(0, -1, 3))
        assertEquals(0, ProseFind.step(2, 1, 3))
        assertEquals(0, ProseFind.step(0, 1, 0))
    }

    @Test
    fun `a match maps to the page showing it`() {
        val pages =
            listOf(
                listOf(ProseSlice(0, 0, 40, 0.0, 20.0, true, false)),
                listOf(ProseSlice(0, 40, 80, 20.0, 20.0, false, true), ProseSlice(1, 0, 20, 0.0, 10.0, true, true)),
            )

        assertEquals(0, ProseFind.pageOf(pages, ProseMatch(0, 10, 12)))
        assertEquals(1, ProseFind.pageOf(pages, ProseMatch(0, 60, 62)))
        assertEquals(1, ProseFind.pageOf(pages, ProseMatch(1, 3, 5)))
    }

    @Test
    fun `decorations cut a paragraph at every edge`() {
        assertEquals(listOf(DecoratedRun(0, 10, emptyList())), ProseDecorations.runs(10, emptyList()))

        val runs = ProseDecorations.runs(10, listOf(ProseDecoration(2, 5, "a")))
        assertEquals(listOf(DecoratedRun(0, 2, emptyList()), DecoratedRun(2, 5, listOf("a")), DecoratedRun(5, 10, emptyList())), runs)
    }

    @Test
    fun `adjacent ranges share an edge and overlapping ones stack their tags`() {
        val adjacent = ProseDecorations.runs(10, listOf(ProseDecoration(0, 4, "a"), ProseDecoration(4, 8, "b")))
        assertEquals(listOf(listOf("a"), listOf("b"), emptyList()), adjacent.map { it.tags })

        val stacked = ProseDecorations.runs(10, listOf(ProseDecoration(0, 8, "a"), ProseDecoration(4, 6, "b")))
        assertEquals(listOf(listOf("a"), listOf("a", "b"), listOf("a")), stacked.take(3).map { it.tags })
    }

    @Test
    fun `identical ranges and ranges past the end are handled`() {
        val runs =
            ProseDecorations.runs(
                6,
                listOf(ProseDecoration(2, 4, "a"), ProseDecoration(2, 4, "b"), ProseDecoration(4, 99, "c"), ProseDecoration(9, 12, "d")),
            )

        assertEquals(listOf(emptyList(), listOf("a", "b"), listOf("c")), runs.map { it.tags })
        assertEquals(6, runs.last().end)
    }

    @Test
    fun `marks carry the Flutter defaults`() {
        val mark = NovelMark(id = "x", chapterId = "c")

        assertEquals(MarkColor.Yellow, mark.color)
        assertEquals(MarkStyle.Highlighter, mark.style)
        assertEquals(5000, NovelMark.NOTE_MAX)
        assertEquals(5000, NovelMark.MAX_PER_TITLE)
    }
}
