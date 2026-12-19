package moe.boundless.feature.reader.sheets

import moe.boundless.core.common.ErrorKind
import moe.boundless.core.common.Outcome
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.reader.ChapterOrder
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.ReaderSettings
import moe.boundless.data.library.ReadState
import moe.boundless.data.testing.testChapter
import moe.boundless.feature.reader.ChapterPagesState
import moe.boundless.feature.reader.ChapterSheetTab
import moe.boundless.feature.reader.FAILURE
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderProgress
import moe.boundless.feature.reader.SERIES
import moe.boundless.feature.reader.SRC
import moe.boundless.feature.reader.chaptersOf
import moe.boundless.feature.reader.comicPages
import moe.boundless.feature.reader.platform.DownloadedPages
import moe.boundless.feature.reader.platform.ReaderSeams
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val OLDEST_FIRST_PAGED =
    ReaderSettings(comics = ComicReaderSettings(readingMode = ComicReadingMode.PagedLtr, chapterOrder = ChapterOrder.OldestFirst))

private fun SheetsRig.showPages() = send(ReaderEvent.SheetTab(ChapterSheetTab.Pages))

private fun SheetsRig.answer(
    call: PagesCall,
    content: ChapterContent,
) {
    call.answer.complete(Outcome.Success(content))
    settle()
}

private fun SheetsRig.ready(): ChapterPagesState.Ready = assertIs<ChapterPagesState.Ready>(pages.state)

/** The Pages tab of the chapter sheet: any chapter's pages, the stepper over the listed chapters, and every state it shows. */
class ChapterSheetPagesTest {
    @Test
    fun `nothing loads until the tab is shown`() =
        runSheetsTest(settings = OLDEST_FIRST_PAGED) {
            start()
            val loads = script.calls.size

            val sheet = openChapters()

            assertEquals(ChapterSheetTab.Chapters, sheet.tab)
            assertNull(sheet.pages)
            assertEquals(loads, script.calls.size)
        }

    @Test
    fun `showing the tab loads the chapter on screen once`() =
        runSheetsTest(settings = OLDEST_FIRST_PAGED) {
            start()
            script.calls.clear()
            script.held += "c2"
            openChapters()

            showPages()

            assertEquals(ChapterSheetTab.Pages, chapters.tab)
            assertEquals("c2", pages.chapterId)
            assertEquals(ChapterPagesState.Loading, pages.state)
            assertEquals(listOf("c2" to false), script.calls.map { it.chapterId to it.bypassCache })

            answer(script.calls.single(), comicPages(5))

            assertEquals(5, ready().pages.size)
            assertEquals(1, script.calls.size)
        }

    @Test
    fun `showing the tab again does not load an answered chapter again`() =
        runSheetsTest(settings = OLDEST_FIRST_PAGED) {
            start()
            script.calls.clear()
            openChapters()
            showPages()
            send(ReaderEvent.SheetTab(ChapterSheetTab.Chapters))

            showPages()

            assertEquals(1, script.calls.size)
        }

    @Test
    fun `the pages are references to the source with its headers`() =
        runSheetsTest(settings = OLDEST_FIRST_PAGED) {
            start()
            openChapters()

            showPages()

            val headers = mapOf("Referer" to "https://example.com/")
            val expected = List(3) { ImageRef("https://cdn.example.com/p$it.jpg", SRC, headers) }
            assertEquals(expected, ready().pages)
        }

    @Test
    fun `a scrambled chapter is marked scrambled`() =
        runSheetsTest(settings = OLDEST_FIRST_PAGED) {
            script.fallback = { comicPages(2).copy(scrambled = true) }
            start()
            openChapters()

            showPages()

            assertTrue(ready().pages.all { it.scrambled })
        }

    @Test
    fun `the open page is marked for the open chapter only`() =
        runSheetsTest(settings = OLDEST_FIRST_PAGED) {
            script.fallback = { comicPages(5) }
            start()
            progressIs(ReaderProgress(fraction = 0.5, page = 2, pageCount = 5, cellCount = 5))
            openChapters()

            showPages()
            assertEquals(2, ready().currentPage)

            send(ReaderEvent.SheetStepPages(forward = true))
            assertEquals("c3", pages.chapterId)
            assertNull(ready().currentPage)

            send(ReaderEvent.SheetStepPages(forward = false))
            assertEquals(2, ready().currentPage)
        }

