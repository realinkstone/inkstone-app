package moe.boundless.feature.series.library

import kotlinx.coroutines.CompletableDeferred
import moe.boundless.core.common.AppError
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceMedium
import moe.boundless.data.library.ReadOrigin
import moe.boundless.data.testing.testChapter
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testManga
import moe.boundless.feature.series.MANGA_ID
import moe.boundless.feature.series.SERIES
import moe.boundless.feature.series.SOURCE_ID
import moe.boundless.feature.series.SeriesEvent
import moe.boundless.feature.series.SeriesFixture
import moe.boundless.feature.series.SeriesPhase
import moe.boundless.feature.series.chaptersOf
import moe.boundless.feature.series.holdChaptersUntil
import moe.boundless.feature.series.runSeriesTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The read mark events of the series page: one chapter, up to a chapter, all read, all unread (design section 5.4). */
class ReadMarkEventsTest {
    private val failed = AppError.Storage("The read marks could not be saved.")

    private fun SeriesFixture.readRows(): Set<String> =
        state.chapters.rows
            .filter { it.isRead }
            .map { it.id }
            .toSet()

    private val repeated =
        listOf(testChapter(id = "a", number = 1.0), testChapter(id = "a", number = 1.0), testChapter(id = "b", number = 2.0))

    private fun ids(range: IntRange): Set<String> = range.map { "c$it" }.toSet()

    // One chapter

    @Test
    fun `marking a chapter read writes one manual mark and the row follows`() =
        runSeriesTest {
            send(SeriesEvent.SetChapterRead("c5", read = true))

            assertEquals(listOf("read src:m1 c5"), readMarks.calls)
            assertEquals(listOf(ReadOrigin.Manual), markCalls.origins)
            assertEquals(setOf("c5"), readRows())
            assertNull(state.message)
        }

    @Test
    fun `marking a chapter unread removes the mark and the row follows`() =
        runSeriesTest {
            readMarks.set(SERIES, readState(read = ids(1..3)))
            settle()

            send(SeriesEvent.SetChapterRead("c2", read = false))

            assertEquals(listOf("unread src:m1 c2"), readMarks.calls)
            assertEquals(setOf("c1", "c3"), readRows())
        }

    @Test
    fun `marking a chapter the list does not hold does nothing`() =
        runSeriesTest {
            send(SeriesEvent.SetChapterRead("nope", read = true))
            send(SeriesEvent.SetChapterRead("nope", read = false))

            assertTrue(readMarks.calls.isEmpty())
        }

    @Test
    fun `a chapter the filters hide can still be marked`() =
        runSeriesTest {
            send(SeriesEvent.SearchChapters("12"))
            assertEquals(listOf("c12"), state.chapters.rows.map { it.id })

            send(SeriesEvent.SetChapterRead("c3", read = true))

            assertEquals(listOf("read src:m1 c3"), readMarks.calls)
        }

    @Test
    fun `marking a chapter that is already read changes nothing`() =
        runSeriesTest {
            readMarks.set(SERIES, readState(read = setOf("c2")))
            settle()

            send(SeriesEvent.SetChapterRead("c2", read = true))

            assertEquals(setOf("c2"), readRows())
            assertNull(state.message)
        }

    // Several chapters

    @Test
    fun `several chapters marked read are one write of manual marks and the rows follow`() =
        runSeriesTest {
            send(SeriesEvent.SetChaptersRead(listOf("c5", "c3", "c3"), read = true))

            assertEquals(listOf("read src:m1 c5,c3"), readMarks.calls)
            assertEquals(listOf(ReadOrigin.Manual), markCalls.origins)
            assertEquals(setOf("c3", "c5"), readRows())
            assertNull(state.message)
        }

    @Test
    fun `several chapters marked unread are one write`() =
        runSeriesTest {
            readMarks.set(SERIES, readState(read = ids(1..4)))
            settle()

            send(SeriesEvent.SetChaptersRead(listOf("c2", "c4"), read = false))

            assertEquals(listOf("unread src:m1 c2,c4"), readMarks.calls)
            assertEquals(setOf("c1", "c3"), readRows())
        }

    @Test
    fun `a pick of several leaves out the chapters the list does not hold and writes nothing for none`() =
        runSeriesTest {
            send(SeriesEvent.SetChaptersRead(listOf("nope", "c2"), read = true))
            send(SeriesEvent.SetChaptersRead(listOf("nope"), read = true))
            send(SeriesEvent.SetChaptersRead(emptyList(), read = false))

            assertEquals(listOf("read src:m1 c2"), readMarks.calls)
        }

    @Test
    fun `chapters the filters hide can still be marked together`() =
        runSeriesTest {
            send(SeriesEvent.SearchChapters("12"))

            send(SeriesEvent.SetChaptersRead(listOf("c3", "c4"), read = true))

            assertEquals(listOf("read src:m1 c3,c4"), readMarks.calls)
        }

