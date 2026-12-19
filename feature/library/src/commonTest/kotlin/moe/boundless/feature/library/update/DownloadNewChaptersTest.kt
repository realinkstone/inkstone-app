package moe.boundless.feature.library.update

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.NoErrorLog
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.downloads.DownloadSettings
import moe.boundless.core.model.library.NewChapterArrival
import moe.boundless.core.preferences.DownloadPreferences
import moe.boundless.data.downloads.DownloadQueue
import moe.boundless.data.downloads.DownloadRequest
import moe.boundless.data.testing.FakeSourceClient
import moe.boundless.data.testing.FakeSourceRuntime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DownloadNewChaptersTest {
    private class RecordingQueue : DownloadQueue {
        val auto = ArrayList<Pair<List<DownloadRequest>, Boolean>>()

        override suspend fun download(requests: List<DownloadRequest>) = Unit

        override suspend fun autoDownload(
            requests: List<DownloadRequest>,
            fromLibraryUpdate: Boolean,
        ) {
            auto += requests to fromLibraryUpdate
        }

        override suspend fun cancel(chapter: ChapterRef) = Unit

        override suspend fun delete(chapters: List<ChapterRef>) = Unit
    }

    private class Prefs(
        initial: DownloadSettings,
    ) : DownloadPreferences {
        private val state = MutableStateFlow(initial)
        override val settings = state

        override suspend fun update(change: (DownloadSettings) -> DownloadSettings) {
            state.value = change(state.value)
        }
    }

    private fun chapter(
        id: String,
        number: Double,
    ) = SourceChapter(id, "Chapter $id", number, null, null, null)

    private val series = SeriesRef("ext", "m1")
    private val arrival = NewChapterArrival(series, "Berserk", delta = 2, contentRating = null)

    private fun sink(
        queue: RecordingQueue,
        enabled: Boolean = true,
        runtime: FakeSourceRuntime = runtimeWith(listOf(chapter("c3", 3.0), chapter("c1", 1.0), chapter("c2", 2.0), chapter("c4", 4.0))),
    ) = DownloadNewChapters(queue, runtime, Prefs(DownloadSettings(autoDownloadNewChapters = enabled)), NoErrorLog)

    private fun runtimeWith(chapters: List<SourceChapter>): FakeSourceRuntime {
        val client = FakeSourceClient("ext")
        client.chaptersHandler = { Outcome.Success(chapters) }
        return FakeSourceRuntime().also { it.clients["ext"] = client }
    }

    @Test
    fun `the newest chapters by number are queued as many as the title gained`() =
        runTest {
            val queue = RecordingQueue()

            sink(queue).arrived(listOf(arrival))

            val (requests, fromUpdate) = queue.auto.single()
            assertEquals(listOf("c3", "c4"), requests.map { it.chapter.chapterId })
            assertEquals("Berserk", requests.first().mangaTitle)
            assertTrue(fromUpdate)
        }

    @Test
    fun `nothing is queued while the setting is off`() =
        runTest {
            val queue = RecordingQueue()

            sink(queue, enabled = false).arrived(listOf(arrival))

            assertTrue(queue.auto.isEmpty())
        }

    @Test
    fun `a title whose source does not answer is left for the next check`() =
        runTest {
            val queue = RecordingQueue()
            val failing = FakeSourceRuntime().also { it.loadFailures["ext"] = AppError.Network("offline") }

            sink(queue, runtime = failing).arrived(listOf(arrival))

            assertTrue(queue.auto.isEmpty())
            assertEquals(
                DownloadSettings(autoDownloadNewChapters = true),
                Prefs(DownloadSettings(autoDownloadNewChapters = true)).settings.first(),
            )
        }

    private fun queued(chapters: List<SourceChapter>): List<String> {
        val queue = RecordingQueue()
        kotlinx.coroutines.test.runTest { sink(queue, runtime = runtimeWith(chapters)).arrived(listOf(arrival)) }
        return queue.auto
            .single()
            .first
            .map { it.chapter.chapterId }
    }

    @Test
    fun `chapters numbered zero come from the newest end of the source order`() {
        val list = listOf("c9", "c8", "c7", "c6").map { SourceChapter(it, "Ch $it", 0.0, null, null, null) }

        assertEquals(listOf("c8", "c9"), queued(list))
    }

    @Test
    fun `a back filled chapter is picked by release time and not by number`() {
        val list =
            listOf(
                SourceChapter("c5", "Five", 5.0, 5_000L, null, null),
                SourceChapter("c4", "Four", 4.0, 4_000L, null, null),
                SourceChapter("c2", "Two", 2.0, 9_000L, null, null),
                SourceChapter("c1", "One", 1.0, 1_000L, null, null),
            )

        assertEquals(listOf("c5", "c2"), queued(list))
    }

    @Test
    fun `a blank name falls back to the label of its place in the list`() {
        val queue = RecordingQueue()
        val list = listOf(SourceChapter("c2", "", 0.0, null, null, null), SourceChapter("c1", "", 0.0, null, null, null))

        kotlinx.coroutines.test.runTest { sink(queue, runtime = runtimeWith(list)).arrived(listOf(arrival)) }

        assertEquals(
            listOf("Chapter 1", "Chapter 2"),
            queue.auto
                .single()
                .first
                .map { it.chapterLabel }
                .sorted(),
        )
    }
}
