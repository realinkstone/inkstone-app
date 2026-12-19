package moe.boundless.feature.reader.sheets

import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.reader.ChapterOrder
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.ReaderSettings
import moe.boundless.data.library.ReadState
import moe.boundless.data.testing.testChapter
import moe.boundless.feature.reader.FAILURE
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderCommand
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.SERIES
import moe.boundless.feature.reader.chaptersOf
import moe.boundless.feature.reader.comicPages
import moe.boundless.feature.reader.platform.ReaderSeams
import moe.boundless.feature.reader.session.chapters.RecordingAccount
import moe.boundless.feature.reader.sheets.chapters.MarkReadUpTo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Opening a chapter from the sheet, Jump to Latest Chapter and Mark Read Up To Here. */
class ChapterSheetActionsTest {
    private val oldestFirst =
        ReaderSettings(comics = ComicReaderSettings(readingMode = ComicReadingMode.PagedLtr, chapterOrder = ChapterOrder.OldestFirst))

    private fun SheetsRig.landingPage(): Int? = (state.body as? ReaderBody.Comic)?.book?.landing?.page

    @Test
    fun `opening a chapter from the sheet closes it and shows that chapter`() =
        runSheetsTest(settings = oldestFirst) {
            start()
            openChapters()

            send(ReaderEvent.OpenChapterOf("c4"))

            assertNull(state.sheet)
            assertEquals("c4", chapterId)
            assertIs<ReaderBody.Comic>(state.body)
        }

    @Test
    fun `opening a chapter with a page lands on that page`() =
        runSheetsTest(settings = oldestFirst) {
            script.fallback = { comicPages(10) }
            start()
            openChapters()

            send(ReaderEvent.OpenChapterOf("c4", page = 6))

            assertNull(state.sheet)
            assertEquals("c4", chapterId)
            assertEquals(6, landingPage())
        }

    @Test
    fun `a page past the end of the chapter lands on its last page`() =
        runSheetsTest(settings = oldestFirst) {
            script.fallback = { comicPages(4) }
            start()
            openChapters()

            send(ReaderEvent.OpenChapterOf("c3", page = 99))

            assertEquals(3, landingPage())
        }

    @Test
    fun `a page of the chapter on screen is shown in place`() =
        runSheetsTest(settings = oldestFirst) {
            script.fallback = { comicPages(10) }
            start()
            openChapters()
            val loads = script.calls.size

            send(ReaderEvent.OpenChapterOf("c2", page = 5))

            assertNull(state.sheet)
            assertEquals(ReaderCommand.ShowPage("c2", 5), state.command?.command)
            assertEquals(loads, script.calls.size)
        }

    @Test
    fun `a chapter the list does not hold opens nothing but still closes the sheet`() =
        runSheetsTest(settings = oldestFirst) {
            start()
            openChapters()

            send(ReaderEvent.OpenChapterOf("nope"))

            assertNull(state.sheet)
            assertEquals("c2", chapterId)
        }

    @Test
    fun `jump to latest opens the true latest chapter whatever the search and the order`() =
        runSheetsTest(settings = ReaderSettings(comics = ComicReaderSettings(chapterOrder = ChapterOrder.NewestFirst))) {
            start()
            openChapters()
            send(ReaderEvent.SheetQuery("Chapter 1"))

            send(ReaderEvent.OpenChapterOf(assertNotNull(chapters.latestChapterId)))

            assertEquals("c5", chapterId)
            assertNull(state.sheet)
        }

    @Test
    fun `mark read up to here marks the chapters up to the open one and says how many`() =
        runSheetsTest(settings = oldestFirst) {
            start()
            openChapters()

            send(ReaderEvent.MarkReadUpTo("c2"))

            assertEquals(listOf("read src:m1 c1,c2"), readMarks.calls)
            assertEquals(listOf(true, true, false, false, false), chapters.rows.map { it.isRead })
            assertEquals(MarkReadUpTo.countText(2), state.message?.text)
            assertEquals(false, state.message?.isError)
        }

    @Test
    fun `mark read up to a row marks that row and the chapters before it`() =
        runSheetsTest(settings = oldestFirst) {
            readMarks.set(SERIES, ReadState(readChapterIds = setOf("c1", "c3")))
            start()
            openChapters()

            send(ReaderEvent.MarkReadUpTo("c4"))

            // Only the chapters not read yet are written, so a mark made by reading keeps its time.
            assertEquals(listOf("read src:m1 c2,c4"), readMarks.calls)
            assertEquals(MarkReadUpTo.countText(2), state.message?.text)
            assertEquals(listOf(true, true, true, true, false), chapters.rows.map { it.isRead })
        }

