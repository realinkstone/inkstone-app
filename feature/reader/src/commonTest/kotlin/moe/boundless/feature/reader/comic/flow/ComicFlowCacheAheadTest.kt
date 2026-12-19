package moe.boundless.feature.reader.comic.flow

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.reader.CacheAhead
import moe.boundless.core.model.reader.ChapterNavigationMode
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.NetworkClass
import moe.boundless.core.model.reader.NetworkGate
import moe.boundless.core.model.reader.PerformanceTier
import moe.boundless.feature.reader.ReaderEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Cache Ahead through the gate and the platform warmer (design 7): the window, the tier, the connection, the screen. */
class ComicFlowCacheAheadTest {
    private fun url(
        page: Int,
        chapter: String = "c2",
    ) = "https://cdn.example.com/$chapter/p$page.jpg"

    private fun urls(
        pages: IntRange,
        chapter: String = "c2",
    ) = pages.map { url(it, chapter) }

    private fun ahead(
        cacheAhead: CacheAhead,
        policy: NetworkGate = NetworkGate.Always,
    ) = ComicReaderSettings(cacheAhead = cacheAhead, preloadPolicy = policy)

    @Test
    fun `the window is the next three eight twenty or all of the chapter`() {
        val windows =
            listOf(
                CacheAhead.Minimal to 1..3,
                CacheAhead.Standard to 1..8,
                CacheAhead.Generous to 1..20,
                CacheAhead.WholeChapter to 1..39,
            )
        for ((setting, expected) in windows) {
            val warmer = RecordingWarmer()
            runFlowTest(comic = ahead(setting), pages = 40, warmer = warmer) {
                start()

                strip(offset = 0.0, extent = 40000.0, decoded = false)

                assertEquals(urls(expected).toSet(), warmer.warmed.toSet(), "$setting")
                assertEquals(expected.count(), warmer.warmed.size, "$setting")
            }
        }
    }

    @Test
    fun `the window follows the page on screen and asks for each page once`() {
        val warmer = RecordingWarmer()
        runFlowTest(comic = ahead(CacheAhead.Minimal), pages = 40, warmer = warmer) {
            start()
            strip(offset = 0.0, extent = 40000.0, decoded = false, page = 0)
            assertEquals(urls(1..3).toSet(), warmer.warmed.toSet())

            strip(offset = 10000.0, extent = 40000.0, decoded = false, page = 10)
            assertEquals(urls(1..3).toSet() + urls(11..13), warmer.warmed.toSet())

            strip(offset = 2500.0, extent = 40000.0, decoded = false, page = 2)
            // Pages 3 to 5 are the window of page two: three was asked for already, four and five were not.
            assertEquals(urls(1..5).toSet() + urls(11..13), warmer.warmed.toSet())
            assertEquals(warmer.warmed.size, warmer.warmed.toSet().size, "no page is asked for twice")
        }
    }

    @Test
    fun `a paged comic warms after the cell it is on`() {
        val warmer = RecordingWarmer()
        val paged = ahead(CacheAhead.Minimal).copy(readingMode = ComicReadingMode.PagedLtr)
        runFlowTest(comic = paged, pages = 40, warmer = warmer) {
            start()

            paged(cell = 6, cellCount = 40)

            assertEquals(urls(7..9).toSet(), warmer.warmed.toSet())
        }
    }

    @Test
    fun `nothing is asked for at the last page`() {
        val warmer = RecordingWarmer()
        runFlowTest(comic = ahead(CacheAhead.WholeChapter), pages = 10, warmer = warmer) {
            start()

            strip(offset = 9000.0, extent = 10000.0, decoded = false, page = 9)

            assertTrue(warmer.warmed.isEmpty())
        }
    }

    @Test
    fun `the light tier stops at twelve pages and fetches two at a time`() {
        val warmer = RecordingWarmer()
        val release = gate()
        warmer.hold = release
        runFlowTest(comic = ahead(CacheAhead.WholeChapter), pages = 40, warmer = warmer, device = FlowDevice(PerformanceTier.Light)) {
            start()

            strip(offset = 0.0, extent = 40000.0, decoded = false)
            assertEquals(2, warmer.peak)
            assertEquals(2, warmer.warmed.size)

            release.complete(Unit)
            settle()

            assertEquals(urls(1..12), warmer.warmed)
            assertEquals(2, warmer.peak)
        }
    }

