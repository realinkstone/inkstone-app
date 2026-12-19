package moe.boundless.desktop.downloads

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.downloads.DownloadRecord
import moe.boundless.core.model.downloads.DownloadStatus
import moe.boundless.core.model.downloads.DownloadTrigger
import moe.boundless.desktop.platform.Notifier
import moe.boundless.feature.downloads.engine.DownloadEngineState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

private class Recording : Notifier {
    val log = mutableListOf<String>()

    override fun showProgress(tooltip: String) {
        log += "progress: $tooltip"
    }

    override fun notify(
        title: String,
        body: String,
        warning: Boolean,
    ) {
        log += "${if (warning) "warning" else "message"}: $title | $body"
    }

    override fun clear() {
        log += "clear"
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class DownloadWatcherTest {
    private fun record(
        id: String,
        status: DownloadStatus = DownloadStatus.Downloading,
        done: Int = 5,
    ) = DownloadRecord(
        chapter = ChapterRef(SeriesRef("alpha", "m1"), id),
        mangaTitle = "The Tower Beyond",
        chapterLabel = "Chapter $id",
        coverUrl = null,
        trigger = DownloadTrigger.Manual,
        status = status,
        pageCount = 20,
        downloadedPageCount = done,
    )

    private class Rig(
        val notifier: Recording = Recording(),
        val engine: MutableStateFlow<DownloadEngineState> = MutableStateFlow(DownloadEngineState()),
        val queue: MutableStateFlow<List<DownloadRecord>> = MutableStateFlow(emptyList()),
        val completed: MutableSet<String> = mutableSetOf(),
    ) {
        fun watcher() =
            DownloadWatcher(engine, queue, {
                completed.contains(it.chapterId)
            }, notifier, idleGrace = 8.seconds, messageTime = 8.seconds)
    }

    @Test
    fun `the tooltip follows the chapter that moves`() =
        runTest {
            val rig = Rig()
            val job = launch { rig.watcher().run() }
            val first = record("c1")
            rig.queue.value = listOf(first)
            rig.engine.value = DownloadEngineState(active = setOf(first.key))
            runCurrent()

            assertEquals("progress: Downloading chapters: The Tower Beyond, Chapter c1 (5 of 20)", rig.notifier.log.last())

            rig.queue.value = listOf(record("c1", done = 12))
            runCurrent()
            assertEquals("progress: Downloading chapters: The Tower Beyond, Chapter c1 (12 of 20)", rig.notifier.log.last())
            job.cancel()
        }

    @Test
    fun `a finished run says how many chapters came in and then lets the icon go`() =
        runTest {
            val rig = Rig()
            val job = launch { rig.watcher().run() }
            val first = record("c1")
            rig.queue.value = listOf(first)
            rig.engine.value = DownloadEngineState(active = setOf(first.key))
            runCurrent()
            rig.completed += "c1"
            rig.queue.value = emptyList()
            rig.engine.value = DownloadEngineState()
            runCurrent()

            // Nothing is said while the next chapter could still start.
            assertTrue(rig.notifier.log.none { it.startsWith("message") })

            advanceTimeBy(8.seconds + 1.seconds)
            runCurrent()
            assertEquals("message: Downloads finished | 1 chapter downloaded.", rig.notifier.log.last())

            advanceTimeBy(9.seconds)
            runCurrent()
            assertEquals("clear", rig.notifier.log.last())
            job.cancel()
        }

    @Test
    fun `a chapter the reader cancelled ends the run quietly`() =
        runTest {
            val rig = Rig()
            val job = launch { rig.watcher().run() }
            val first = record("c1")
            rig.queue.value = listOf(first)
            rig.engine.value = DownloadEngineState(active = setOf(first.key))
            runCurrent()
            rig.queue.value = emptyList()
            rig.engine.value = DownloadEngineState()
            runCurrent()
            advanceTimeBy(9.seconds)
            runCurrent()

            assertTrue(rig.notifier.log.none { it.startsWith("message") || it.startsWith("warning") })
            assertEquals("clear", rig.notifier.log.last())
            job.cancel()
        }

    @Test
    fun `a failed chapter is counted in the message`() =
        runTest {
            val rig = Rig()
            val job = launch { rig.watcher().run() }
            val first = record("c1")
            rig.queue.value = listOf(first)
            rig.engine.value = DownloadEngineState(active = setOf(first.key))
            runCurrent()
            rig.queue.value = listOf(record("c1", DownloadStatus.Failed))
            rig.engine.value = DownloadEngineState()
            runCurrent()
            advanceTimeBy(9.seconds)
            runCurrent()

            assertTrue(rig.notifier.log.any { it == "warning: Downloads finished | 1 chapter failed." }, rig.notifier.log.toString())
            job.cancel()
        }

    @Test
    fun `a queue that paused itself says why once`() =
        runTest {
            val rig = Rig()
            val job = launch { rig.watcher().run() }
            val notice = "Downloads paused after 3 chapters in a row failed on the network. Check your connection, then resume."
            rig.engine.value = DownloadEngineState(pauseNotice = notice)
            runCurrent()
            rig.queue.value = listOf(record("c2", DownloadStatus.Queued))
            runCurrent()

            assertEquals(1, rig.notifier.log.count { it.startsWith("warning: Downloads paused") })
            job.cancel()
        }

    @Test
    fun `a paused queue says nothing when its last chapter stops`() =
        runTest {
            val rig = Rig()
            val job = launch { rig.watcher().run() }
            val first = record("c1")
            rig.queue.value = listOf(first)
            rig.engine.value = DownloadEngineState(active = setOf(first.key))
            runCurrent()
            rig.queue.value = listOf(record("c1", DownloadStatus.Paused))
            rig.engine.value = DownloadEngineState()
            runCurrent()
            advanceTimeBy(9.seconds)
            runCurrent()

            assertTrue(rig.notifier.log.none { it.startsWith("message") || it.startsWith("warning") })
            job.cancel()
        }
}
