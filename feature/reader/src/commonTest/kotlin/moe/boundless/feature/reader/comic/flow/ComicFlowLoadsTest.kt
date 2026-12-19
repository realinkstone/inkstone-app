package moe.boundless.feature.reader.comic.flow

import kotlinx.coroutines.launch
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.reader.CacheAhead
import moe.boundless.core.model.reader.ChapterNavigationMode
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderLanding
import moe.boundless.feature.reader.SERIES
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What the flow keeps of a book, when it keeps it and when a new load makes it start over. */
class ComicFlowLoadsTest {
    private val auto = ComicReaderSettings(chapterNavigation = navigation(ChapterNavigationMode.AutoAdvance, preload = false))
    private val infinite = ComicReaderSettings(chapterNavigation = navigation(ChapterNavigationMode.InfiniteScroll, preload = false))

    @Test
    fun `handling the landing keeps what the flow knows of the book`() =
        runFlowTest(opened = ChapterRef(SERIES, "c5")) {
            start()
            strip(offset = 2990.0, extent = 3000.0, decoded = false)
            assertTrue(fixture.readMarks.calls.isEmpty())

            // The landing is cleared by a copy of the book that keeps its chapters, as the holder does when the view has placed it.
            host.update { state ->
                val book = (state.body as ReaderBody.Comic).book
                state.copy(body = ReaderBody.Comic(book.copy(landing = ReaderLanding(77, "c5", page = null, fraction = 0.5))))
            }
            send(ReaderEvent.LandingHandled(77))
            lastDecoded()

            assertEquals(listOf("read src:m1 c5"), fixture.readMarks.calls, "the report heard before the landing still counts")
        }

    @Test
    fun `a chapter opened again by a step gets its once per load flags back`() =
        runFlowTest(comic = auto) {
            start()
            strip(offset = 2960.0, extent = 3000.0)
            assertEquals("c3", chapterId)

            send(ReaderEvent.PreviousChapter)
            assertEquals("c2", chapterId)

            strip(offset = 2960.0, extent = 3000.0)

            assertEquals("c3", chapterId, "c2 is a new load and advances once more")
        }

    @Test
    fun `a reload starts the flags over for the same chapter`() =
        runFlowTest(comic = auto, opened = ChapterRef(SERIES, "c2")) {
            start()
            strip(offset = 2960.0, extent = 3000.0)
            assertEquals("c3", chapterId)

            host.scope.launch(host.lane) { host.steps.reload() }
            settle()
            assertEquals("c3", chapterId)
            strip(offset = 2960.0, extent = 3000.0)

            assertEquals("c4", chapterId, "the reloaded c3 is a new load")
        }

    @Test
    fun `the pages that decoded belong to the book and do not carry over to the next`() =
        runFlowTest(comic = auto, pageCounts = mapOf("c2" to 1, "c3" to 1)) {
            start()
            decoded(page = 0)
            strip(offset = 0.0, extent = 0.0, decoded = false)
            assertEquals("c3", chapterId)

            strip(offset = 0.0, extent = 0.0, decoded = false)
            assertEquals("c3", chapterId, "c3's only page has not decoded, whatever c2's did")

            decoded(page = 0)
            assertEquals("c4", chapterId)
        }

    @Test
    fun `leaving the reader closes the gate and a stitch that finishes after it stitches nothing`() {
        val release = gate()
        var held = true
        runFlowTest(
            comic = infinite,
            configure = {
                val answer = pagesHandler
                pagesHandler = { manga, chapter, bypass ->
                    if (chapter == "c3" && held) {
                        held = false
                        release.await()
                    }
                    answer(manga, chapter, bypass)
                }
            },
        ) {
            start()
            strip(offset = 4500.0, extent = 5000.0)

            send(ReaderEvent.Close)
            release.complete(Unit)
            settle()

            assertEquals(listOf("c2"), bookIds)
        }
    }

    @Test
    fun `nothing is warmed once the reader is leaving`() {
        val warmer = RecordingWarmer()
        runFlowTest(comic = ComicReaderSettings(cacheAhead = CacheAhead.Minimal), pages = 20, warmer = warmer) {
            start()
            send(ReaderEvent.Close)

            strip(offset = 0.0, extent = 20000.0, decoded = false)

            assertTrue(warmer.warmed.isEmpty())
        }
    }
}