    @Test
    fun `the standard tier fetches four at a time`() {
        val warmer = RecordingWarmer()
        warmer.hold = gate()
        runFlowTest(comic = ahead(CacheAhead.Generous), pages = 40, warmer = warmer) {
            start()

            strip(offset = 0.0, extent = 40000.0, decoded = false)

            assertEquals(4, warmer.peak)
            assertEquals(4, warmer.warmed.size)
        }
    }

    @Test
    fun `a scrambled chapter warms nothing and a plain one warms its window`() {
        val scrambledWarmer = RecordingWarmer()
        runFlowTest(comic = ahead(CacheAhead.Standard), pages = 20, scrambled = setOf("c2"), warmer = scrambledWarmer) {
            start()

            strip(offset = 0.0, extent = 20000.0, decoded = false)

            assertTrue(scrambledWarmer.warmed.isEmpty())
        }
        val plainWarmer = RecordingWarmer()
        runFlowTest(comic = ahead(CacheAhead.Standard), pages = 20, warmer = plainWarmer) {
            start()

            strip(offset = 0.0, extent = 20000.0, decoded = false)

            assertEquals(urls(1..8).toSet(), plainWarmer.warmed.toSet())
        }
    }

    @Test
    fun `a page that is not an http address is not warmed`() {
        val warmer = RecordingWarmer()
        runFlowTest(
            comic = ahead(CacheAhead.Standard),
            warmer = warmer,
            configure = {
                pagesHandler = { _, _, _ ->
                    Outcome.Success(
                        ChapterContent(
                            pages = listOf("file:///data/c2/0.jpg", "file:///data/c2/1.jpg", "HTTPS://cdn.example.com/c2/2.jpg"),
                            headers = null,
                            text = null,
                        ),
                    )
                }
            },
        ) {
            start()

            strip(offset = 0.0, extent = 3000.0, decoded = false)

            assertEquals(listOf("HTTPS://cdn.example.com/c2/2.jpg"), warmer.warmed)
        }
    }

    @Test
    fun `wifi only blocks a known cellular connection and allows an unknown one`() {
        val cellular = RecordingWarmer()
        runFlowTest(
            comic = ahead(CacheAhead.Standard, NetworkGate.WifiOnly),
            pages = 20,
            warmer = cellular,
            network = SwitchNetwork(NetworkClass.Cellular),
        ) {
            start()
            strip(offset = 0.0, extent = 20000.0, decoded = false)
            assertTrue(cellular.warmed.isEmpty(), "known cellular")
        }
        for (kind in listOf(NetworkClass.Other, NetworkClass.None, NetworkClass.Wifi, NetworkClass.Ethernet)) {
            val warmer = RecordingWarmer()
            runFlowTest(
                comic = ahead(CacheAhead.Standard, NetworkGate.WifiOnly),
                pages = 20,
                warmer = warmer,
                network = SwitchNetwork(kind),
            ) {
                start()
                strip(offset = 0.0, extent = 20000.0, decoded = false)
                assertEquals(urls(1..8).toSet(), warmer.warmed.toSet(), "$kind")
            }
        }
    }

    @Test
    fun `never warms on any connection and always warms on cellular`() {
        val never = RecordingWarmer()
        runFlowTest(
            comic = ahead(CacheAhead.Standard, NetworkGate.Never),
            pages = 20,
            warmer = never,
            network = SwitchNetwork(NetworkClass.Wifi),
        ) {
            start()
            strip(offset = 0.0, extent = 20000.0, decoded = false)
            assertTrue(never.warmed.isEmpty())
        }
        val always = RecordingWarmer()
        runFlowTest(
            comic = ahead(CacheAhead.Standard, NetworkGate.Always),
            pages = 20,
            warmer = always,
            network = SwitchNetwork(NetworkClass.Cellular),
        ) {
            start()
            strip(offset = 0.0, extent = 20000.0, decoded = false)
            assertEquals(urls(1..8).toSet(), always.warmed.toSet())
        }
    }

