package moe.boundless.core.model.reader.novel

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The marks sheet's tabs, sort and search: the cases of the Flutter `arrangeMarks` group, then the row rules around it. */
class MarksArrangementTest {
    private val chapters =
        listOf(
            MarksChapter("c1", "Chapter One"),
            MarksChapter("c2", "Chapter Two"),
            MarksChapter("c3", "Chapter Three"),
        )

    private fun mark(
        id: String,
        chapterId: String,
        kind: MarkKind = MarkKind.Highlight,
        quote: String = "",
        note: String = "",
        paragraph: Int = 0,
        createdAt: Long = 1,
    ) = NovelMark(
        id = id,
        chapterId = chapterId,
        kind = kind,
        quote = quote,
        note = note,
        paragraph = paragraph,
        createdAtEpochMillis = createdAt,
        updatedAtEpochMillis = createdAt,
    )

    private val marks =
        listOf(
            mark("a", "c2", quote = "second chapter line", createdAt = 5),
            mark("b", "c1", MarkKind.Note, quote = "late in one", note = "remember this", paragraph = 9, createdAt = 3),
            mark("c", "c1", quote = "early in one", createdAt = 9),
            mark("d", "c3", MarkKind.Bookmark, quote = "the third begins", createdAt = 7),
            mark("e", "gone", quote = "orphan", createdAt = 1),
        )

    private fun ids(
        tab: MarksTab,
        sort: MarksSort,
        query: String = "",
        list: List<NovelMark> = marks,
        known: List<MarksChapter> = chapters,
    ): List<String> = MarksArrangement.arrange(list, tab, sort, known, query).map { it.id }

    @Test
    fun `tabs split highlights notes and bookmarks`() {
        assertEquals(5, ids(MarksTab.All, MarksSort.Time).size)
        assertEquals(setOf("a", "b", "c", "e"), ids(MarksTab.Highlights, MarksSort.Time).toSet())
        assertEquals(listOf("b"), ids(MarksTab.Notes, MarksSort.Time))
        assertEquals(listOf("d"), ids(MarksTab.Bookmarks, MarksSort.Time))
    }

    @Test
    fun `by chapter follows reading order then the place in the chapter`() {
        assertEquals(listOf("c", "b", "a", "d", "e"), ids(MarksTab.All, MarksSort.Chapter))
    }

    @Test
    fun `by time is newest first`() {
        assertEquals(listOf("c", "d", "a", "b", "e"), ids(MarksTab.All, MarksSort.Time))
    }

    @Test
    fun `search reads the text the note and the chapter name`() {
        assertEquals(listOf("b"), ids(MarksTab.All, MarksSort.Time, "REMEMBER"))
        assertEquals(listOf("d"), ids(MarksTab.All, MarksSort.Time, "third"))
        assertEquals(listOf("c", "b"), ids(MarksTab.All, MarksSort.Chapter, "chapter one"))
        assertEquals(emptyList(), ids(MarksTab.All, MarksSort.Time, "nothing like it"))
    }

    @Test
    fun `a blank search keeps every mark of the tab`() {
        assertEquals(5, ids(MarksTab.All, MarksSort.Time, "   ").size)
    }

    @Test
    fun `marks made in the same instant keep a stable order by id`() {
        val twins = listOf(mark("y", "c1", createdAt = 4), mark("x", "c1", createdAt = 4))

        assertEquals(listOf("x", "y"), ids(MarksTab.All, MarksSort.Time, list = twins))
        assertEquals(listOf("x", "y"), ids(MarksTab.All, MarksSort.Chapter, list = twins))
    }

    @Test
    fun `marks of chapters that are not listed sort after the listed ones by chapter id`() {
        val lost = listOf(mark("m", "zeta"), mark("n", "alpha"), mark("o", "c3"))

        assertEquals(listOf("o", "n", "m"), ids(MarksTab.All, MarksSort.Chapter, list = lost))
    }

    @Test
    fun `a chapter id repeated in the list sorts by its last place`() {
        val repeated = listOf(MarksChapter("c1", "One"), MarksChapter("c2", "Two"), MarksChapter("c1", "One again"))
        val list = listOf(mark("p", "c1"), mark("q", "c2"))

        assertEquals(listOf("q", "p"), ids(MarksTab.All, MarksSort.Chapter, list = list, known = repeated))
    }

    @Test
    fun `a chapter that cannot be opened has no label`() {
        assertEquals("Chapter Two", MarksArrangement.chapterLabel("c2", chapters))
        assertNull(MarksArrangement.chapterLabel("gone", chapters))
    }

    @Test
    fun `a group starts where the chapter changes`() {
        val shown = MarksArrangement.arrange(marks, MarksTab.All, MarksSort.Chapter, chapters)

        assertEquals(listOf(true, false, true, true, true), shown.indices.map { MarksArrangement.startsGroup(shown, it) })
    }

    @Test
    fun `only a mark with a note asks before it is deleted`() {
        assertTrue(MarksArrangement.deleteNeedsConfirm(mark("n", "c1", note = "precious")))
        assertFalse(MarksArrangement.deleteNeedsConfirm(mark("n", "c1", note = "   ")))
        assertFalse(MarksArrangement.deleteNeedsConfirm(mark("n", "c1", quote = "plain")))
    }

    @Test
    fun `a bookmark and a mark with no text cannot be shared as a card`() {
        assertTrue(MarksArrangement.canShareCard(mark("h", "c1", quote = "a line")))
        assertFalse(MarksArrangement.canShareCard(mark("b", "c1", MarkKind.Bookmark, quote = "a place")))
        assertFalse(MarksArrangement.canShareCard(mark("e", "c1", quote = "  ")))
    }
}
