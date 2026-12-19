package moe.boundless.feature.reader.comic.flow

import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderProgress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

/** The viewport of the renderer into the progress the dock draws and the history stores (design 5.3 and 9). */
class ComicFlowProgressTest {
    private val ltr = ComicReaderSettings(readingMode = ComicReadingMode.PagedLtr)

    @Test
    fun `a paged report writes the cell over the last cell whatever else it carries`() =
        runFlowTest(comic = ltr, pages = 10) {
            start()

            send(ReaderEvent.ComicViewport("c2", page = 3, cell = 3, cellCount = 10, extent = 4000.0, offset = 2000.0))

            assertEquals(ReaderProgress(fraction = 3.0 / 9.0, page = 3, pageCount = 10, cellCount = 10), state.progress)
        }

    @Test
    fun `the first and the last cell are zero and one`() =
        runFlowTest(comic = ltr, pages = 10) {
            start()

            paged(cell = 0, cellCount = 10)
            assertEquals(0.0, state.progress.fraction)
            paged(cell = 9, cellCount = 10)
            assertEquals(1.0, state.progress.fraction)
        }

    @Test
    fun `a paged chapter of one page keeps zero and says it has one cell`() =
        runFlowTest(comic = ltr, pages = 1) {
            start()

            paged(cell = 0, cellCount = 1)

            assertEquals(ReaderProgress(fraction = 0.0, page = 0, pageCount = 1, cellCount = 1), state.progress)
        }

    @Test
    fun `a strip report is its scroll over its extent and counts no pages`() =
        runFlowTest {
            start()

            strip(offset = 500.0, extent = 2000.0)

            assertEquals(ReaderProgress(fraction = 0.25, page = -1, pageCount = 0, cellCount = 0), state.progress)
        }

    @Test
    fun `a strip that fits reads one at its first report`() =
        runFlowTest(pages = 1) {
            start()
            assertEquals(0.0, state.progress.fraction)

            strip(offset = 0.0, extent = 0.0, decoded = false)

            assertEquals(1.0, state.progress.fraction)
        }

    @Test
    fun `the state changes only when a view would draw something else`() =
        runFlowTest {
            start()
            strip(offset = 1000.0, extent = 10000.0)
            val drawn = state.progress

            strip(offset = 1040.0, extent = 10000.0)
            assertSame(drawn, state.progress, "a tenth of a percent is the same label")

            strip(offset = 1100.0, extent = 10000.0)
            assertEquals(0.11, state.progress.fraction)
        }

    @Test
    fun `a paged cell is published at once even when the percent label would not change`() =
        runFlowTest(comic = ltr, pages = 300) {
            start()
            paged(cell = 100, cellCount = 300)

            paged(cell = 101, cellCount = 300)

            assertEquals(101.0 / 299.0, state.progress.fraction)
            assertEquals(101, state.progress.page)
        }

    @Test
    fun `the history hears the exact share and writes it four seconds later`() =
        runFlowTest {
            start()

            strip(offset = 1040.0, extent = 10000.0)
            assertEquals(0.0, row("c2")?.progressFraction)

            advance(4_000)
            assertEquals(0.104, row("c2")?.progressFraction)
        }

    @Test
    fun `a paged position reaches the history as the cell share`() =
        runFlowTest(comic = ltr, pages = 10) {
            start()

            paged(cell = 4, cellCount = 10)
            advance(4_000)

            assertEquals(4.0 / 9.0, row("c2")?.progressFraction)
        }

    @Test
    fun `a report of a chapter the book does not hold is ignored`() =
        runFlowTest {
            start()

            strip(offset = 1000.0, extent = 2000.0, chapterId = "c9")
            advance(4_000)

            assertEquals(ReaderProgress(), state.progress)
            assertNull(row("c9"))
            assertEquals(0.0, row("c2")?.progressFraction)
        }

    @Test
    fun `a report while the next chapter loads is ignored and so is a late one after it`() {
        val release = gate()
        runFlowTest(
            configure = {
                val answer = pagesHandler
                pagesHandler = { manga, chapter, bypass ->
                    if (chapter == "c3") release.await()
                    answer(manga, chapter, bypass)
                }
            },
        ) {
            start()
            strip(offset = 1000.0, extent = 2000.0)
            send(ReaderEvent.NextChapter)
            assertEquals(ReaderBody.Loading, state.body)
            assertEquals(ReaderProgress(), state.progress)

            strip(offset = 1500.0, extent = 2000.0, chapterId = "c2")
            assertEquals(ReaderProgress(), state.progress, "the old renderer is still reporting")

            release.complete(Unit)
            settle()
            assertEquals("c3", chapterId)
            strip(offset = 1800.0, extent = 2000.0, chapterId = "c2")
            assertEquals(ReaderProgress(), state.progress, "a report of the chapter just left does not count for the new one")
        }
    }
}
