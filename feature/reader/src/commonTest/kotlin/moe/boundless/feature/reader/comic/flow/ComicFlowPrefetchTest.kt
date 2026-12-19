package moe.boundless.feature.reader.comic.flow

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.reader.ChapterNavigationMode
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.SERIES
import moe.boundless.feature.reader.readState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * The next chapter fetched ahead (design 8.3): the flow reports the position to the session, whose lookahead owns the fetch, so
 * these are the gates the viewport reports pass through.
 */
class ComicFlowPrefetchTest {
    private val ltr = ComicReaderSettings(readingMode = ComicReadingMode.PagedLtr)

    @Test
    fun `a strip starts the lookahead at eighty percent and once`() =
        runFlowTest {
            start()

            strip(offset = 7900.0, extent = 10000.0)
            assertEquals(listOf("m1/c2"), client.pagesCalls)

            strip(offset = 8000.0, extent = 10000.0)
            assertEquals(listOf("m1/c2", "m1/c3"), client.pagesCalls)

            strip(offset = 9000.0, extent = 10000.0)
            strip(offset = 10000.0, extent = 10000.0)
            decoded(page = 4)
            assertEquals(2, client.pagesCalls.size)
        }

    @Test
    fun `the next step takes the chapter that was fetched ahead`() =
        runFlowTest {
            start()
            strip(offset = 9000.0, extent = 10000.0)

            send(ReaderEvent.NextChapter)

            assertEquals("c3", chapterId)
            assertEquals(listOf("m1/c2", "m1/c3"), client.pagesCalls, "the load used the fetch, it did not make another")
        }

    @Test
    fun `a paged chapter is judged by its cell share`() =
        runFlowTest(comic = ltr, pages = 10) {
            start()

            paged(cell = 7, cellCount = 10)
            assertEquals(1, client.pagesCalls.size, "seven of nine is 78 percent")

            paged(cell = 8, cellCount = 10)
            assertEquals(listOf("m1/c2", "m1/c3"), client.pagesCalls)
        }

    @Test
    fun `a paged chapter of one cell counts as at its end`() =
        runFlowTest(comic = ltr, pages = 1) {
            start()
            assertEquals(1, client.pagesCalls.size)

            paged(cell = 0, cellCount = 1)

            assertEquals(listOf("m1/c2", "m1/c3"), client.pagesCalls)
            assertEquals(0.0, state.progress.fraction, "the history keeps zero for it")
        }

    @Test
    fun `a one page strip starts the lookahead at its first report and not again when the page decodes`() =
        runFlowTest(pageCounts = mapOf("c2" to 1)) {
            start()

            strip(offset = 0.0, extent = 0.0, decoded = false)
            assertEquals(listOf("m1/c2", "m1/c3"), client.pagesCalls)

            decoded(page = 0)
            assertEquals(2, client.pagesCalls.size)
        }

    @Test
    fun `an empty answer is not kept so the chapter is asked for again when it opens`() =
        runFlowTest(
            configure = {
                val answer = pagesHandler
                pagesHandler = { manga, chapter, bypass ->
                    if (chapter == "c3") Outcome.Success(ChapterContent(emptyList(), null, null)) else answer(manga, chapter, bypass)
                }
            },
        ) {
            start()
            strip(offset = 9000.0, extent = 10000.0)
            assertEquals(listOf("m1/c2", "m1/c3"), client.pagesCalls)

            send(ReaderEvent.NextChapter)

            assertEquals(3, client.pagesCalls.size)
            assertIs<ReaderBody.Empty>(state.body)
        }

    @Test
    fun `nothing is fetched ahead with preloading off or after the last chapter`() {
        runFlowTest(comic = ComicReaderSettings(chapterNavigation = navigation(ChapterNavigationMode.Buttons, preload = false))) {
            start()

            strip(offset = 9500.0, extent = 10000.0)

            assertEquals(listOf("m1/c2"), client.pagesCalls)
        }
        runFlowTest(opened = ChapterRef(SERIES, "c5")) {
            start()

            strip(offset = 9500.0, extent = 10000.0)

            assertEquals(listOf("m1/c5"), client.pagesCalls)
        }
    }

    @Test
    fun `the lookahead follows the chapter the skip rule would open`() =
        runFlowTest(
            comic = ComicReaderSettings(chapterNavigation = navigation(ChapterNavigationMode.Buttons, skipRead = true)),
        ) {
            start()
            fixture.readMarks.set(SERIES, readState("c3"))

            strip(offset = 9500.0, extent = 10000.0)

            assertEquals(listOf("m1/c2", "m1/c4"), client.pagesCalls)
        }

    @Test
    fun `a stale report of another chapter starts nothing`() =
        runFlowTest {
            start()

            strip(offset = 9500.0, extent = 10000.0, chapterId = "c9")

            assertEquals(listOf("m1/c2"), client.pagesCalls)
        }
}
