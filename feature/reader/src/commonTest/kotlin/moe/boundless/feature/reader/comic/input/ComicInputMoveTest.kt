package moe.boundless.feature.reader.comic.input

import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderCommand
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.feature.reader.SERIES
import moe.boundless.feature.reader.rules.ReaderKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The paged step across a chapter edge, the menu and accessibility step, the scrubber and the jump to page. */
class ComicInputMoveTest {
    private val ltr = ComicReaderSettings(readingMode = ComicReadingMode.PagedLtr)

    @Test
    fun `a paged step turns a page while a cell lies that way`() =
        runInputTest(ltr) {
            start()
            paged(cell = 2, cellCount = 5)

            tap(0.9, 0.5)
            assertEquals(ReaderCommand.TurnPage(forward = true, auto = false), command)
            acknowledge()
            tap(0.1, 0.5)
            assertEquals(ReaderCommand.TurnPage(forward = false, auto = false), command)
            assertEquals("c2", chapterId)
        }

    @Test
    fun `a step off the last page opens the next chapter and off the first the one before`() =
        runInputTest(ltr) {
            start()
            paged(cell = 4, cellCount = 5)

            tap(0.9, 0.5)
            assertNull(command)
            assertEquals("c3", chapterId)

            // The new chapter has not reported yet: it is on its first cell.
            tap(0.1, 0.5)
            assertNull(command)
            assertEquals("c2", chapterId)
        }

    @Test
    fun `a key crosses the chapter edge as a tap does`() =
        runInputTest(ltr) {
            start()
            paged(cell = 4, cellCount = 5)

            key(ReaderKey.PageDown)

            assertEquals("c3", chapterId)
            assertNull(command)
        }

    @Test
    fun `a step off the last page of the last chapter says there is nothing newer`() =
        runInputTest(ltr, opened = ChapterRef(SERIES, "c5")) {
            start()
            paged(cell = 4, cellCount = 5)

            tap(0.9, 0.5)

            assertEquals("c5", chapterId)
            assertEquals("You're all caught up. No newer chapters yet.", state.toast?.text)
        }

    @Test
    fun `a chapter with no pages steps the chapter either way`() =
        runInputTest(ltr, pageCounts = mapOf("c2" to 0)) {
            start()

            tap(0.1, 0.5)
            assertEquals("c1", chapterId)
        }

    @Test
    fun `a long strip step scrolls a viewport and never changes chapter`() =
        runInputTest(ComicReaderSettings()) {
            start()

            send(ReaderEvent.StepPage(forward = true))

            assertEquals(ReaderCommand.ScrollViewport(forward = true, fraction = 1.0), command)
            assertEquals("c2", chapterId)
        }

    @Test
    fun `StepPage ignores the inverted keys and the reading direction`() {
        val settings =
            ltr.copy(
                readingMode = ComicReadingMode.PagedRtl,
                invertHardwareKeys = true,
                hardwareKeysFollowReadingDirection = true,
            )
        runInputTest(settings) {
            start()
            paged(cell = 2, cellCount = 5)

            send(ReaderEvent.StepPage(forward = true))
            assertEquals(ReaderCommand.TurnPage(forward = true, auto = false), command)
            acknowledge()
            send(ReaderEvent.StepPage(forward = false))
            assertEquals(ReaderCommand.TurnPage(forward = false, auto = false), command)
        }
    }

    @Test
    fun `StepPage crosses the chapter edge as a key does`() =
        runInputTest(ltr) {
            start()
            paged(cell = 0, cellCount = 5)

            send(ReaderEvent.StepPage(forward = false))

            assertEquals("c1", chapterId)
        }

    @Test
    fun `before the renderer has reported the first cell is in view and the pages are the cells`() =
        runInputTest(ltr, pages = 3) {
            start()

            tap(0.9, 0.5)
            assertEquals(ReaderCommand.TurnPage(forward = true, auto = false), command)
            acknowledge()

            tap(0.1, 0.5)
            assertEquals("c1", chapterId)
        }

    // ---- The scrubber ----

    @Test
    fun `the scrubber of a paged comic lands on the cell the share stands for`() {
        // 0.5 of n pages: 1 page is cell 0, 2 pages round up to 1, 3 pages are 1, 4 round up to 2, 10 round up to 5.
        val expected = mapOf(1 to 0, 2 to 1, 3 to 1, 4 to 2, 10 to 5)
        for ((pages, cell) in expected) {
            runInputTest(ltr, pages = pages) {
                start()

                send(ReaderEvent.ScrubTo(0.5))

                assertEquals(ReaderCommand.ShowPage("c2", cell), command, "$pages pages")
            }
        }
    }