    @Test
    fun `mark read up to here keeps the sheet open`() =
        runSheetsTest(settings = oldestFirst) {
            start()
            openChapters()

            send(ReaderEvent.MarkReadUpTo("c2"))

            assertEquals(5, chapters.rows.size)
        }

    @Test
    fun `one chapter marked reads as a single chapter`() =
        runSheetsTest(settings = oldestFirst) {
            readMarks.set(SERIES, ReadState(readChapterIds = setOf("c1")))
            start()

            send(ReaderEvent.MarkReadUpTo("c2"))

            assertEquals("Marked 1 chapter read.", state.message?.text)
        }

    @Test
    fun `chapters that are all read already say so and write nothing`() =
        runSheetsTest(settings = oldestFirst) {
            readMarks.set(SERIES, ReadState(readChapterIds = setOf("c1", "c2")))
            start()

            send(ReaderEvent.MarkReadUpTo("c2"))

            assertEquals(emptyList(), readMarks.calls)
            assertEquals(MarkReadUpTo.ALREADY_READ, state.message?.text)
        }

    @Test
    fun `a refused write is a message with the store's words`() =
        runSheetsTest(settings = oldestFirst) {
            readMarks.failWith = FAILURE
            start()

            send(ReaderEvent.MarkReadUpTo("c2"))

            assertEquals(FAILURE.message, state.message?.text)
            assertEquals(true, state.message?.isError)
        }

    @Test
    fun `a chapter id the list repeats is marked once`() =
        runSheetsTest(
            chapters =
                listOf(
                    testChapter(id = "c1", name = "One", number = 1.0),
                    testChapter(id = "dup", name = "Two", number = 2.0),
                    testChapter(id = "dup", name = "Two again", number = 3.0),
                    testChapter(id = "c4", name = "Four", number = 4.0),
                ),
            settings = oldestFirst,
            opened = ChapterRef(SERIES, "c4"),
        ) {
            start()

            send(ReaderEvent.MarkReadUpTo("c4"))

            assertEquals(listOf("read src:m1 c1,dup,c4"), readMarks.calls)
        }

    @Test
    fun `a chapter the list does not hold marks nothing`() =
        runSheetsTest(settings = oldestFirst) {
            start()

            send(ReaderEvent.MarkReadUpTo("nope"))

            assertEquals(emptyList(), readMarks.calls)
            assertNull(state.message)
        }

    @Test
    fun `up to here follows reading order for a source that lists newest first`() =
        runSheetsTest(chapters = chaptersOf(5).reversed(), settings = oldestFirst) {
            start()

            send(ReaderEvent.MarkReadUpTo("c3"))

            assertEquals(listOf("read src:m1 c1,c2,c3"), readMarks.calls)
        }

    @Test
    fun `the account is told of each chapter newly marked`() {
        val account = RecordingAccount()
        runSheetsTest(settings = oldestFirst) {
            fixture.seams = ReaderSeams(account = account)
            readMarks.set(SERIES, ReadState(readChapterIds = setOf("c1")))
            start()

            send(ReaderEvent.MarkReadUpTo("c3"))

            assertEquals(listOf(ChapterRef(SERIES, "c2"), ChapterRef(SERIES, "c3")), account.finished)
        }
    }

    @Test
    fun `a failing account does not undo the marks`() {
        val account = RecordingAccount(failing = true)
        runSheetsTest(settings = oldestFirst) {
            fixture.seams = ReaderSeams(account = account)
            start()

            send(ReaderEvent.MarkReadUpTo("c2"))

            assertEquals(listOf("read src:m1 c1,c2"), readMarks.calls)
            assertEquals(MarkReadUpTo.countText(2), state.message?.text)
        }
    }

    @Test
    fun `the account is not told when the marks were refused`() {
        val account = RecordingAccount()
        runSheetsTest(settings = oldestFirst) {
            fixture.seams = ReaderSeams(account = account)
            readMarks.failWith = FAILURE
            start()

            send(ReaderEvent.MarkReadUpTo("c2"))

            assertTrue(account.finished.isEmpty())
        }
    }
}
