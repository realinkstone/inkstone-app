package moe.boundless.feature.library.screen

import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.downloads.DownloadRecord
import moe.boundless.core.model.downloads.DownloadStatus
import moe.boundless.core.model.downloads.DownloadTrigger
import moe.boundless.core.model.library.LibraryBadges
import moe.boundless.core.model.library.LibrarySettings
import moe.boundless.feature.library.LibraryEvent
import kotlin.test.Test
import kotlin.test.assertEquals

class LibraryDownloadBadgeTest {
    private fun LibraryFixture.download(
        series: SeriesRef,
        chapterId: String,
        status: DownloadStatus,
    ) = downloads.seed(DownloadRecord(ChapterRef(series, chapterId), "T", chapterId, null, DownloadTrigger.Manual, status))

    @Test
    fun `a card carries how many chapters of its title are downloaded`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.library.seed(entry("a"))
            f.library.seed(entry("b"))
            val first = SeriesRef(SRC, "a")
            f.download(first, "c1", DownloadStatus.Completed)
            f.download(first, "c2", DownloadStatus.Completed)
            f.download(first, "c3", DownloadStatus.Queued)
            f.settle()

            val counts = f.state.cards.associate { it.series to it.downloadedChapters }

            assertEquals(2, counts.getValue(first))
            assertEquals(1, counts.count { it.value == 0 })
        }

    @Test
    fun `the badge is left off the cards while its switch is off`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher, settings = LibrarySettings(badges = LibraryBadges(downloadedCount = false)))
            f.library.seed(entry("a"))
            f.download(SeriesRef(SRC, "a"), "c1", DownloadStatus.Completed)
            f.settle()

            assertEquals(
                0,
                f.state.cards
                    .single()
                    .downloadedChapters,
            )
        }

    @Test
    fun `a stopped screen does not watch the download counts and sees them again on start`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.library.seed(entry("a"))
            f.settle()
            assertEquals(1, f.downloads.completedCountCollectors)

            f.send(LibraryEvent.ScreenStopped)
            assertEquals(0, f.downloads.completedCountCollectors)
            val series = SeriesRef(SRC, "a")
            f.download(series, "c1", DownloadStatus.Completed)
            f.settle()

            f.send(LibraryEvent.ScreenStarted)
            assertEquals(1, f.downloads.completedCountCollectors)
            assertEquals(
                1,
                f.state.cards
                    .single()
                    .downloadedChapters,
            )
        }
}
