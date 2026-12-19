package moe.boundless.feature.reader.session

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.SourceMedium
import moe.boundless.data.testing.testChapter
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testManga
import moe.boundless.feature.reader.MANGA
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.SERIES
import moe.boundless.feature.reader.SRC
import moe.boundless.feature.reader.session.chapters.novelText
import moe.boundless.feature.reader.session.chapters.runSessionTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What a history row carries, who gets one, and the incognito rule, through the real recorder fake. */
class SessionControllerHistoryTest {
    @Test
    fun `the row names the source the title the chapter and the cover`() =
        runSessionTest(source = testInstalled(SRC, name = "Source One")) {
            start()

            val row = assertNotNull(row("c2"))
            assertEquals(SERIES, row.series)
            assertEquals("Source One", row.sourceLabel)
            assertEquals("Title m1", row.title)
            assertEquals("Chapter 2", row.chapterLabel)
            assertEquals(2.0, row.chapterNumber)
            assertEquals("https://cdn.example.com/m1.jpg", row.coverUrl)
            assertFalse(row.isNovel)
            assertEquals(0.0, row.progressFraction)
        }

    @Test
    fun `a novel title records a novel row`() =
        runSessionTest(
            details = testManga(MANGA, medium = SourceMedium.Novel),
            configure = { pagesHandler = { _, _, _ -> Outcome.Success(novelText()) } },
        ) {
            start()

            assertTrue(assertNotNull(row("c2")).isNovel)
        }

    @Test
    fun `the index is the place in the source's own list and the label is the dock's`() =
        runSessionTest(
            // A newest first source: the reader sorts by number, the history keeps the source's own place.
            chapters =
                listOf(
                    testChapter("c4", "Chapter 4", 4.0),
                    testChapter("c3", "", 3.0),
                    testChapter("c2", "Chapter 2", 2.0),
                    testChapter("c1", "Chapter 1", 1.0),
                ),
        ) {
            start()
            send(ReaderEvent.NextChapter)
            settle()

            assertEquals(2, row("c2")?.chapterIndex)
            val third = assertNotNull(row("c3"))
            assertEquals(1, third.chapterIndex)
            assertEquals("Chapter 2", third.chapterLabel, "a blank name reads as Chapter N by the source's own order")
            assertEquals(state.chapter?.label, third.chapterLabel)
        }

    @Test
    fun `a rated title records its rating and a title with none records none`() {
        runSessionTest(details = testManga(MANGA, contentRating = ContentRating.Mature), rules = ContentRules(signedIn = true)) {
            start()

            assertEquals(ContentRating.Mature, row("c2")?.contentRating)
        }
        runSessionTest {
            start()

            assertNull(assertNotNull(row("c2")).contentRating)
        }
    }

    @Test
    fun `the rating follows every row of the visit`() =
        runSessionTest(details = testManga(MANGA, contentRating = ContentRating.Mature), rules = ContentRules(signedIn = true)) {
            start()
            send(ReaderEvent.NextChapter)
            settle()

            assertEquals(ContentRating.Mature, row("c2")?.contentRating)
            assertEquals(ContentRating.Mature, row("c3")?.contentRating)
        }

    @Test
    fun `incognito writes no row for any chapter of the visit`() =
        runSessionTest {
            fixture.incognito.set(true)
            start()
            moveTo(0.5)
            advance(5_000)
            send(ReaderEvent.NextChapter)
            settle()

            assertNull(row("c2"))
            assertNull(row("c3"))
            assertTrue(fixture.history.recordsFor(SERIES).isEmpty())
        }

    @Test
    fun `an always incognito source writes no row but still marks a finished chapter read`() =
        runSessionTest(source = testInstalled(SRC).copy(alwaysIncognito = true)) {
            start()
            send(ReaderEvent.NextChapter)
            settle()

            assertTrue(fixture.history.recordsFor(SERIES).isEmpty())
            assertEquals(listOf("read src:m1 c2"), fixture.readMarks.calls)
        }

    @Test
    fun `one row per chapter and a second write replaces it`() =
        runSessionTest {
            start()
            moveTo(0.2)
            advance(4_000)
            moveTo(0.6)
            advance(4_000)

            val rows = fixture.history.recordsFor(SERIES).filter { it.chapterId == "c2" }
            assertEquals(1, rows.size)
            assertEquals(0.6, rows.single().progressFraction)
        }

    @Test
    fun `reading a chapter again after leaving it writes its row again`() =
        runSessionTest {
            start()
            send(ReaderEvent.NextChapter)
            settle()
            send(ReaderEvent.PreviousChapter)
            settle()

            assertEquals("c2", chapterId)
            assertEquals(1, fixture.history.recordsFor(SERIES).count { it.chapterId == "c2" })
        }
}
