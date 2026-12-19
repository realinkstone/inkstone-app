package moe.boundless.feature.reader.comic.flow

import moe.boundless.core.model.reader.CacheAhead
import moe.boundless.core.model.reader.ChapterNavigationMode
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.NetworkClass
import moe.boundless.core.model.reader.NetworkGate
import moe.boundless.core.model.reader.PullDirection
import moe.boundless.core.model.reader.PullSensitivity
import moe.boundless.feature.reader.ReaderEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Each of the four chapter navigation modes end to end: a renderer's reports in, the chapter and the warms out. */
class ComicFlowModesTest {
    private fun settings(
        mode: ChapterNavigationMode,
        reading: ComicReadingMode = ComicReadingMode.LongStrip,
    ) = ComicReaderSettings(
        readingMode = reading,
        cacheAhead = CacheAhead.Minimal,
        preloadPolicy = NetworkGate.WifiOnly,
        chapterNavigation = navigation(mode, PullSensitivity.Light),
    )

    private fun url(
        page: Int,
        chapter: String,
    ) = "https://cdn.example.com/$chapter/p$page.jpg"

    @Test
    fun `buttons read a strip to its end and wait for the dock`() {
        val warmer = RecordingWarmer()
        runFlowTest(comic = settings(ChapterNavigationMode.Buttons), warmer = warmer, network = SwitchNetwork(NetworkClass.Wifi)) {
            start()
            strip(offset = 0.0, extent = 3000.0, decoded = false)
            assertEquals(listOf(url(1, "c2"), url(2, "c2"), url(3, "c2")), warmer.warmed)

            strip(offset = 3000.0, extent = 3000.0)
            lastDecoded()
            pull(PullDirection.Next, 500.0)
            assertEquals("c2", chapterId, "only the dock moves a chapter in Buttons")

            send(ReaderEvent.NextChapter)
            assertEquals("c3", chapterId)
        }
    }

    @Test
    fun `pull opens the neighbour of a strip when the finger lets go past the threshold`() {
        val warmer = RecordingWarmer()
        runFlowTest(comic = settings(ChapterNavigationMode.Pull), warmer = warmer, network = SwitchNetwork(NetworkClass.Wifi)) {
            start()
            strip(offset = 3000.0, extent = 3000.0)
            lastDecoded()
            assertEquals("c2", chapterId, "reaching the end does nothing in Pull")

            pull(PullDirection.Next, 55.0)
            assertEquals("c2", chapterId)

            pull(PullDirection.Next, 56.0)
            assertEquals("c3", chapterId)
            assertTrue(warmer.warmed.isNotEmpty())
        }
    }

    @Test
    fun `auto advance opens the next chapter at the bottom and warms the one it opens`() {
        val warmer = RecordingWarmer()
        runFlowTest(comic = settings(ChapterNavigationMode.AutoAdvance), warmer = warmer, network = SwitchNetwork(NetworkClass.Wifi)) {
            start()
            strip(offset = 0.0, extent = 3000.0, decoded = false)

            strip(offset = 2990.0, extent = 3000.0, decoded = false)
            assertEquals("c2", chapterId)
            lastDecoded()
            assertEquals("c3", chapterId)

            strip(offset = 0.0, extent = 3000.0, decoded = false)
            assertTrue(url(1, "c3") in warmer.warmed)
        }
    }

    @Test
    fun `infinite scroll stitches the next chapter on and the dock follows the strip`() {
        val warmer = RecordingWarmer()
        runFlowTest(comic = settings(ChapterNavigationMode.InfiniteScroll), warmer = warmer, network = SwitchNetwork(NetworkClass.Wifi)) {
            start()
            strip(offset = 0.0, extent = 3000.0, decoded = false)
            assertEquals(listOf("c2"), bookIds)

            strip(offset = 2500.0, extent = 3000.0, decoded = false)
            assertEquals(listOf("c2", "c3"), bookIds)
            assertEquals(listOf(url(0, "c3"), url(1, "c3"), url(2, "c3")), warmer.warmed.filter { "/c3/" in it })

            strip(offset = 3200.0, extent = 6000.0, chapterId = "c3", decoded = false)
            assertEquals("c3", chapterId)
        }
    }

    @Test
    fun `a paged comic in each mode turns the swipe past the last cell into a step as the mode says`() {
        val expected =
            mapOf(
                ChapterNavigationMode.Buttons to 71.0,
                ChapterNavigationMode.AutoAdvance to 71.0,
                ChapterNavigationMode.InfiniteScroll to 71.0,
                ChapterNavigationMode.Pull to 56.0,
            )
        for ((mode, distance) in expected) {
            runFlowTest(comic = settings(mode, ComicReadingMode.PagedLtr), network = SwitchNetwork(NetworkClass.Wifi)) {
                start()
                paged(cell = 4, cellCount = 5)

                overscroll(forward = true, distance = distance - 1)
                assertEquals("c2", chapterId, "$mode just short")

                overscroll(forward = true, distance = distance)
                assertEquals("c3", chapterId, "$mode at it")
            }
        }
    }
}
