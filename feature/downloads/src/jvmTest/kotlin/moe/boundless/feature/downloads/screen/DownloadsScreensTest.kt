package moe.boundless.feature.downloads.screen

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.downloads.DownloadSettings
import moe.boundless.core.model.downloads.DownloadStatus
import moe.boundless.core.model.downloads.DownloadWait
import moe.boundless.core.model.downloads.MeteredPolicy
import moe.boundless.data.downloads.PageFetch
import moe.boundless.data.testing.FakeLibrary
import moe.boundless.data.testing.TestDispatcherProvider
import moe.boundless.data.testing.testNewEntry
import moe.boundless.feature.downloads.engine.EngineRig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class DownloadsScreensTest {
    private class Setup(
        val rig: EngineRig,
        val library: FakeLibrary,
        val queue: DownloadQueueViewModel,
        val downloads: DownloadsViewModel,
    )

    private fun screenTest(
        settings: DownloadSettings = DownloadSettings(retryDelayMs = 500),
        block: suspend TestScope.(Setup) -> Unit,
    ) = runTest {
        val rig = EngineRig(testScheduler, settings)
        Dispatchers.setMain(rig.dispatcher)
        try {
            val dispatchers = TestDispatcherProvider(rig.dispatcher)
            val library = FakeLibrary()
            val queue = DownloadQueueViewModel(rig.store, rig.engine, rig.preferences, dispatchers)
            val downloads = DownloadsViewModel(rig.store, rig.engine, rig.preferences, library, library, dispatchers)
            block(Setup(rig, library, queue, downloads))
        } finally {
            Dispatchers.resetMain()
            rig.close()
        }
    }

    @Test
    fun `the queue page lists waiting chapters then failed ones`() =
        screenTest(DownloadSettings(meteredPolicy = MeteredPolicy.Never, retryDelayMs = 500)) { s ->
            s.rig.network.current = moe.boundless.core.model.reader.NetworkClass.Cellular
            s.rig.engine.download(listOf(s.rig.request("c1"), s.rig.request("c2")))
            s.rig.store.fail(s.rig.chapter("c2"), "boom")
            advanceUntilIdle()

            val state = s.queue.state.value

            assertTrue(state.isLoaded)
            assertEquals(listOf("c1", "c2"), state.rows.map { it.chapter.chapterId })
            assertEquals(1, state.failedCount)
            assertEquals(listOf("c1"), state.reorderable.map { it.chapter.chapterId })
            assertEquals("boom", state.rows.last().error)
        }

    @Test
    fun `pause all and resume all reach the engine`() =
        screenTest { s ->
            s.queue.onEvent(DownloadQueueEvent.PauseAll)
            advanceUntilIdle()
            assertTrue(s.queue.state.value.isPaused)

            s.queue.onEvent(DownloadQueueEvent.ResumeAll)
            advanceUntilIdle()
            assertFalse(s.queue.state.value.isPaused)
        }

    @Test
    fun `retry all failed says how many were queued again`() =
        screenTest { s ->
            s.rig.fetcher.respond = { _, _ -> PageFetch.Status(404, null) }
            s.rig.engine.download(listOf(s.rig.request("c1"), s.rig.request("c2")))
            advanceUntilIdle()
            s.rig.fetcher.respond = { _, target ->
                okio.FileSystem.SYSTEM.write(target) { write(ByteArray(2)) }
                PageFetch.Saved(2)
            }

            s.queue.onEvent(DownloadQueueEvent.RetryAllFailed)
            advanceUntilIdle()

            assertEquals(
                "2 chapters queued again.",
                s.queue.state.value.message
                    ?.text,
            )
            assertEquals(DownloadStatus.Completed, s.rig.status(s.rig.chapter("c1")))
        }

    @Test
    fun `cancelling a row removes the chapter`() =
        screenTest(DownloadSettings(meteredPolicy = MeteredPolicy.Never, retryDelayMs = 500)) { s ->
            s.rig.network.current = moe.boundless.core.model.reader.NetworkClass.Cellular
            s.rig.engine.download(listOf(s.rig.request("c1")))
            advanceUntilIdle()
            val key =
                s.queue.state.value.rows
                    .single()
                    .key

            s.queue.onEvent(DownloadQueueEvent.Cancel(key))
            advanceUntilIdle()

            assertTrue(
                s.queue.state.value.rows
                    .isEmpty(),
            )
        }

    @Test
    fun `move to top puts a chapter first in the queue`() =
        screenTest(DownloadSettings(meteredPolicy = MeteredPolicy.Never, retryDelayMs = 500)) { s ->
            s.rig.network.current = moe.boundless.core.model.reader.NetworkClass.Cellular
            s.rig.engine.download(listOf(s.rig.request("c1"), s.rig.request("c2"), s.rig.request("c3")))
            advanceUntilIdle()
            val third =
                s.queue.state.value.rows
                    .last()
                    .key

            s.queue.onEvent(DownloadQueueEvent.MoveToTop(third))
            advanceUntilIdle()

            assertEquals(
                listOf("c3", "c1", "c2"),
                s.queue.state.value.rows
                    .map { it.chapter.chapterId },
            )
        }

    @Test
    fun `opening a series asks the shell to go there once`() =
        screenTest { s ->
            val series = SeriesRef("ext", "m1")

            s.queue.onEvent(DownloadQueueEvent.OpenSeries(series))
            val request = assertNotNull(s.queue.state.value.navRequest)
            assertEquals(DownloadQueueDestination.Series(series), request.destination)

            s.queue.onEvent(DownloadQueueEvent.NavHandled(request.id))
            assertNull(s.queue.state.value.navRequest)
        }

    @Test
    fun `the downloads page shows the settings the storage and the titles`() =
        screenTest { s ->
            s.rig.engine.download(listOf(s.rig.request("c1")))
            advanceUntilIdle()

            val state = s.downloads.state.value

            assertTrue(state.isLoaded)
            assertEquals(3, state.settings.pageThreads)
            assertEquals(30L, state.totalBytes)
            assertEquals(listOf("Title m1"), state.titles.map { it.title })
        }

    @Test
    fun `a setting that gates the queue is stored and wakes the engine`() =
        screenTest { s ->
            s.downloads.onEvent(DownloadsEvent.SetMeteredPolicy(MeteredPolicy.Ask))
            s.downloads.onEvent(DownloadsEvent.SetPageThreads(7))
            advanceUntilIdle()

            val settings = s.rig.settings()
            assertEquals(MeteredPolicy.Ask, settings.meteredPolicy)
            assertEquals(7, settings.pageThreads)
        }

    @Test
    fun `verify tells the reader what it found`() =
        screenTest { s ->
            s.rig.engine.download(listOf(s.rig.request("c1")))
            advanceUntilIdle()

            s.downloads.onEvent(DownloadsEvent.Verify)
            advanceUntilIdle()

            assertEquals(
                "All 1 downloaded chapters are intact.",
                s.downloads.state.value.message
                    ?.text,
            )
            assertNull(s.downloads.state.value.working)
        }

    @Test
    fun `deleting every download asks first and then deletes`() =
        screenTest { s ->
            s.rig.engine.download(listOf(s.rig.request("c1")))
            advanceUntilIdle()

            s.downloads.onEvent(DownloadsEvent.AskDeleteAll)
            assertEquals(DownloadsPending.DeleteAll, s.downloads.state.value.pending)
            s.downloads.onEvent(DownloadsEvent.DismissPending)
            assertNull(s.downloads.state.value.pending)
            assertEquals(
                1,
                s.rig.store
                    .all()
                    .size,
            )

            s.downloads.onEvent(DownloadsEvent.AskDeleteAll)
            s.downloads.onEvent(DownloadsEvent.ConfirmPending)
            advanceUntilIdle()

            assertTrue(
                s.rig.store
                    .all()
                    .isEmpty(),
            )
        }

    @Test
    fun `deleting one title removes only its chapters`() =
        screenTest { s ->
            s.rig.engine.download(listOf(s.rig.request("c1", manga = "m1"), s.rig.request("c1", manga = "m2")))
            advanceUntilIdle()

            s.downloads.onEvent(DownloadsEvent.AskDeleteTitle(SeriesRef("ext", "m1")))
            val pending = assertIs<DownloadsPending.DeleteTitle>(s.downloads.state.value.pending)
            assertEquals(1, pending.chapters)
            s.downloads.onEvent(DownloadsEvent.ConfirmPending)
            advanceUntilIdle()

            assertEquals(
                listOf("m2"),
                s.rig.store
                    .all()
                    .map { it.chapter.series.mangaId },
            )
        }

    @Test
    fun `download all missing counts the library titles and queues what is not tracked`() =
        screenTest { s ->
            s.library.seed(testNewEntry(mangaId = "t1", sourceId = "ext"))
            s.rig.clients
                .getValue("ext")
                .chaptersHandler = { _ ->
                Outcome.Success(listOf(SourceChapter("a", "A", 1.0, null, null, null)))
            }

            s.downloads.onEvent(DownloadsEvent.AskDownloadAllMissing)
            advanceUntilIdle()
            assertEquals(DownloadsPending.DownloadAllMissing(1), s.downloads.state.value.pending)

            s.downloads.onEvent(DownloadsEvent.ConfirmPending)
            advanceUntilIdle()

            assertEquals(
                "Queued 1 chapters from 1 titles.",
                s.downloads.state.value.message
                    ?.text,
            )
            assertEquals(DownloadStatus.Completed, s.rig.status(s.rig.chapter("a", "t1")))
        }

    // One page and no page retries, so a failed request fails the chapter at once and its retry is due 60 seconds later.
    private val oneTry = DownloadSettings(retryCount = 0, pageThreads = 1, retryDelayMs = 500)

    @Test
    fun `a failed chapter that waits for its retry says when and which attempt`() =
        screenTest(oneTry) { s ->
            s.rig.source("ext", pages = 1)
            s.rig.fetcher.respond = { _, _ -> PageFetch.Failed("offline") }
            s.rig.engine.download(listOf(s.rig.request("c1")))
            runCurrent()

            val row =
                s.queue.state.value.rows
                    .single()
            assertEquals(DownloadStatus.Failed, row.status)
            assertEquals(DownloadWait.Retry, row.wait)
            assertEquals(60_000L, row.retryAtEpochMillis)
            assertEquals(1, row.retryAttempt)
            assertEquals(3, row.retryLimit)
            assertFalse(row.gaveUp)
            assertEquals("1 page failed to download", row.error)
            assertEquals(1, s.queue.state.value.failedCount)
            assertEquals(1, s.downloads.state.value.failedCount)
        }

    @Test
    fun `a chapter that gave up says so and shows no countdown`() =
        screenTest(oneTry.copy(autoRetryAttempts = 1)) { s ->
            s.rig.source("ext", pages = 1)
            s.rig.fetcher.respond = { _, _ -> PageFetch.Failed("offline") }
            s.rig.engine.download(listOf(s.rig.request("c1")))
            runCurrent()
            advanceTimeBy(60_000)
            runCurrent()

            val row =
                s.queue.state.value.rows
                    .single()
            assertEquals(DownloadStatus.Failed, row.status)
            assertTrue(row.gaveUp)
            assertEquals(1, row.retryAttempt)
            assertNull(row.wait)
            assertNull(row.retryAtEpochMillis)
        }

    @Test
    fun `a failure that is not retried reads as a plain failure`() =
        screenTest(oneTry) { s ->
            s.rig.source("ext", pages = 1)
            s.rig.fetcher.respond = { _, _ -> PageFetch.Status(404, null) }
            s.rig.engine.download(listOf(s.rig.request("c1")))
            runCurrent()

            val row =
                s.queue.state.value.rows
                    .single()
            assertEquals(DownloadStatus.Failed, row.status)
            assertNull(row.wait)
            assertFalse(row.gaveUp)
            assertEquals(0, row.retryAttempt)
            assertEquals("1 page failed to download", row.error)
        }

    @Test
    fun `with the setting off a chapter that waited reads as a plain failure`() =
        screenTest(oneTry) { s ->
            s.rig.source("ext", pages = 1)
            s.rig.fetcher.respond = { _, _ -> PageFetch.Failed("offline") }
            s.rig.engine.download(listOf(s.rig.request("c1")))
            runCurrent()
            assertEquals(
                DownloadWait.Retry,
                s.queue.state.value.rows
                    .single()
                    .wait,
            )

            s.rig.preferences.update { it.copy(autoRetryFailed = false) }
            runCurrent()

            val row =
                s.queue.state.value.rows
                    .single()
            assertNull(row.wait)
            assertNull(row.retryAtEpochMillis)
            assertFalse(row.gaveUp)
            assertEquals("1 page failed to download", row.error)
        }

    @Test
    fun `the automatic retry switch and the number of attempts are stored inside their bounds`() =
        screenTest { s ->
            s.downloads.onEvent(DownloadsEvent.SetAutoRetryFailed(false))
            s.downloads.onEvent(DownloadsEvent.SetAutoRetryAttempts(7))
            advanceUntilIdle()

            val settings = s.rig.settings()
            assertFalse(settings.autoRetryFailed)
            assertEquals(7, settings.autoRetryAttempts)
            assertFalse(s.downloads.state.value.settings.autoRetryFailed)
            assertEquals(7, s.downloads.state.value.settings.autoRetryAttempts)

            s.downloads.onEvent(DownloadsEvent.SetAutoRetryAttempts(99))
            s.downloads.onEvent(DownloadsEvent.SetAutoRetryFailed(true))
            advanceUntilIdle()
            assertEquals(10, s.rig.settings().autoRetryAttempts)
            assertTrue(s.rig.settings().autoRetryFailed)
        }

    @Test
    fun `turning the switch off on the page drops the retries that wait`() =
        screenTest(oneTry) { s ->
            s.rig.source("ext", pages = 1)
            s.rig.fetcher.respond = { _, _ -> PageFetch.Failed("offline") }
            s.rig.engine.download(listOf(s.rig.request("c1")))
            runCurrent()
            assertTrue(assertNotNull(s.rig.record(s.rig.chapter("c1"))).isWaitingToRetry)

            s.downloads.onEvent(DownloadsEvent.SetAutoRetryFailed(false))
            runCurrent()

            val plain = assertNotNull(s.rig.record(s.rig.chapter("c1")))
            assertEquals(DownloadStatus.Failed, plain.status)
            assertFalse(plain.isWaitingToRetry)
            assertNull(plain.nextRetryAtEpochMillis)
        }

    @Test
    fun `sizes read in decimal units`() {
        assertEquals("0 B", formatBytes(0))
        assertEquals("999 B", formatBytes(999))
        assertEquals("1.5 KB", formatBytes(1_500))
        assertEquals("320.0 MB", formatBytes(320_000_000))
        assertEquals("1.4 GB", formatBytes(1_400_000_000))
    }
}