    @Test
    fun `a pick of several does nothing before the page is ready`() =
        runSeriesTest(settle = false) {
            send(SeriesEvent.SetChaptersRead(listOf("c1"), read = true))

            assertTrue(readMarks.calls.isEmpty())
        }

    // Up to here

    @Test
    fun `mark up to here on a newest first list marks the chapter and every chapter before it`() =
        runSeriesTest(chapters = chaptersOf(10)) {
            assertEquals("c10", rowIds.first())

            send(SeriesEvent.MarkReadUpTo("c4"))

            assertEquals(listOf("read src:m1 c1,c2,c3,c4"), readMarks.calls)
            assertEquals(listOf(ReadOrigin.Manual), markCalls.origins)
            assertEquals(ids(1..4), readRows())
        }

    @Test
    fun `mark up to here goes by number when the source lists newest first`() =
        runSeriesTest(chapters = chaptersOf(6).reversed()) {
            send(SeriesEvent.MarkReadUpTo("c3"))

            assertEquals(listOf("read src:m1 c1,c2,c3"), readMarks.calls)
        }

    @Test
    fun `mark up to here on the first chapter marks only that chapter`() =
        runSeriesTest {
            send(SeriesEvent.MarkReadUpTo("c1"))

            assertEquals(listOf("read src:m1 c1"), readMarks.calls)
        }

    @Test
    fun `mark up to here on a repeated number keeps the source order of the tie`() =
        runSeriesTest(
            chapters =
                listOf(
                    testChapter(id = "a", number = 2.0),
                    testChapter(id = "b", number = 2.0),
                    testChapter(id = "c", number = 1.0),
                    testChapter(id = "d", number = 3.0),
                ),
        ) {
            send(SeriesEvent.MarkReadUpTo("a"))
            send(SeriesEvent.MarkReadUpTo("b"))

            assertEquals(listOf("read src:m1 c,a", "read src:m1 c,a,b"), readMarks.calls)
        }

    @Test
    fun `mark up to here on a novel goes lower to higher by number whatever order the source gave`() {
        val novel =
            listOf(
                testChapter(id = "c3", number = 3.0),
                testChapter(id = "c1", number = 1.0),
                testChapter(id = "c2", number = 2.0),
                testChapter(id = "c4", number = 4.0),
            )
        runSeriesTest(chapters = novel, sources = listOf(testInstalled(id = SOURCE_ID, medium = SourceMedium.Novel))) {
            send(SeriesEvent.MarkReadUpTo("c1"))
            send(SeriesEvent.MarkReadUpTo("c4"))

            assertEquals(listOf("read src:m1 c1", "read src:m1 c1,c2,c3,c4"), readMarks.calls)
        }
    }

    @Test
    fun `mark up to here marks the chapters the filters hide as well`() =
        runSeriesTest {
            send(SeriesEvent.SearchChapters("29"))
            assertEquals(listOf("c29"), state.chapters.rows.map { it.id })

            send(SeriesEvent.MarkReadUpTo("c3"))

            assertEquals(listOf("read src:m1 c1,c2,c3"), readMarks.calls)
        }

    @Test
    fun `mark up to here on a chapter the list does not hold does nothing`() =
        runSeriesTest {
            send(SeriesEvent.MarkReadUpTo("nope"))

            assertTrue(readMarks.calls.isEmpty())
        }

    // All read, all unread

    @Test
    fun `mark all read marks every chapter the list holds`() =
        runSeriesTest(chapters = chaptersOf(5)) {
            send(SeriesEvent.MarkAllRead)

            assertEquals(listOf("read src:m1 c1,c2,c3,c4,c5"), readMarks.calls)
            assertEquals(listOf(ReadOrigin.Manual), markCalls.origins)
            assertEquals(ids(1..5), readRows())
        }

    @Test
    fun `mark all read marks the chapters a search hides as well`() =
        runSeriesTest(chapters = chaptersOf(4)) {
            send(SeriesEvent.SearchChapters("zzz"))
            assertTrue(state.chapters.rows.isEmpty())

            send(SeriesEvent.MarkAllRead)

            assertEquals(listOf("read src:m1 c1,c2,c3,c4"), readMarks.calls)
        }

    @Test
    fun `mark all read lists a repeated chapter id once`() =
        runSeriesTest(chapters = repeated) {
            send(SeriesEvent.MarkAllRead)

            assertEquals(listOf("read src:m1 a,b"), readMarks.calls)
        }

    @Test
    fun `mark all read on a list with no chapters does nothing`() =
        runSeriesTest(chapters = emptyList<SourceChapter>()) {
            send(SeriesEvent.MarkAllRead)

            assertTrue(readMarks.calls.isEmpty())
        }

    @Test
    fun `mark all unread clears every mark of the title`() =
        runSeriesTest(chapters = chaptersOf(5)) {
            readMarks.set(SERIES, readState(read = ids(1..4) + "gone"))
            settle()
            assertEquals(ids(1..4), readRows())

            send(SeriesEvent.MarkAllUnread)

            assertEquals(listOf("unreadAll src:m1"), readMarks.calls)
            assertTrue(readRows().isEmpty())
        }

