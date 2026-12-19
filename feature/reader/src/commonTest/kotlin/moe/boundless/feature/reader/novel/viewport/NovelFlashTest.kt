package moe.boundless.feature.reader.novel.viewport

import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.NovelReadingMode
import moe.boundless.feature.reader.ReaderCommand
import moe.boundless.feature.reader.ReaderEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The page flash of the e-ink refresh in a paged novel: which turns count and which flash. */
class NovelFlashTest {
    private val flashing = PagedNovel.copy(flashOnPageChange = true)

    @Test
    fun `a settled page change flashes when Flash On Page Change is on`() =
        runNovelTest(novel = flashing) {
            start()
            paged(page = 0, pageCount = 10)
            assertNull(command)

            paged(page = 1, pageCount = 10)

            assertEquals(ReaderCommand.Flash, command)
        }

    @Test
    fun `nothing flashes with the setting off`() =
        runNovelTest(novel = PagedNovel) {
            start()
            paged(page = 0, pageCount = 10)
            paged(page = 1, pageCount = 10)

            assertNull(command)
        }

    @Test
    fun `only every Nth turn flashes`() =
        runNovelTest(novel = flashing.copy(flashEveryPages = 3)) {
            start()
            paged(page = 0, pageCount = 10)
            val flashed = mutableListOf<Int>()
            for (page in 1..9) {
                paged(page = page, pageCount = 10)
                if (command == ReaderCommand.Flash) flashed += page
                acknowledge()
            }

            assertEquals(listOf(3, 6, 9), flashed)
        }

    @Test
    fun `a swipe and a jump count as turns too`() =
        runNovelTest(novel = flashing) {
            start()
            paged(page = 0, pageCount = 10)

            paged(page = 7, pageCount = 10)

            assertEquals(ReaderCommand.Flash, command)
        }

    @Test
    fun `the first report of a chapter only sets the baseline`() =
        runNovelTest(novel = flashing) {
            start()
            paged(page = 4, pageCount = 10)

            assertNull(command)
        }

    @Test
    fun `a report on the same page is not a turn`() =
        runNovelTest(novel = flashing) {
            start()
            paged(page = 2, pageCount = 10)
            paged(page = 2, pageCount = 10, fraction = 0.25)

            assertNull(command)
        }

    @Test
    fun `a reflow that moves the page is not a turn`() =
        runNovelTest(novel = flashing) {
            start()
            paged(page = 2, pageCount = 10)

            paged(page = 3, pageCount = 12)

            assertNull(command)
        }

    @Test
    fun `a new chapter starts the count over`() =
        runNovelTest(novel = flashing.copy(flashEveryPages = 2)) {
            start()
            paged(page = 0, pageCount = 10)
            paged(page = 1, pageCount = 10)
            assertNull(command, "one turn of two")

            send(ReaderEvent.NextChapter)
            settle()
            paged(page = 0, pageCount = 10)
            paged(page = 1, pageCount = 10)

            assertNull(command, "one turn of a fresh count")
            paged(page = 2, pageCount = 10)
            assertEquals(ReaderCommand.Flash, command)
        }

    @Test
    fun `a scrolling novel never flashes`() =
        runNovelTest(novel = NovelReaderSettings(flashOnPageChange = true)) {
            start()
            scrolled(fraction = 0.1)
            scrolled(fraction = 0.5)

            assertNull(command)
        }

    @Test
    fun `e-ink mode flashes without the toggle on a device that has e-ink`() =
        runNovelTest(novel = PagedNovel.copy(einkMode = true), device = AndroidEink) {
            start()
            paged(page = 0, pageCount = 10)

            paged(page = 1, pageCount = 10)

            assertEquals(ReaderCommand.Flash, command)
        }

    @Test
    fun `e-ink mode is inert on a device without e-ink`() =
        runNovelTest(novel = PagedNovel.copy(einkMode = true)) {
            start()
            paged(page = 0, pageCount = 10)
            paged(page = 1, pageCount = 10)

            assertNull(command)
        }

    @Test
    fun `a flash never replaces a command still waiting`() =
        runNovelTest(novel = flashing) {
            start()
            paged(page = 0, pageCount = 10)
            host.command(ReaderCommand.ResetZoom)

            paged(page = 1, pageCount = 10)

            assertEquals(ReaderCommand.ResetZoom, command)
        }

    @Test
    fun `turning to a paged layout counts no turn`() =
        runNovelTest(novel = NovelReaderSettings(flashOnPageChange = true, readingMode = NovelReadingMode.Scroll)) {
            start()
            scrolled(fraction = 0.3)
            send(ReaderEvent.ToggleNovelLayout)

            paged(page = 3, pageCount = 10)

            assertNull(command)
        }
}
