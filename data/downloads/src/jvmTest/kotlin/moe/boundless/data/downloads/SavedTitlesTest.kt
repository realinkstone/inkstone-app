package moe.boundless.data.downloads

import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.downloads.DownloadRecord
import moe.boundless.core.model.downloads.DownloadStatus
import moe.boundless.core.model.downloads.DownloadTrigger
import moe.boundless.data.testing.FakeDownloadStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** What the device can tell of a title when its source cannot be asked. */
class SavedTitlesTest {
    private val series = SeriesRef("src", "m1")

    private fun record(
        id: String,
        label: String,
        status: DownloadStatus = DownloadStatus.Completed,
        cover: String? = null,
        of: SeriesRef = series,
        title: String = "A Series",
    ) = DownloadRecord(
        chapter = ChapterRef(of, id),
        mangaTitle = title,
        chapterLabel = label,
        coverUrl = cover,
        trigger = DownloadTrigger.Manual,
        status = status,
        pageCount = 10,
        downloadedPageCount = 10,
        completedAtEpochMillis = 1_000L,
    )

    @Test
    fun `the completed chapters are listed in reading order and numbered by it`() =
        runTest {
            val store = FakeDownloadStore()
            store.seed(record("c10", "Chapter 10"))
            store.seed(record("c2", "Chapter 2"))
            store.seed(record("c1", "Chapter 1"))

            val saved = store.savedTitle(series)

            assertEquals("A Series", saved?.title)
            assertEquals(listOf("c1", "c2", "c10"), saved?.chapters?.map { it.id })
            assertEquals(listOf(1.0, 2.0, 3.0), saved?.chapters?.map { it.number })
            assertEquals(listOf("Chapter 1", "Chapter 2", "Chapter 10"), saved?.chapters?.map { it.name })
        }

    @Test
    fun `a chapter that is queued or failed is not saved`() =
        runTest {
            val store = FakeDownloadStore()
            store.seed(record("c1", "Chapter 1"))
            store.seed(record("c2", "Chapter 2", status = DownloadStatus.Downloading))
            store.seed(record("c3", "Chapter 3", status = DownloadStatus.Failed))
            store.seed(record("c4", "Chapter 4", status = DownloadStatus.Queued))

            assertEquals(listOf("c1"), store.savedTitle(series)?.chapters?.map { it.id })
        }

    @Test
    fun `another title is left out`() =
        runTest {
            val store = FakeDownloadStore()
            store.seed(record("c1", "Chapter 1"))
            store.seed(record("x1", "Chapter 1", of = SeriesRef("src", "m2"), title = "Another"))

            assertEquals(listOf("c1"), store.savedTitle(series)?.chapters?.map { it.id })
            assertEquals("Another", store.savedTitle(SeriesRef("src", "m2"))?.title)
        }

    @Test
    fun `the cover is the first address a download kept`() =
        runTest {
            val store = FakeDownloadStore()
            store.seed(record("c1", "Chapter 1", cover = null))
            store.seed(record("c2", "Chapter 2", cover = "https://cdn.example.com/m1.jpg"))

            assertEquals("https://cdn.example.com/m1.jpg", store.savedTitle(series)?.coverUrl)
        }

    @Test
    fun `a title with nothing completed has no saved title`() =
        runTest {
            val store = FakeDownloadStore()
            store.seed(record("c1", "Chapter 1", status = DownloadStatus.Downloading))

            assertNull(store.savedTitle(series))
            assertNull(store.savedTitle(SeriesRef("src", "nobody")))
        }
}