    @Test
    fun `a page the view has not landed on yet is the open page`() =
        runSheetsTest(settings = OLDEST_FIRST_PAGED, opened = ChapterRef(SERIES, "c3")) {
            script.fallback = { comicPages(6) }
            start()
            openChapters()
            send(ReaderEvent.OpenChapterOf("c4", page = 4))
            // The view has not placed the landing yet, so the page being read is the one it is about to show.
            openChapters()

            showPages()

            assertEquals("c4", pages.chapterId)
            assertEquals(4, ready().currentPage)
        }

    @Test
    fun `a long strip names the page from the share of the chapter`() =
        runSheetsTest(settings = STRIP) {
            script.fallback = { comicPages(10) }
            start()
            progressIs(ReaderProgress(fraction = 0.5))
            openChapters()

            showPages()

            assertEquals(5, ready().currentPage)
        }

    @Test
    fun `the top of a long strip is the first page`() =
        runSheetsTest(settings = STRIP) {
            script.fallback = { comicPages(10) }
            start()
            openChapters()

            showPages()

            assertEquals(0, ready().currentPage)
        }

    @Test
    fun `the end of a long strip is the last page`() =
        runSheetsTest(settings = STRIP) {
            script.fallback = { comicPages(10) }
            start()
            progressIs(ReaderProgress(fraction = 1.0))
            openChapters()

            showPages()

            assertEquals(9, ready().currentPage)
        }

    @Test
    fun `a text chapter says it is text`() =
        runSheetsTest(settings = OLDEST_FIRST_PAGED) {
            start()
            script.answers["c3"] = ChapterContent(emptyList(), null, "Once upon a time")
            openChapters()
            showPages()

            send(ReaderEvent.SheetStepPages(forward = true))

            assertEquals(ChapterPagesState.Text, pages.state)
        }

    @Test
    fun `a chapter with nothing in it says it has no pages`() =
        runSheetsTest(settings = OLDEST_FIRST_PAGED) {
            start()
            script.answers["c3"] = ChapterContent(emptyList(), null, "  ")
            openChapters()
            showPages()

            send(ReaderEvent.SheetStepPages(forward = true))

            assertEquals(ChapterPagesState.Empty, pages.state)
        }

    @Test
    fun `an early access chapter with no pages shows when it unlocks`() =
        runSheetsTest(
            chapters =
                listOf(
                    testChapter(id = "c1", name = "Chapter 1", number = 1.0),
                    testChapter(id = "c2", name = "Chapter 2", number = 2.0),
                    testChapter(id = "c3", name = "Chapter 3 (Locked, unlocks in 5h 3m)", number = 3.0),
                ),
            settings = OLDEST_FIRST_PAGED,
        ) {
            script.answers["c3"] = ChapterContent(emptyList(), null, null)
            start()
            openChapters()
            showPages()

            send(ReaderEvent.SheetStepPages(forward = true))

            val now = fixture.clock.now().toEpochMilliseconds()
            assertEquals(ChapterPagesState.Locked(now + (5 * 60 + 3) * 60_000L), pages.state)
            assertEquals("Chapter 3", pages.label)
        }

    @Test
    fun `a countdown that cannot be read is an empty chapter`() =
        runSheetsTest(
            chapters =
                listOf(
                    testChapter(id = "c1", name = "Chapter 1", number = 1.0),
                    testChapter(id = "c2", name = "Chapter 2", number = 2.0),
                    testChapter(id = "c3", name = "Chapter 3 (Locked, unlocks in a while)", number = 3.0),
                ),
            settings = OLDEST_FIRST_PAGED,
        ) {
            script.answers["c3"] = ChapterContent(emptyList(), null, null)
            start()
            openChapters()
            showPages()

            send(ReaderEvent.SheetStepPages(forward = true))

            assertEquals(ChapterPagesState.Empty, pages.state)
        }

    @Test
    fun `a failed chapter shows the error`() =
        runSheetsTest(settings = OLDEST_FIRST_PAGED) {
            start()
            script.failing += "c3"
            openChapters()
            showPages()

            send(ReaderEvent.SheetStepPages(forward = true))

            val failed = assertIs<ChapterPagesState.Failed>(pages.state)
            assertEquals(FAILURE.message, failed.error.message)
            assertEquals(ErrorKind.Network, failed.error.kind)
        }

