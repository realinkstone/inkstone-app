package moe.boundless.feature.reader.platform

import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.data.downloads.DownloadQueue
import moe.boundless.data.downloads.DownloadRequest
import moe.boundless.data.downloads.DownloadedChapters
import moe.boundless.data.downloads.SavedPages
import okio.Path.Companion.toPath
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DownloadSeamsTest {
    private val series = SeriesRef("ext", "m1")
    private val chapter = ChapterRef(series, "c1")

    private class Saved(
        private val pages: SavedPages? = null,
        private val text: String? = null,
    ) : DownloadedChapters {
        override suspend fun pagesOf(chapter: ChapterRef): SavedPages? = pages

        override suspend fun textOf(chapter: ChapterRef): String? = text
    }

    private class RecordingQueue : DownloadQueue {
        val requests = mutableListOf<DownloadRequest>()

        override suspend fun download(requests: List<DownloadRequest>) {
            this.requests += requests
        }

        override suspend fun autoDownload(
            requests: List<DownloadRequest>,
            fromLibraryUpdate: Boolean,
        ) = Unit

        override suspend fun cancel(chapter: ChapterRef) = Unit

        override suspend fun delete(chapters: List<ChapterRef>) = Unit
    }

    private fun listed() = SourceChapter("c1", "Chapter 1", 1.0, null, null, null)

    @Test
    fun `a saved novel chapter reads as its text with no pages`() =
        runTest {
            val content = DownloadedPagesFromStore(Saved(text = "Once upon a time.")).contentOf(chapter)

            assertEquals("Once upon a time.", content?.text)
            assertTrue(content?.pages?.isEmpty() == true)
        }

    @Test
    fun `saved comic pages read as file pages and no text`() =
        runTest {
            val pages = SavedPages(listOf("/d/0.img".toPath(), "/d/1.img".toPath()), scrambled = false)

            val content = DownloadedPagesFromStore(Saved(pages = pages)).contentOf(chapter)

            assertEquals(listOf("file:///d/0.img", "file:///d/1.img"), content?.pages)
            assertNull(content?.text)
        }

    @Test
    fun `a chapter with nothing saved is not answered`() =
        runTest {
            assertNull(DownloadedPagesFromStore(Saved()).contentOf(chapter))
        }

    @Test
    fun `the download button leaves a saved novel chapter alone and queues an unsaved one`() =
        runTest {
            val queue = RecordingQueue()

            val saved = DownloadNowQueue(queue, Saved(text = "Text.")).queue(series, "A Novel", null, listed())
            val fresh = DownloadNowQueue(queue, Saved()).queue(series, "A Novel", null, listed())

            assertEquals(DownloadNowResult.AlreadySaved, saved)
            assertEquals(DownloadNowResult.Queued, fresh)
            assertEquals(1, queue.requests.size)
        }
}
