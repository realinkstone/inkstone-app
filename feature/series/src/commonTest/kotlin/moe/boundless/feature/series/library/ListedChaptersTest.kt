package moe.boundless.feature.series.library

import kotlinx.coroutines.flow.first
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceChapter
import moe.boundless.data.testing.testChapter
import moe.boundless.data.testing.testNewEntry
import moe.boundless.feature.series.MANGA_ID
import moe.boundless.feature.series.SERIES
import moe.boundless.feature.series.SOURCE_ID
import moe.boundless.feature.series.SeriesEvent
import moe.boundless.feature.series.SeriesFixture
import moe.boundless.feature.series.chaptersOf
import moe.boundless.feature.series.runSeriesTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What a saved title learns when the chapter list loads: the library total and the pruned read marks (design section 5.4). */
class ListedChaptersTest {
    private fun SeriesFixture.saved(
        known: Int? = null,
        newCount: Int = 0,
    ) {
        library.seed(testNewEntry(mangaId = MANGA_ID, sourceId = SOURCE_ID, known = known), newCount = newCount)
    }

    private suspend fun SeriesFixture.marks() = readMarks.observe(SERIES).first()

    // The library

    @Test
    fun `a saved title is told the chapter total once after the list`() =
        runSeriesTest(settle = false) {
            saved()
            settle()

            assertEquals(listOf(SERIES to 30), libraryCalls.viewed)
        }

    @Test
    fun `a title that is not saved is told nothing`() =
        runSeriesTest {
            assertTrue(libraryCalls.viewed.isEmpty())
            assertTrue(readMarks.calls.isEmpty())
        }

    @Test
    fun `the first total is a quiet baseline and clears the new chapters`() =
        runSeriesTest(settle = false) {
            saved(known = null, newCount = 2)
            settle()

            val entry = library.get(SERIES)
            assertEquals(30, entry?.knownChapterCount)
            assertEquals(0, entry?.newChapterCount)
        }

    @Test
    fun `a longer list raises the total and is never news`() =
        runSeriesTest(settle = false) {
            saved(known = 20, newCount = 3)
            settle()

            val entry = library.get(SERIES)
            assertEquals(30, entry?.knownChapterCount)
            assertEquals(0, entry?.newChapterCount)
        }

    @Test
    fun `a shorter list leaves the total alone`() =
        runSeriesTest(chapters = chaptersOf(5), settle = false) {
            saved(known = 20, newCount = 1)
            settle()

            val entry = library.get(SERIES)
            assertEquals(20, entry?.knownChapterCount)
            assertEquals(0, entry?.newChapterCount)
        }

    @Test
    fun `a refresh tells the library again with the new count`() {
        var chapters = chaptersOf(10)
        runSeriesTest(prepare = { chaptersHandler = { Outcome.Success(chapters) } }, settle = false) {
            saved()
            settle()
            assertEquals(listOf(SERIES to 10), libraryCalls.viewed)

            chapters = chaptersOf(12)
            send(SeriesEvent.Refresh)

            assertEquals(listOf(SERIES to 10, SERIES to 12), libraryCalls.viewed)
            assertEquals(12, library.get(SERIES)?.knownChapterCount)
        }
    }

    @Test
    fun `a retry of the chapter list tells the library`() {
        var answer: Outcome<List<SourceChapter>> = Outcome.Failure(AppError.Network("offline"))
        runSeriesTest(prepare = { chaptersHandler = { answer } }, settle = false) {
            saved()
            settle()
            assertTrue(libraryCalls.viewed.isEmpty())

            answer = Outcome.Success(chaptersOf(7))
            send(SeriesEvent.Retry)

            assertEquals(listOf(SERIES to 7), libraryCalls.viewed)
        }
    }

    @Test
    fun `a list that failed tells the library nothing`() =
        runSeriesTest(prepare = { chaptersHandler = { Outcome.Failure(AppError.Network("offline")) } }, settle = false) {
            saved()
            settle()

            assertTrue(libraryCalls.viewed.isEmpty())
            assertTrue(readMarks.calls.isEmpty())
        }

    @Test
    fun `the count is the chapters kept when a source repeats an id`() =
        runSeriesTest(
            chapters =
                listOf(
                    testChapter(id = "a", number = 1.0),
                    testChapter(id = "a", number = 1.0),
                    testChapter(id = "b", number = 2.0),
                ),
            settle = false,
        ) {
            saved()
            settle()

            assertEquals(listOf(SERIES to 2), libraryCalls.viewed)
        }

    @Test
    fun `a title saved from this page is told the total again when the list reloads`() {
        runSeriesTest {
            send(SeriesEvent.ToggleLibrary)
            assertTrue(libraryCalls.viewed.isEmpty())

            send(SeriesEvent.Refresh)

            assertEquals(listOf(SERIES to 30), libraryCalls.viewed)
        }
    }

    // The read marks

    @Test
    fun `the marks of chapters the source dropped are pruned for a saved title`() =
        runSeriesTest(chapters = chaptersOf(5), settle = false) {
            saved()
            readMarks.set(SERIES, readState(read = setOf("c1", "c2", "gone")))
            settle()

            assertEquals(listOf("prune src:m1"), readMarks.calls)
            assertEquals(
                setOf("c1", "c2"),
                state.chapters.rows
                    .filter { it.isRead }
                    .map { it.id }
                    .toSet(),
            )
        }

    @Test
    fun `a list far shorter than the title has shown keeps every read mark`() =
        runSeriesTest(chapters = chaptersOf(5), settle = false) {
            saved(known = 30)
            readMarks.set(SERIES, readState(read = setOf("c1", "c20", "c29")))
            settle()

            assertEquals(setOf("c1", "c20", "c29"), marks().readChapterIds)
        }

    @Test
    fun `the marks of a title that is not saved are kept`() =
        runSeriesTest(chapters = chaptersOf(5), settle = false) {
            readMarks.set(SERIES, readState(read = setOf("c1", "gone")))
            settle()

            assertTrue(readMarks.calls.isEmpty())
        }

    @Test
    fun `an empty list prunes nothing`() =
        runSeriesTest(chapters = emptyList<SourceChapter>(), settle = false) {
            saved(known = 5)
            readMarks.set(SERIES, readState(read = setOf("c1", "c2")))
            settle()

            assertEquals(listOf("prune src:m1"), readMarks.calls)
            assertEquals(setOf("c1", "c2"), marks().readChapterIds)
            assertEquals(5, library.get(SERIES)?.knownChapterCount)
            assertEquals(listOf(SERIES to 0), libraryCalls.viewed)
        }

    @Test
    fun `a refresh prunes again`() {
        var chapters = chaptersOf(5)
        runSeriesTest(prepare = { chaptersHandler = { Outcome.Success(chapters) } }, settle = false) {
            saved()
            readMarks.set(SERIES, readState(read = setOf("c1", "c5")))
            settle()
            assertEquals(setOf("c1", "c5"), marks().readChapterIds)

            chapters = chaptersOf(4)
            send(SeriesEvent.Refresh)

            assertEquals(listOf("prune src:m1", "prune src:m1"), readMarks.calls)
            assertEquals(setOf("c1"), marks().readChapterIds)
        }
    }

    // Failures

    @Test
    fun `a failing library or marks store shows no message`() =
        runSeriesTest(settle = false) {
            saved()
            readMarks.failWith = AppError.Storage("marks")
            settle()
            library.failWith = AppError.Storage("library")
            send(SeriesEvent.Refresh)

            assertNull(state.message)
            assertNull(state.chapters.error)
        }
}
