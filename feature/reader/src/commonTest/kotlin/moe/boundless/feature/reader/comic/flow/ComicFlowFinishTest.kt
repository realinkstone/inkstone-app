package moe.boundless.feature.reader.comic.flow

import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.feature.reader.SERIES
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The true bottom of the last chapter finishes the series once, after its last page decoded (`shouldFinishLastChapter`). */
class ComicFlowFinishTest {
    private val last = ChapterRef(SERIES, "c5")

    @Test
    fun `the bottom of the last chapter marks it read once`() =
        runFlowTest(opened = last) {
            start()

            strip(offset = 2960.0, extent = 3000.0)
            strip(offset = 3000.0, extent = 3000.0)
            lastDecoded()

            assertEquals(listOf("read src:m1 c5"), fixture.readMarks.calls)
            assertEquals(1.0, row("c5")?.progressFraction)
        }

    @Test
    fun `it waits for the last page to decode and finishes when it does`() =
        runFlowTest(opened = last) {
            start()

            strip(offset = 2990.0, extent = 3000.0, decoded = false)
            assertTrue(fixture.readMarks.calls.isEmpty())

            lastDecoded()

            assertEquals(listOf("read src:m1 c5"), fixture.readMarks.calls)
        }

    @Test
    fun `a one page last chapter finishes after its page decoded whichever came first`() {
        runFlowTest(opened = last, pageCounts = mapOf("c5" to 1)) {
            start()
            strip(offset = 0.0, extent = 0.0, decoded = false)
            assertTrue(fixture.readMarks.calls.isEmpty())

            decoded(page = 0)

            assertEquals(listOf("read src:m1 c5"), fixture.readMarks.calls)
        }
        runFlowTest(opened = last, pageCounts = mapOf("c5" to 1)) {
            start()
            decoded(page = 0)
            assertTrue(fixture.readMarks.calls.isEmpty())

            strip(offset = 0.0, extent = 0.0, decoded = false)

            assertEquals(listOf("read src:m1 c5"), fixture.readMarks.calls)
        }
    }

    @Test
    fun `a chapter with another after it is not finished by reaching its bottom`() =
        runFlowTest {
            start()

            strip(offset = 3000.0, extent = 3000.0)

            assertTrue(fixture.readMarks.calls.isEmpty())
        }

    @Test
    fun `a position short of the bottom finishes nothing`() =
        runFlowTest(opened = last) {
            start()

            strip(offset = 1000.0, extent = 3000.0)
            strip(offset = 2959.0, extent = 3000.0)

            assertTrue(fixture.readMarks.calls.isEmpty())
        }

    @Test
    fun `a paged last chapter is finished by the step past its last cell and not by a report`() =
        runFlowTest(comic = ComicReaderSettings(readingMode = ComicReadingMode.PagedLtr), opened = last) {
            start()

            paged(cell = 4, cellCount = 5, decoded = true)

            assertTrue(fixture.readMarks.calls.isEmpty())
        }
}