    @Test
    fun `a connection that turns cellular drops what had not started`() {
        val warmer = RecordingWarmer()
        val release = gate()
        warmer.hold = release
        val network = SwitchNetwork(NetworkClass.Wifi)
        runFlowTest(
            comic = ahead(CacheAhead.Generous, NetworkGate.WifiOnly),
            pages = 40,
            warmer = warmer,
            network = network,
        ) {
            start()
            strip(offset = 0.0, extent = 40000.0, decoded = false)
            assertEquals(4, warmer.warmed.size, "four run and the rest wait")

            network.change(NetworkClass.Cellular)
            settle()
            release.complete(Unit)
            settle()

            assertEquals(4, warmer.warmed.size, "the waiting ones were dropped")
        }
    }

    @Test
    fun `the gate is closed with the screen and opens again where the reader is`() {
        val warmer = RecordingWarmer()
        runFlowTest(comic = ahead(CacheAhead.Minimal), pages = 40, warmer = warmer) {
            start()
            strip(offset = 0.0, extent = 40000.0, decoded = false, page = 0)
            assertEquals(urls(1..3).toSet(), warmer.warmed.toSet())

            send(ReaderEvent.ScreenStopped)
            strip(offset = 12000.0, extent = 40000.0, decoded = false, page = 12)
            assertEquals(urls(1..3).toSet(), warmer.warmed.toSet(), "nothing for pages nobody is looking at")

            send(ReaderEvent.ScreenStarted)
            assertEquals(urls(1..3).toSet() + urls(13..15), warmer.warmed.toSet())
        }
    }

    @Test
    fun `a stop forgets what had not started and a start asks for it again`() {
        val warmer = RecordingWarmer()
        val release = gate()
        warmer.hold = release
        runFlowTest(comic = ahead(CacheAhead.Standard), pages = 40, warmer = warmer) {
            start()
            strip(offset = 0.0, extent = 40000.0, decoded = false)
            assertEquals(4, warmer.warmed.size)

            send(ReaderEvent.ScreenStopped)
            release.complete(Unit)
            settle()
            assertEquals(4, warmer.warmed.size, "the four that ran finished and the queue was forgotten")

            send(ReaderEvent.ScreenStarted)
            settle()
            assertEquals(urls(1..8).toSet(), warmer.warmed.toSet())
        }
    }

    @Test
    fun `starting a screen that never stopped asks for nothing again`() {
        val warmer = RecordingWarmer()
        runFlowTest(comic = ahead(CacheAhead.Minimal), pages = 40, warmer = warmer) {
            start()
            strip(offset = 0.0, extent = 40000.0, decoded = false)
            val before = warmer.warmed.toList()

            send(ReaderEvent.ScreenStarted)

            assertEquals(before, warmer.warmed)
        }
    }

    @Test
    fun `a stitched chapter has its first pages warmed before the reader reaches it`() {
        val warmer = RecordingWarmer()
        val infinite =
            ahead(CacheAhead.Minimal).copy(chapterNavigation = navigation(ChapterNavigationMode.InfiniteScroll, preload = false))
        runFlowTest(comic = infinite, pages = 40, warmer = warmer) {
            start()

            strip(offset = 38000.0, extent = 40000.0, decoded = false, page = 39)

            assertEquals(urls(0..2, chapter = "c3").toSet(), warmer.warmed.toSet())
        }
    }

    @Test
    fun `a book that replaces the chapter forgets the window of the one before`() {
        val warmer = RecordingWarmer()
        runFlowTest(comic = ahead(CacheAhead.Minimal), pages = 40, warmer = warmer) {
            start()
            strip(offset = 0.0, extent = 40000.0, decoded = false)
            send(ReaderEvent.NextChapter)
            assertEquals("c3", chapterId)

            strip(offset = 0.0, extent = 40000.0, decoded = false)

            assertEquals(urls(1..3).toSet() + urls(1..3, chapter = "c3"), warmer.warmed.toSet())
        }
    }
}
