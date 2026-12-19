package moe.boundless.feature.reader.comic.input

import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.feature.reader.ComicBook
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderCommand
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderLanding
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The page flash of the e-ink refresh and of Flash On Page Change, counted on every Nth page the renderer reports. */
class ComicInputFlashTest {
    private val eink = ComicReaderSettings(readingMode = ComicReadingMode.PagedLtr, einkMode = true)
    private val flash = ReaderCommand.Flash

    // The renderer moves to [cell] and the view has performed whatever command was waiting.
    private fun InputRig.moveTo(cell: Int) {
        acknowledge()
        paged(cell = cell, cellCount = 20)
    }

    @Test
    fun `e-ink flashes on every Nth page the renderer reports and a swipe counts`() =
        runInputTest(eink.copy(flashEveryPages = 3), device = AndroidEink) {
            start()
            paged(cell = 0, cellCount = 20)

            moveTo(1)
            assertNull(command)
            moveTo(2)
            assertNull(command)
            moveTo(3)
            assertEquals(flash, command)

            moveTo(4)
            moveTo(5)
            assertNull(command)
            moveTo(6)
            assertEquals(flash, command)
        }

    @Test
    fun `e-ink with a flash every page flashes on each change and a jump back counts too`() =
        runInputTest(eink.copy(flashEveryPages = 1), device = AndroidEink) {
            start()
            paged(cell = 5, cellCount = 20)

            moveTo(6)
            assertEquals(flash, command)
            moveTo(2)
            assertEquals(flash, command)
        }

    @Test
    fun `a report that changes nothing about the cell does not flash`() =
        runInputTest(eink.copy(flashEveryPages = 1), device = AndroidEink) {
            start()
            paged(cell = 0, cellCount = 20)

            send(ReaderEvent.ComicViewport("c2", page = 0, cell = 0, cellCount = 20, lastPageDecoded = true))

            assertNull(command)
        }

    @Test
    fun `e-ink mode is inert on a device without e-ink`() =
        runInputTest(eink.copy(flashEveryPages = 1)) {
            start()
            paged(cell = 0, cellCount = 20)

            moveTo(1)

            assertNull(command)
        }

    @Test
    fun `Flash On Page Change counts the turns the reader asked for and not a swipe`() =
        runInputTest(ComicReaderSettings(readingMode = ComicReadingMode.PagedLtr, flashOnPageChange = true, flashEveryPages = 2)) {
            start()
            paged(cell = 0, cellCount = 20)

            tap(0.9, 0.5)
            moveTo(1)
            assertNull(command)

            tap(0.9, 0.5)
            acknowledge()
            paged(cell = 2, cellCount = 20)
            assertEquals(flash, command)

            // A swipe is no turn the reader asked for: it neither flashes nor counts.
            moveTo(3)
            moveTo(4)
            assertNull(command)
        }

    @Test
    fun `a turn that was dropped does not make a later swipe flash`() =
        runInputTest(ComicReaderSettings(readingMode = ComicReadingMode.PagedLtr, flashOnPageChange = true, flashEveryPages = 1)) {
            start()
            paged(cell = 0, cellCount = 20)

            // The renderer dropped the turn: no report follows it.
            tap(0.9, 0.5)
            acknowledge()
            advance(5_000)

            paged(cell = 1, cellCount = 20)
            assertNull(command)
        }

    @Test
    fun `the flash is off without the setting or e-ink`() =
        runInputTest(ComicReaderSettings(readingMode = ComicReadingMode.PagedLtr, flashEveryPages = 1)) {
            start()
            paged(cell = 0, cellCount = 20)

            tap(0.9, 0.5)
            acknowledge()
            paged(cell = 1, cellCount = 20)

            assertNull(command)
        }

    @Test
    fun `a new chapter starts the cadence over`() =
        runInputTest(eink.copy(flashEveryPages = 3), device = AndroidEink) {
            start()
            paged(cell = 0, cellCount = 20)
            moveTo(1)
            moveTo(2)

            send(ReaderEvent.NextChapter)
            paged(cell = 0, cellCount = 20, chapterId = "c3")
            moveTo(1)
            moveTo(2)
            assertNull(command)

            moveTo(3)
            assertEquals(flash, command)
        }

    @Test
    fun `a pending command is kept and the flash is skipped`() =
        runInputTest(eink.copy(flashEveryPages = 1), device = AndroidEink) {
            start()
            paged(cell = 0, cellCount = 20)

            tap(0.9, 0.5)
            val turn = command
            paged(cell = 1, cellCount = 20)

            assertEquals(ReaderCommand.TurnPage(forward = true, auto = false), turn)
            assertEquals(turn, command)
        }

    @Test
    fun `the move that restores the landing is not a turn`() =
        runInputTest(eink.copy(flashEveryPages = 1), device = AndroidEink) {
            start()
            paged(cell = 0, cellCount = 20)
            val book = (state.body as ReaderBody.Comic).book
            host.update {
                it.copy(
                    body = ReaderBody.Comic(ComicBook(book.chapters, ReaderLanding(id = 90, chapterId = "c2", page = 7, fraction = null))),
                )
            }

            paged(cell = 7, cellCount = 20)

            assertNull(command)
        }

    @Test
    fun `a strip report never flashes`() =
        runInputTest(ComicReaderSettings(einkMode = true, flashEveryPages = 1), device = AndroidEink) {
            start()

            strip(offset = 0.0, extent = 1000.0)
            strip(offset = 400.0, extent = 1000.0)

            assertNull(command)
        }
}