    @Test
    fun `retry asks again past the cache`() =
        runSheetsTest(settings = OLDEST_FIRST_PAGED) {
            start()
            script.calls.clear()
            script.failing += "c2"
            openChapters()
            showPages()
            assertIs<ChapterPagesState.Failed>(pages.state)

            script.failing.clear()
            script.held += "c2"
            send(ReaderEvent.SheetRetryPages)

            assertEquals(ChapterPagesState.Loading, pages.state)
            assertEquals(listOf(false, true), script.calls.map { it.bypassCache })

            answer(script.calls.last(), comicPages(4))

            assertEquals(4, ready().pages.size)
        }

    @Test
    fun `a chapter that failed is asked again when the tab comes back to it`() =
        runSheetsTest(settings = OLDEST_FIRST_PAGED) {
            start()
            script.failing += "c3"
            openChapters()
            showPages()
            send(ReaderEvent.SheetStepPages(forward = true))
            assertIs<ChapterPagesState.Failed>(pages.state)

            send(ReaderEvent.SheetStepPages(forward = false))
            script.failing.clear()
            send(ReaderEvent.SheetStepPages(forward = true))

            assertEquals(3, ready().pages.size)
            assertEquals(2, script.callsFor("c3").size)
        }

    @Test
    fun `an answered chapter is kept when the tab steps away and back`() =
        runSheetsTest(settings = OLDEST_FIRST_PAGED) {
            start()
            openChapters()
            showPages()
            send(ReaderEvent.SheetStepPages(forward = true))
            send(ReaderEvent.SheetStepPages(forward = false))

            assertEquals("c2", pages.chapterId)
            assertEquals(1, script.callsFor("c3").size)
            // The open of the reader asked for c2 once and the tab once: stepping back asked for nothing more.
            assertEquals(2, script.callsFor("c2").size)
        }

    @Test
    fun `the stepper walks the listed chapters and stops at both ends`() =
        runSheetsTest(settings = OLDEST_FIRST_PAGED, opened = ChapterRef(SERIES, "c1")) {
            start()
            script.calls.clear()
            openChapters()
            showPages()
            assertEquals("c1", pages.chapterId)
            assertEquals(1, pages.position)
            assertEquals(5, pages.count)
            assertNull(pages.previousId)
            assertEquals("c2", pages.nextId)

            send(ReaderEvent.SheetStepPages(forward = false))
            assertEquals("c1", pages.chapterId)
            assertEquals(1, script.calls.size)

            send(ReaderEvent.SheetStepPages(forward = true))
            assertEquals("c2", pages.chapterId)
            assertEquals(2, pages.position)
            assertEquals("c1", pages.previousId)
            assertEquals("c3", pages.nextId)

            repeat(3) { send(ReaderEvent.SheetStepPages(forward = true)) }
            assertEquals("c5", pages.chapterId)
            assertEquals(5, pages.position)
            assertNull(pages.nextId)
            val loads = script.calls.size

            send(ReaderEvent.SheetStepPages(forward = true))
            assertEquals("c5", pages.chapterId)
            assertEquals(loads, script.calls.size)
        }

    @Test
    fun `the stepper ignores hide read and the search`() =
        runSheetsTest(settings = OLDEST_FIRST_PAGED, opened = ChapterRef(SERIES, "c3")) {
            readMarks.set(SERIES, ReadState(readChapterIds = setOf("c1", "c2")))
            chapterList.setHideRead(true)
            start()
            openChapters()
            assertEquals(listOf("c3", "c4", "c5"), rowIds)
            send(ReaderEvent.SheetQuery("Chapter 5"))
            assertEquals(listOf("c5"), rowIds)

            showPages()

            assertEquals("c3", pages.chapterId)
            assertEquals(3, pages.position)
            assertEquals(5, pages.count)
            assertEquals("c2", pages.previousId)
            assertEquals("c4", pages.nextId)
        }