    @Test
    fun `the scrubber reaches the first and the last page`() =
        runInputTest(ltr, pages = 10) {
            start()

            send(ReaderEvent.ScrubTo(0.0))
            assertEquals(ReaderCommand.ShowPage("c2", 0), command)
            send(ReaderEvent.ScrubTo(1.0))
            assertEquals(ReaderCommand.ShowPage("c2", 9), command)
            send(ReaderEvent.ScrubTo(7.0))
            assertEquals(ReaderCommand.ShowPage("c2", 9), command)
        }

    @Test
    fun `the scrubber takes the cells of the dock and then of the last report before the pages`() =
        runInputTest(ltr, pages = 10) {
            start()
            dock(cell = 0, cellCount = 4)

            send(ReaderEvent.ScrubTo(0.5))
            assertEquals(ReaderCommand.ShowPage("c2", 2), command)

            paged(cell = 0, cellCount = 7)
            send(ReaderEvent.ScrubTo(1.0))
            assertEquals(ReaderCommand.ShowPage("c2", 6), command)
        }

    @Test
    fun `the scrubber of a long strip scrolls to the share`() =
        runInputTest(ComicReaderSettings()) {
            start()

            send(ReaderEvent.ScrubTo(0.37))
            assertEquals(ReaderCommand.ScrollToFraction("c2", 0.37), command)
            send(ReaderEvent.ScrubTo(3.0))
            assertEquals(ReaderCommand.ScrollToFraction("c2", 1.0), command)
        }

    @Test
    fun `the scrubber names the chapter in view of a stitched strip`() =
        runInputTest(ComicReaderSettings()) {
            start()
            val book = (state.body as ReaderBody.Comic).book
            val second = book.chapters.single().copy(chapterId = "c3")
            host.update { it.copy(body = ReaderBody.Comic(book.copy(chapters = book.chapters + second))) }
            send(ReaderEvent.ComicViewport("c3", page = 1, cell = 0, cellCount = 0, extent = 900.0, offset = 100.0))

            send(ReaderEvent.ScrubTo(0.5))

            assertEquals(ReaderCommand.ScrollToFraction("c3", 0.5), command)
        }

    @Test
    fun `a scrub on a chapter with no pages sends no command`() =
        runInputTest(ltr, pageCounts = mapOf("c2" to 0)) {
            start()

            send(ReaderEvent.ScrubTo(0.5))

            assertNull(command)
        }

    // ---- Jump to page ----

    @Test
    fun `a jump shows the page held to the chapter and closes the jump dialog`() =
        runInputTest(ltr) {
            start()
            host.update { it.copy(sheet = ReaderSheet.JumpToPage(pageCount = 5, current = 0)) }

            send(ReaderEvent.JumpToPage(2))
            assertEquals(ReaderCommand.ShowPage("c2", 2), command)
            assertNull(state.sheet)

            send(ReaderEvent.JumpToPage(99))
            assertEquals(ReaderCommand.ShowPage("c2", 4), command)
            send(ReaderEvent.JumpToPage(-3))
            assertEquals(ReaderCommand.ShowPage("c2", 0), command)
        }

    @Test
    fun `a jump leaves any other sheet open`() =
        runInputTest(ltr) {
            start()
            host.update { it.copy(sheet = ReaderSheet.QuickSettings) }

            send(ReaderEvent.JumpToPage(1))

            assertEquals(ReaderSheet.QuickSettings, state.sheet)
            assertTrue(command is ReaderCommand.ShowPage)
        }

    @Test
    fun `a jump in a long strip shows the page too`() =
        runInputTest(ComicReaderSettings()) {
            start()

            send(ReaderEvent.JumpToPage(3))

            assertEquals(ReaderCommand.ShowPage("c2", 3), command)
        }

    @Test
    fun `a command is never left for a renderer that is not there`() =
        runInputTest(ComicReaderSettings(), pageCounts = mapOf("c2" to 0)) {
            start()

            key(ReaderKey.PageDown)
            send(ReaderEvent.JumpToPage(1))
            send(ReaderEvent.ScrubTo(0.5))

            assertNull(command)
        }
}
