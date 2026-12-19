package moe.boundless.feature.series

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.downloads.DownloadRecord
import moe.boundless.core.model.downloads.DownloadStatus
import moe.boundless.core.model.downloads.DownloadTrigger
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testManga
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The download column of the chapter list and the events that fill and empty it. */
class SeriesViewModelDownloadsTest {
    private fun record(
        id: String,
        status: DownloadStatus,
        progress: Int = 0,
        pages: Int? = 10,
    ) = DownloadRecord(ChapterRef(SERIES, id), "A Series", "Chapter $id", null, DownloadTrigger.Manual, status, pages, progress)

    @Test
    fun `a chapter with a download shows its status and progress`() =
        runSeriesTest(chapters = chaptersOf(5)) {
            downloadStore.seed(record("c2", DownloadStatus.Downloading, progress = 4))
            downloadStore.seed(record("c3", DownloadStatus.Completed, progress = 10))
            settle()

            val rows = state.chapters.rows.associateBy { it.id }

            assertEquals(ChapterDownload(DownloadStatus.Downloading, 0.4f), rows.getValue("c2").download)
            assertEquals(DownloadStatus.Completed, rows.getValue("c3").download?.status)
            assertNull(rows.getValue("c1").download)
            assertEquals(1, state.downloadedCount)
        }

    @Test
    fun `a comic title and a novel title can both be downloaded`() {
        runSeriesTest(chapters = chaptersOf(3)) { assertTrue(state.canDownload) }
        runSeriesTest(
            sources = listOf(testInstalled(id = SOURCE_ID, medium = SourceMedium.Novel)),
            details = testManga(mangaId = MANGA_ID, title = "A Novel", medium = SourceMedium.Novel),
            chapters = chaptersOf(3),
        ) { assertTrue(state.canDownload) }
    }

    @Test
    fun `download chapters queues the ones asked for in reading order`() =
        runSeriesTest(chapters = chaptersOf(5)) {
            send(SeriesEvent.DownloadChapters(listOf("c4", "c2")))

            assertEquals(listOf("c2", "c4"), downloadQueue.requested.flatten().map { it.chapter.chapterId })
            assertEquals(
                "A Series",
                downloadQueue.requested
                    .first()
                    .first()
                    .mangaTitle,
            )
            assertEquals(
                DownloadStatus.Queued,
                state.chapters.rows
                    .first { it.id == "c2" }
                    .download
                    ?.status,
            )
        }

    @Test
    fun `download all and download unread differ by the read marks`() =
        runSeriesTest(chapters = chaptersOf(4)) {
            send(SeriesEvent.SetChapterRead("c1", true))
            send(SeriesEvent.SetChapterRead("c2", true))

            send(SeriesEvent.DownloadUnread)
            assertEquals(listOf("c3", "c4"), downloadQueue.requested.flatten().map { it.chapter.chapterId })

            send(SeriesEvent.DownloadAll)
            assertEquals(4, downloadStore.all().size)
        }

    @Test
    fun `download next takes the next unread chapters`() =
        runSeriesTest(chapters = chaptersOf(6)) {
            send(SeriesEvent.SetChapterRead("c1", true))

            send(SeriesEvent.DownloadNext(2))

            assertEquals(listOf("c2", "c3"), downloadQueue.requested.flatten().map { it.chapter.chapterId })
        }

    @Test
    fun `a chapter already queued or downloaded is not queued again but a failed one is`() =
        runSeriesTest(chapters = chaptersOf(3)) {
            downloadStore.seed(record("c1", DownloadStatus.Queued))
            downloadStore.seed(record("c2", DownloadStatus.Failed))
            settle()

            send(SeriesEvent.DownloadChapters(listOf("c1", "c2", "c3")))

            assertEquals(listOf("c2", "c3"), downloadQueue.requested.flatten().map { it.chapter.chapterId })
        }

    @Test
    fun `deleting downloads removes the chosen chapters or all of them`() =
        runSeriesTest(chapters = chaptersOf(4)) {
            for (id in listOf("c1", "c2", "c3")) downloadStore.seed(record(id, DownloadStatus.Completed, 10))
            settle()

            send(SeriesEvent.DeleteDownloads(listOf("c1", "c4")))
            assertEquals(listOf(ChapterRef(SERIES, "c1")), downloadQueue.deleted)

            send(SeriesEvent.DeleteAllDownloads)
            assertTrue(downloadStore.all().isEmpty())
            assertEquals(0, state.downloadedCount)
        }

    @Test
    fun `a title this device kept opens with its chapters while the source cannot be reached`() =
        runSeriesTest(
            prepare = {
                keptDetails = testManga(mangaId = MANGA_ID, title = "Kept Title")
                keptChapters = chaptersOf(4)
                detailsHandler = { Outcome.Failure(AppError.Network("offline")) }
                chaptersHandler = { Outcome.Failure(AppError.Network("offline")) }
            },
        ) {
            assertEquals(SeriesPhase.Ready, state.phase)
            assertEquals(4, state.chapters.rows.size)
            assertNull(state.message)
        }
}