    @Test
    fun `the stepper counts around a chapter that merging left out`() =
        runSheetsTest(
            chapters =
                listOf(
                    testChapter(id = "a", name = "One", number = 1.0),
                    testChapter(id = "b1", name = "Two first", number = 2.0),
                    testChapter(id = "b2", name = "Two second", number = 2.0),
                    testChapter(id = "c", name = "Three", number = 3.0),
                ),
            settings =
                ReaderSettings(
                    comics =
                        ComicReaderSettings(
                            readingMode = ComicReadingMode.PagedLtr,
                            chapterOrder = ChapterOrder.OldestFirst,
                            skipDuplicatedChapters = true,
                        ),
                ),
            // The chapter opened bypasses the skip rule, so the reader's list holds both releases of number 2.
            opened = ChapterRef(SERIES, "b1"),
        ) {
            start()
            openChapters()
            assertEquals(listOf("a", "b2", "c"), rowIds)

            showPages()

            assertEquals("b1", pages.chapterId)
            assertEquals(1, pages.position)
            assertEquals(3, pages.count)
            assertEquals("a", pages.previousId)
            assertEquals("b2", pages.nextId)

            send(ReaderEvent.SheetStepPages(forward = true))

            assertEquals("b2", pages.chapterId)
            assertEquals(2, pages.position)
            assertEquals("c", pages.nextId)
        }

    @Test
    fun `a chapter list that repeats an id steps through it once`() =
        runSheetsTest(
            chapters =
                listOf(
                    testChapter(id = "c1", name = "One", number = 1.0),
                    testChapter(id = "dup", name = "Two", number = 2.0),
                    testChapter(id = "dup", name = "Two again", number = 3.0),
                    testChapter(id = "c4", name = "Four", number = 4.0),
                ),
            settings = OLDEST_FIRST_PAGED,
            opened = ChapterRef(SERIES, "c1"),
        ) {
            start()
            openChapters()
            showPages()
            assertEquals(3, pages.count)

            send(ReaderEvent.SheetStepPages(forward = true))
            assertEquals("dup", pages.chapterId)
            assertEquals("c4", pages.nextId)

            send(ReaderEvent.SheetStepPages(forward = true))
            assertEquals("c4", pages.chapterId)
            assertEquals(3, pages.position)
        }

    @Test
    fun `a slow answer for a chapter left behind never replaces the one on screen`() =
        runSheetsTest(settings = OLDEST_FIRST_PAGED, opened = ChapterRef(SERIES, "c1")) {
            start()
            script.calls.clear()
            script.held += "c2"
            openChapters()
            showPages()
            send(ReaderEvent.SheetStepPages(forward = true))
            val slow = script.callsFor("c2").single()
            assertEquals(ChapterPagesState.Loading, pages.state)

            script.held.clear()
            script.answers["c3"] = comicPages(5)
            send(ReaderEvent.SheetStepPages(forward = true))
            assertEquals("c3", pages.chapterId)
            assertEquals(5, ready().pages.size)

            answer(slow, comicPages(2))

            // The slow answer is for c2, which the tab left: c3 stays as it was.
            assertEquals("c3", pages.chapterId)
            assertEquals(5, ready().pages.size)

            // It is kept for c2, so stepping back shows it with no new request.
            val loads = script.calls.size
            send(ReaderEvent.SheetStepPages(forward = false))
            assertEquals("c2", pages.chapterId)
            assertEquals(2, ready().pages.size)
            assertEquals(loads, script.calls.size)
        }

    @Test
    fun `an older request for a chapter never replaces the newer one`() =
        runSheetsTest(settings = OLDEST_FIRST_PAGED) {
            start()
            script.calls.clear()
            script.held += "c2"
            openChapters()
            showPages()
            send(ReaderEvent.SheetRetryPages)
            val (older, newer) = script.callsFor("c2")
            assertEquals(listOf(false, true), listOf(older.bypassCache, newer.bypassCache))

            answer(newer, comicPages(5))
            assertEquals(5, ready().pages.size)

            answer(older, comicPages(2))

            assertEquals(5, ready().pages.size)
        }

    @Test
    fun `an older answer that comes first does not end the loading of the newer request`() =
        runSheetsTest(settings = OLDEST_FIRST_PAGED) {
            start()
            script.calls.clear()
            script.held += "c2"
            openChapters()
            showPages()
            send(ReaderEvent.SheetRetryPages)
            val (older, newer) = script.callsFor("c2")

            answer(older, comicPages(2))
            assertEquals(ChapterPagesState.Loading, pages.state)

            answer(newer, comicPages(4))
            assertEquals(4, ready().pages.size)
        }

    @Test
    fun `a page picked opens that chapter at that page`() =
        runSheetsTest(settings = OLDEST_FIRST_PAGED) {
            script.fallback = { comicPages(8) }
            start()
            openChapters()
            showPages()
            send(ReaderEvent.SheetStepPages(forward = true))
            assertEquals("c3", pages.chapterId)

            send(ReaderEvent.OpenChapterOf(pages.chapterId, page = 5))

            assertNull(state.sheet)
            assertEquals("c3", chapterId)
            assertEquals(5, (state.body as ReaderBody.Comic).book.landing?.page)
        }