    @Test
    fun `mark all unread works while a search hides every row`() =
        runSeriesTest(chapters = chaptersOf(3)) {
            readMarks.set(SERIES, readState(read = ids(1..3)))
            settle()
            send(SeriesEvent.SearchChapters("zzz"))

            send(SeriesEvent.MarkAllUnread)

            assertEquals(listOf("unreadAll src:m1"), readMarks.calls)
        }

    // Failures

    @Test
    fun `a failed mark is a message and the rows stay as they were`() =
        runSeriesTest {
            readMarks.failWith = failed

            send(SeriesEvent.SetChapterRead("c5", read = true))

            assertEquals("The read marks could not be saved.", state.message?.text)
            assertEquals(true, state.message?.isError)
            assertTrue(readRows().isEmpty())
        }

    @Test
    fun `a failed unmark is a message and the mark stays`() =
        runSeriesTest {
            readMarks.set(SERIES, readState(read = setOf("c5")))
            settle()
            readMarks.failWith = failed

            send(SeriesEvent.SetChapterRead("c5", read = false))

            assertEquals("The read marks could not be saved.", state.message?.text)
            assertEquals(setOf("c5"), readRows())
        }

    @Test
    fun `a failed mark up to here is a message`() =
        runSeriesTest {
            readMarks.failWith = failed

            send(SeriesEvent.MarkReadUpTo("c4"))

            assertEquals("The read marks could not be saved.", state.message?.text)
            assertTrue(readRows().isEmpty())
        }

    @Test
    fun `a failed mark all read is a message`() =
        runSeriesTest {
            readMarks.failWith = failed

            send(SeriesEvent.MarkAllRead)

            assertEquals("The read marks could not be saved.", state.message?.text)
            assertTrue(readRows().isEmpty())
        }

    @Test
    fun `a failed mark all unread is a message and the marks stay`() =
        runSeriesTest {
            readMarks.set(SERIES, readState(read = ids(1..3)))
            settle()
            readMarks.failWith = failed

            send(SeriesEvent.MarkAllUnread)

            assertEquals("The read marks could not be saved.", state.message?.text)
            assertEquals(ids(1..3), readRows())
        }

    @Test
    fun `a message of a failed mark is cleared by its id`() =
        runSeriesTest {
            readMarks.failWith = failed
            send(SeriesEvent.MarkAllRead)
            val message = state.message

            send(SeriesEvent.MessageShown(message!!.id))

            assertNull(state.message)
        }

    // The screen going away

    @Test
    fun `leaving the screen while a mark is written finishes it and publishes nothing`() {
        val gate = CompletableDeferred<Unit>()
        runSeriesTest {
            markCalls.gate = gate
            send(SeriesEvent.MarkAllRead)
            val last = state

            leave()
            gate.complete(Unit)
            settle()

            assertEquals(1, readMarks.calls.size)
            assertSame(last, state)
        }
    }

    @Test
    fun `leaving the screen while a mark fails publishes no message`() {
        val gate = CompletableDeferred<Unit>()
        runSeriesTest {
            markCalls.gate = gate
            readMarks.failWith = failed
            send(SeriesEvent.MarkReadUpTo("c3"))
            val last = state

            leave()
            gate.complete(Unit)
            settle()

            assertSame(last, state)
            assertNull(state.message)
        }
    }

    // A page that shows no list

    @Test
    fun `a title the rules hide takes no marks`() =
        runSeriesTest(
            details = testManga(mangaId = MANGA_ID, contentRating = ContentRating.Mature),
            rules = ContentRules(ContentSettings(matureAction = ContentAction.Hide)),
        ) {
            assertEquals(SeriesPhase.Blocked, state.phase)

            send(SeriesEvent.SetChapterRead("c1", read = true))
            send(SeriesEvent.MarkReadUpTo("c3"))
            send(SeriesEvent.MarkAllRead)
            send(SeriesEvent.MarkAllUnread)

            assertTrue(readMarks.calls.isEmpty())
        }

    @Test
    fun `a page whose source is gone takes no marks`() =
        runSeriesTest(sources = emptyList()) {
            send(SeriesEvent.MarkAllRead)
            send(SeriesEvent.MarkAllUnread)

            assertTrue(readMarks.calls.isEmpty())
        }

    @Test
    fun `a page that has not listed its chapters yet takes no chapter marks`() {
        val gate = CompletableDeferred<Unit>()
        runSeriesTest(prepare = { holdChaptersUntil(gate) }) {
            send(SeriesEvent.SetChapterRead("c1", read = true))
            send(SeriesEvent.MarkReadUpTo("c3"))
            send(SeriesEvent.MarkAllRead)

            assertTrue(readMarks.calls.isEmpty())
            assertFalse(state.chapters.rows.any { it.isRead })
            gate.complete(Unit)
        }
    }
}
