package moe.boundless.feature.reader.session.progress

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.reader.ReaderChapterList
import moe.boundless.data.testing.FakeSourceClient
import moe.boundless.data.testing.testChapter
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testManga
import moe.boundless.feature.reader.SERIES
import moe.boundless.feature.reader.open.OpenResult
import moe.boundless.feature.reader.rules.ReaderKind
import moe.boundless.feature.reader.rules.StartPosition
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The row the reader tells the history, field by field. */
class HistoryRowsTest {
    // A newest first source: the reader sorts by number, so the place in the reader's list is not the place in the source's.
    private val sourceList =
        listOf(
            testChapter("c3", "Chapter 3", 3.0),
            testChapter("c2", "", 2.0),
            testChapter("c1", "Chapter 1", 1.0),
        )

    private fun ready(
        kind: ReaderKind = ReaderKind.Comic,
        rating: ContentRating? = null,
        alwaysIncognito: Boolean = false,
    ) = OpenResult.Ready(
        source = testInstalled("src", name = "Source One").copy(alwaysIncognito = alwaysIncognito),
        client = FakeSourceClient("src"),
        details =
            testManga(
                "m1",
                title = "A Title",
                image = "https://cdn.example.com/a.jpg",
                contentRating = rating,
                medium = SourceMedium.Comics,
            ),
        kind = kind,
        list = ReaderChapterList.of(sourceList, "c2"),
        index = 1,
        start = StartPosition(0.0, isSeed = false),
    )

    @Test
    fun `every field of the row is set from what the open found`() {
        val row = HistoryRows.sessionOf(SERIES, ready(rating = ContentRating.Mature), index = 1, fraction = 0.4)

        assertEquals(SERIES, row.series)
        assertEquals("c2", row.chapterId)
        assertEquals("Source One", row.sourceLabel)
        assertEquals("A Title", row.title)
        assertEquals(2.0, row.chapterNumber)
        assertEquals(0.4, row.progressFraction)
        assertEquals("https://cdn.example.com/a.jpg", row.coverUrl)
        assertEquals(ContentRating.Mature, row.contentRating)
        assertFalse(row.isNovel)
        assertFalse(row.sourceAlwaysIncognito)
    }

    @Test
    fun `the index is the chapter's place in the source's own list and a blank name reads by that place`() {
        val row = HistoryRows.sessionOf(SERIES, ready(), index = 1, fraction = 0.0)

        assertEquals(1, row.chapterIndex)
        assertEquals("Chapter 2", row.chapterLabel)
        assertEquals(2, HistoryRows.sessionOf(SERIES, ready(), index = 0, fraction = 0.0).chapterIndex)
    }

    @Test
    fun `a novel reader records a novel and the source's switch travels with the row`() {
        val row = HistoryRows.sessionOf(SERIES, ready(kind = ReaderKind.Novel, alwaysIncognito = true), index = 1, fraction = 0.0)

        assertTrue(row.isNovel)
        assertTrue(row.sourceAlwaysIncognito)
    }

    @Test
    fun `a title with no rating records none`() {
        assertNull(HistoryRows.sessionOf(SERIES, ready(rating = null), index = 1, fraction = 0.0).contentRating)
    }

    @Test
    fun `the share is held inside zero to one`() {
        assertEquals(1.0, HistoryRows.sessionOf(SERIES, ready(), index = 1, fraction = 3.0).progressFraction)
        assertEquals(0.0, HistoryRows.sessionOf(SERIES, ready(), index = 1, fraction = -1.0).progressFraction)
    }
}