    @Test
    fun `leaving the tab keeps its chapter and coming back needs no new request`() =
        runSheetsTest(settings = OLDEST_FIRST_PAGED) {
            start()
            openChapters()
            showPages()
            send(ReaderEvent.SheetStepPages(forward = true))
            val loads = script.calls.size

            send(ReaderEvent.SheetTab(ChapterSheetTab.Chapters))
            assertEquals(ChapterSheetTab.Chapters, chapters.tab)
            assertEquals("c3", chapters.pages?.chapterId)

            showPages()

            assertEquals("c3", pages.chapterId)
            assertEquals(loads, script.calls.size)
        }

    @Test
    fun `stepping and retrying do nothing while the chapters tab shows`() =
        runSheetsTest(settings = OLDEST_FIRST_PAGED) {
            start()
            val loads = script.calls.size
            openChapters()

            send(ReaderEvent.SheetStepPages(forward = true))
            send(ReaderEvent.SheetRetryPages)

            assertEquals(loads, script.calls.size)
            assertNull(chapters.pages)
        }

    @Test
    fun `a downloaded chapter is read from the device first`() =
        runSheetsTest(settings = OLDEST_FIRST_PAGED) {
            fixture.seams =
                ReaderSeams(
                    downloads =
                        DownloadedPages { chapter ->
                            val saved = listOf("file:///saved/1.jpg", "file:///saved/2.jpg")
                            if (chapter.chapterId == "c4") ChapterContent(saved, null, null) else null
                        },
                )
            start()
            openChapters()
            showPages()
            repeat(2) { send(ReaderEvent.SheetStepPages(forward = true)) }

            assertEquals("c4", pages.chapterId)
            assertEquals(listOf("file:///saved/1.jpg", "file:///saved/2.jpg"), ready().pages.map { it.url })
            assertTrue(script.callsFor("c4").isEmpty())
        }

    @Test
    fun `a novel has no pages tab`() =
        runSheetsTest(settings = OLDEST_FIRST_PAGED, novel = true) {
            start()
            val loads = script.calls.size
            openChapters()

            showPages()

            assertEquals(ChapterSheetTab.Chapters, chapters.tab)
            assertNull(chapters.pages)
            assertEquals(loads, script.calls.size)
        }

    @Test
    fun `closing the sheet while a request is in flight publishes nothing and starts clean next time`() =
        runSheetsTest(settings = OLDEST_FIRST_PAGED) {
            start()
            script.calls.clear()
            script.held += "c2"
            openChapters()
            showPages()
            val first = script.calls.single()
            send(ReaderEvent.CloseSheet)
            assertNull(state.sheet)

            answer(first, comicPages(7))

            assertNull(state.sheet)
            openChapters()
            assertNull(chapters.pages)
            showPages()
            assertEquals(ChapterPagesState.Loading, pages.state)
            assertEquals(2, script.calls.size)
        }

    @Test
    fun `leaving the reader while a request is in flight publishes nothing`() =
        runSheetsTest(settings = OLDEST_FIRST_PAGED) {
            start()
            script.calls.clear()
            script.held += "c2"
            openChapters()
            showPages()
            val held = script.calls.single()

            fixture.close()
            held.answer.complete(Outcome.Success(comicPages(3)))
            fixture.runPending()

            assertEquals(ChapterPagesState.Loading, pages.state)
        }

    @Test
    fun `showing the tab again while it loads does not ask twice`() =
        runSheetsTest(settings = OLDEST_FIRST_PAGED) {
            start()
            script.calls.clear()
            script.held += "c2"
            openChapters()

            showPages()
            send(ReaderEvent.SheetTab(ChapterSheetTab.Chapters))
            showPages()

            assertEquals(1, script.calls.size)
        }

    @Test
    fun `the position and the count read three of forty`() =
        runSheetsTest(chapters = chaptersOf(40), settings = OLDEST_FIRST_PAGED, opened = ChapterRef(SERIES, "c3")) {
            start()
            openChapters()

            showPages()

            assertEquals(3, pages.position)
            assertEquals(40, pages.count)
            assertEquals("Chapter 3", pages.label)
        }
}
