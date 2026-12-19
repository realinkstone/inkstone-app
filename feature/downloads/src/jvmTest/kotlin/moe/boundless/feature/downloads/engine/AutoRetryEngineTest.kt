package moe.boundless.feature.downloads.engine

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.downloads.DownloadFailure
import moe.boundless.core.model.downloads.DownloadFailureKind
import moe.boundless.core.model.downloads.DownloadRecord
import moe.boundless.core.model.downloads.DownloadSettings
import moe.boundless.core.model.downloads.DownloadStatus
import moe.boundless.core.model.downloads.DownloadTrigger
import moe.boundless.core.model.downloads.DownloadWait
import moe.boundless.core.model.downloads.MeteredPolicy
import moe.boundless.core.model.reader.NetworkClass
import moe.boundless.data.downloads.PageFetch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/**
 * A chapter that fails on the network is tried again by itself: when, how often, through which gates, and what a failed chapter
 * keeps so a relaunch still knows. Every chapter here is one page and a page is not retried, so a failed request fails the chapter.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AutoRetryEngineTest {
    private val settings = DownloadSettings(retryCount = 0, pageThreads = 1, retryDelayMs = 500)

    private fun rigTest(
        settings: DownloadSettings = this.settings,
        block: suspend TestScope.(EngineRig) -> Unit,
    ) = runTest {
        val rig = EngineRig(testScheduler, settings)
        rig.source("ext", pages = 1)
        try {
            block(rig)
        } finally {
            rig.close()
        }
    }

    private fun EngineRig.failOnNetwork() {
        fetcher.respond = { _, _ -> PageFetch.Failed("offline") }
    }

    private fun EngineRig.work() {
        fetcher.respond = { _, target ->
            okio.FileSystem.SYSTEM.write(target) { write(ByteArray(2)) }
            PageFetch.Saved(2)
        }
    }

    private suspend fun EngineRig.stored(chapterId: String) = assertNotNull(record(chapter(chapterId)))

    // The wait to the first retry, and the next ones, are in the policy's own test. These are the engine's.

    @Test
    fun `a chapter that failed on the network waits a minute and is tried again`() =
        rigTest { rig ->
            rig.failOnNetwork()
            rig.engine.download(listOf(rig.request("c1")))
            runCurrent()

            val waiting = rig.stored("c1")
            assertEquals(DownloadStatus.Failed, waiting.status)
            assertEquals("1 page failed to download", waiting.errorMessage)
            assertEquals(DownloadFailureKind.Network, waiting.failureKind)
            assertEquals(1, waiting.attemptCount)
            assertEquals(60_000L, waiting.nextRetryAtEpochMillis)
            assertTrue(waiting.isWaitingToRetry)

            rig.work()
            advanceTimeBy(59_999)
            runCurrent()
            assertEquals(DownloadStatus.Failed, rig.status(rig.chapter("c1")))
            assertEquals(1, rig.fetcher.calls.size)

            advanceTimeBy(1)
            runCurrent()
            val done = rig.stored("c1")
            assertEquals(DownloadStatus.Completed, done.status)
            assertEquals(2, rig.fetcher.calls.size)
            assertEquals(0, done.attemptCount)
            assertNull(done.failureKind)
            assertNull(done.nextRetryAtEpochMillis)
        }

    @Test
    fun `each retry that fails waits longer than the one before and the last one gives up`() =
        rigTest(settings.copy(autoRetryAttempts = 5)) { rig ->
            rig.failOnNetwork()
            rig.engine.download(listOf(rig.request("c1")))
            runCurrent()

            val dues = ArrayList<Long>()
            repeat(5) {
                dues += assertNotNull(rig.stored("c1").nextRetryAtEpochMillis)
                advanceTimeBy(dues.last() - testScheduler.currentTime)
                runCurrent()
            }

            assertEquals(listOf(60_000L, 360_000L, 1_260_000L, 4_860_000L, 15_660_000L), dues)
            val gaveUp = rig.stored("c1")
            assertTrue(gaveUp.hasGivenUp)
            assertEquals(5, gaveUp.attemptCount)
            assertNull(gaveUp.nextRetryAtEpochMillis)
            assertEquals(6, rig.fetcher.calls.size)
        }

    @Test
    fun `a chapter whose attempts are used up stays failed and is never tried again`() =
        rigTest(settings.copy(autoRetryAttempts = 2)) { rig ->
            rig.failOnNetwork()
            rig.engine.download(listOf(rig.request("c1")))
            runCurrent()
            advanceTimeBy(60_000)
            runCurrent()
            advanceTimeBy(300_000)
            runCurrent()

            val gaveUp = rig.stored("c1")
            assertEquals(DownloadStatus.Failed, gaveUp.status)
            assertTrue(gaveUp.hasGivenUp)
            assertEquals(2, gaveUp.attemptCount)
            assertEquals("1 page failed to download", gaveUp.errorMessage)
            assertEquals(3, rig.fetcher.calls.size)

            rig.work()
            advanceTimeBy(12.hours.inWholeMilliseconds)
            runCurrent()

            assertEquals(3, rig.fetcher.calls.size)
            assertEquals(DownloadStatus.Failed, rig.status(rig.chapter("c1")))
            assertNull(
                rig.retryScheduler.calls
                    .last()
                    .atEpochMillis,
            )
        }

    @Test
    fun `one attempt allowed is one retry and then the chapter gives up`() =
        rigTest(settings.copy(autoRetryAttempts = 1)) { rig ->
            rig.failOnNetwork()
            rig.engine.download(listOf(rig.request("c1")))
            runCurrent()
            advanceTimeBy(60_000)
            runCurrent()

            assertTrue(rig.stored("c1").hasGivenUp)
            assertEquals(1, rig.stored("c1").attemptCount)
            assertEquals(2, rig.fetcher.calls.size)
        }

    @Test
    fun `a failure that waiting cannot fix is never tried again by itself`() =
        rigTest { rig ->
            rig.fetcher.respond = { _, _ -> PageFetch.Status(404, null) }
            rig.engine.download(listOf(rig.request("c1")))
            runCurrent()

            val failed = rig.stored("c1")
            assertEquals(DownloadStatus.Failed, failed.status)
            assertEquals(DownloadFailureKind.Permanent, failed.failureKind)
            assertEquals(0, failed.attemptCount)
            assertNull(failed.nextRetryAtEpochMillis)
            assertFalse(failed.isWaitingToRetry)
            assertFalse(failed.hasGivenUp)

            advanceTimeBy(12.hours.inWholeMilliseconds)
            runCurrent()

            assertEquals(1, rig.fetcher.calls.size)
            assertEquals(DownloadStatus.Failed, rig.status(rig.chapter("c1")))
            assertTrue(rig.retryScheduler.calls.none { it.atEpochMillis != null })
        }

    @Test
    fun `only no response a 408 a 429 and a 5xx wait for another try`() =
        rigTest { rig ->
            val codes = listOf(408, 429, 500, 502, 503, 504, 400, 401, 403, 404, 410)
            // The chapter id is the fifth part of the page address.
            rig.fetcher.respond = { request, _ ->
                PageFetch.Status(
                    request.url
                        .split("/")[5]
                        .removePrefix("c")
                        .toInt(),
                    null,
                )
            }
            rig.engine.download(codes.map { rig.request("c$it") })
            runCurrent()

            for (code in codes) {
                val record = rig.stored("c$code")
                val retryable = code == 408 || code == 429 || code >= 500
                val kind = if (retryable) DownloadFailureKind.Network else DownloadFailureKind.Permanent
                assertEquals(kind, record.failureKind, "HTTP $code")
                assertEquals(retryable, record.isWaitingToRetry, "HTTP $code")
            }
        }

    @Test
    fun `an empty page and a chapter with no pages are permanent`() =
        rigTest { rig ->
            rig.source("ext", pages = 1) { _, chapter ->
                if (chapter == "none") {
                    Outcome.Success(ChapterContent(emptyList(), null, null))
                } else {
                    Outcome.Success(ChapterContent(listOf("https://img.example/p.jpg"), null, null))
                }
            }
            rig.fetcher.respond = { _, target ->
                okio.FileSystem.SYSTEM.write(target) { }
                PageFetch.Saved(0)
            }
            rig.engine.download(listOf(rig.request("empty"), rig.request("none")))
            runCurrent()

            for (id in listOf("empty", "none")) {
                assertEquals(DownloadFailureKind.Permanent, rig.stored(id).failureKind, id)
                assertFalse(rig.stored(id).isWaitingToRetry, id)
            }
        }

    @Test
    fun `a source that is not installed is permanent`() =
        rigTest { rig ->
            rig.installed.remove("ext")
            rig.engine.download(listOf(rig.request("c1")))
            runCurrent()

            assertEquals(DownloadFailureKind.Permanent, rig.stored("c1").failureKind)
            assertFalse(rig.stored("c1").isWaitingToRetry)
        }

    @Test
    fun `a chapter whose page list failed on the network waits and one the source rejected does not`() =
        rigTest { rig ->
            rig.source("ext", pages = 1) { _, chapter ->
                Outcome.Failure(
                    when (chapter) {
                        "net" -> AppError.Network("timed out")
                        "busy" -> AppError.Http(503, "busy")
                        "gone" -> AppError.Http(404, "gone")
                        "shape" -> AppError.Parse("bad shape")
                        else -> AppError.Source("script failed")
                    },
                )
            }
            rig.engine.download(listOf("net", "busy", "gone", "shape", "script").map { rig.request(it) })
            runCurrent()

            assertTrue(rig.stored("net").isWaitingToRetry)
            assertTrue(rig.stored("busy").isWaitingToRetry)
            for (id in listOf("gone", "shape", "script")) {
                assertEquals(DownloadFailureKind.Permanent, rig.stored(id).failureKind, id)
                assertFalse(rig.stored(id).isWaitingToRetry, id)
            }
        }

    @Test
    fun `a tap on Retry tries a waiting chapter at once`() =
        rigTest { rig ->
            rig.failOnNetwork()
            rig.engine.download(listOf(rig.request("c1")))
            runCurrent()
            rig.work()

            rig.engine.retry(rig.chapter("c1"))
            runCurrent()

            assertEquals(DownloadStatus.Completed, rig.status(rig.chapter("c1")))
            advanceTimeBy(2.hours.inWholeMilliseconds)
            runCurrent()
            assertEquals(2, rig.fetcher.calls.size)
        }

    @Test
    fun `a tap on Retry starts the count over for a chapter that gave up`() =
        rigTest(settings.copy(autoRetryAttempts = 1)) { rig ->
            rig.failOnNetwork()
            rig.engine.download(listOf(rig.request("c1")))
            runCurrent()
            advanceTimeBy(60_000)
            runCurrent()
            assertTrue(rig.stored("c1").hasGivenUp)

            rig.engine.retry(rig.chapter("c1"))
            runCurrent()

            val again = rig.stored("c1")
            assertEquals(DownloadStatus.Failed, again.status)
            assertFalse(again.hasGivenUp)
            assertEquals(1, again.attemptCount)
            assertEquals(testScheduler.currentTime + 60_000L, again.nextRetryAtEpochMillis)
            assertEquals(3, rig.fetcher.calls.size)
        }

    @Test
    fun `retry failed puts every failed chapter back with its count reset`() =
        rigTest { rig ->
            rig.seedWaiting("c1", attempt = 2, dueAt = 9_000_000L)
            val gaveUp = rig.chapter("c2")
            rig.store.enqueue(DownloadRecord(gaveUp, "Title m1", "Chapter c2", null, DownloadTrigger.Manual))
            rig.store.fail(gaveUp, "x", 0L, DownloadFailure(DownloadFailureKind.Network, 3, null))
            val permanent = rig.chapter("c3")
            rig.store.enqueue(DownloadRecord(permanent, "Title m1", "Chapter c3", null, DownloadTrigger.Manual))
            rig.store.fail(permanent, "x", 0L, DownloadFailure(DownloadFailureKind.Permanent))
            rig.work()

            assertEquals(3, rig.engine.retryAllFailed())
            runCurrent()

            for (id in listOf("c1", "c2", "c3")) {
                val done = rig.stored(id)
                assertEquals(DownloadStatus.Completed, done.status, id)
                assertEquals(0, done.attemptCount, id)
                assertNull(done.failureKind, id)
            }
        }

    @Test
    fun `a new request for a chapter that waits for its retry starts it again at once`() =
        rigTest { rig ->
            rig.failOnNetwork()
            rig.engine.download(listOf(rig.request("c1")))
            runCurrent()
            rig.work()

            rig.engine.download(listOf(rig.request("c1")))
            runCurrent()

            assertEquals(DownloadStatus.Completed, rig.status(rig.chapter("c1")))
            assertEquals(0, rig.stored("c1").attemptCount)
            advanceTimeBy(2.hours.inWholeMilliseconds)
            runCurrent()
            assertEquals(2, rig.fetcher.calls.size)
        }

    @Test
    fun `a chapter removed while it waits is not tried again`() =
        rigTest { rig ->
            rig.failOnNetwork()
            rig.engine.download(listOf(rig.request("c1")))
            runCurrent()

            rig.engine.cancel(rig.chapter("c1"))
            rig.work()
            advanceTimeBy(2.hours.inWholeMilliseconds)
            runCurrent()

            assertNull(rig.record(rig.chapter("c1")))
            assertEquals(1, rig.fetcher.calls.size)
            assertNull(
                rig.retryScheduler.calls
                    .last()
                    .atEpochMillis,
            )
        }

    @Test
    fun `a retry held back by the Wi-Fi gate spends no attempt and goes on when Wi-Fi is back`() =
        rigTest(settings.copy(wifiOnlyForAutoDownloads = true)) { rig ->
            rig.failOnNetwork()
            rig.engine.autoDownload(listOf(rig.request("c1")))
            runCurrent()
            assertEquals(1, rig.stored("c1").attemptCount)

            rig.network.move(NetworkClass.Cellular)
            advanceTimeBy(60_000)
            runCurrent()

            val held = rig.stored("c1")
            assertEquals(DownloadStatus.Queued, held.status)
            assertEquals(1, held.attemptCount)
            assertEquals(1, rig.fetcher.calls.size)
            assertEquals(DownloadWait.Wifi, rig.engine.state.value.waits[held.key])

            advanceTimeBy(1.hours.inWholeMilliseconds)
            runCurrent()
            assertEquals(DownloadStatus.Queued, rig.status(rig.chapter("c1")))
            assertEquals(1, rig.stored("c1").attemptCount)

            rig.work()
            rig.network.move(NetworkClass.Wifi)
            runCurrent()

            assertEquals(DownloadStatus.Completed, rig.status(rig.chapter("c1")))
            assertEquals(2, rig.fetcher.calls.size)
        }

    @Test
    fun `a retry held back by never on cellular spends no attempt either`() =
        rigTest(settings.copy(meteredPolicy = MeteredPolicy.Never)) { rig ->
            rig.failOnNetwork()
            rig.engine.download(listOf(rig.request("c1")))
            runCurrent()

            rig.network.move(NetworkClass.Cellular)
            advanceTimeBy(60_000)
            runCurrent()

            assertEquals(DownloadStatus.Queued, rig.status(rig.chapter("c1")))
            assertEquals(1, rig.stored("c1").attemptCount)
            assertEquals(1, rig.fetcher.calls.size)

            rig.work()
            rig.network.move(NetworkClass.Wifi)
            runCurrent()
            assertEquals(DownloadStatus.Completed, rig.status(rig.chapter("c1")))
        }

    @Test
    fun `a failure with no link spends no attempt and waits for the link`() =
        rigTest { rig ->
            rig.network.current = NetworkClass.None
            rig.failOnNetwork()
            rig.engine.download(listOf(rig.request("c1")))
            runCurrent()

            val parked = rig.stored("c1")
            assertEquals(DownloadStatus.Failed, parked.status)
            assertEquals(1, parked.attemptCount)
            assertEquals(0L, parked.nextRetryAtEpochMillis)

            advanceTimeBy(10.hours.inWholeMilliseconds)
            runCurrent()
            assertEquals(1, rig.fetcher.calls.size)
            assertEquals(DownloadStatus.Failed, rig.status(rig.chapter("c1")))

            rig.work()
            rig.network.move(NetworkClass.Wifi)
            runCurrent()

            assertEquals(DownloadStatus.Completed, rig.status(rig.chapter("c1")))
            assertEquals(2, rig.fetcher.calls.size)
        }

    @Test
    fun `a retry that comes due with no link waits for the link and spends nothing`() =
        rigTest { rig ->
            rig.failOnNetwork()
            rig.engine.download(listOf(rig.request("c1")))
            runCurrent()

            rig.network.move(NetworkClass.None)
            advanceTimeBy(60_000)
            runCurrent()

            val waiting = rig.stored("c1")
            assertEquals(DownloadStatus.Failed, waiting.status)
            assertEquals(1, waiting.attemptCount)
            assertEquals(1, rig.fetcher.calls.size)

            advanceTimeBy(1.hours.inWholeMilliseconds)
            runCurrent()
            assertEquals(1, rig.fetcher.calls.size)

            rig.work()
            rig.network.move(NetworkClass.Wifi)
            runCurrent()
            assertEquals(DownloadStatus.Completed, rig.status(rig.chapter("c1")))
        }

    @Test
    fun `the first try after a failure with no link spends the attempt when it fails with a link`() =
        rigTest { rig ->
            rig.network.current = NetworkClass.None
            rig.failOnNetwork()
            rig.engine.download(listOf(rig.request("c1")))
            runCurrent()

            rig.network.move(NetworkClass.Wifi)
            runCurrent()

            val second = rig.stored("c1")
            assertEquals(2, rig.fetcher.calls.size)
            assertEquals(2, second.attemptCount)
            assertEquals(testScheduler.currentTime + 300_000L, second.nextRetryAtEpochMillis)
        }

    @Test
    fun `a chapter whose retry came due while the app was away is tried again at launch`() =
        rigTest { rig ->
            advanceTimeBy(5_000)
            rig.seedWaiting("c1", attempt = 1, dueAt = 4_000L)
            rig.seedWaiting("c2", attempt = 2, dueAt = 600_000L)
            rig.work()

            rig.engine.resumeAfterLaunch()
            runCurrent()

            assertEquals(DownloadStatus.Completed, rig.status(rig.chapter("c1")))
            assertEquals(DownloadStatus.Failed, rig.status(rig.chapter("c2")))

            advanceTimeBy(594_999)
            runCurrent()
            assertEquals(DownloadStatus.Failed, rig.status(rig.chapter("c2")))
            advanceTimeBy(1)
            runCurrent()
            assertEquals(DownloadStatus.Completed, rig.status(rig.chapter("c2")))
        }

    @Test
    fun `coming back to the front runs the sweep`() =
        rigTest { rig ->
            rig.seedWaiting("c1", attempt = 1, dueAt = 0L)
            rig.work()

            rig.engine.wake()
            runCurrent()

            assertEquals(DownloadStatus.Completed, rig.status(rig.chapter("c1")))
        }

    @Test
    fun `turning the setting off drops the retries that wait and nothing is tried again`() =
        rigTest { rig ->
            rig.failOnNetwork()
            rig.engine.download(listOf(rig.request("c1")))
            runCurrent()
            assertTrue(rig.stored("c1").isWaitingToRetry)

            rig.preferences.update { it.copy(autoRetryFailed = false) }
            rig.engine.wake()
            runCurrent()

            val plain = rig.stored("c1")
            assertEquals(DownloadStatus.Failed, plain.status)
            assertEquals("1 page failed to download", plain.errorMessage)
            assertNull(plain.failureKind)
            assertEquals(0, plain.attemptCount)
            assertNull(plain.nextRetryAtEpochMillis)

            rig.work()
            advanceTimeBy(12.hours.inWholeMilliseconds)
            runCurrent()
            assertEquals(1, rig.fetcher.calls.size)
            assertNull(
                rig.retryScheduler.calls
                    .last()
                    .atEpochMillis,
            )
        }

    @Test
    fun `with the setting off a network failure is a plain failure`() =
        rigTest(settings.copy(autoRetryFailed = false)) { rig ->
            rig.failOnNetwork()
            rig.engine.download(listOf(rig.request("c1")))
            advanceUntilIdle()

            val failed = rig.stored("c1")
            assertEquals(DownloadStatus.Failed, failed.status)
            assertEquals(DownloadFailureKind.Network, failed.failureKind)
            assertEquals(0, failed.attemptCount)
            assertNull(failed.nextRetryAtEpochMillis)
            assertFalse(failed.isWaitingToRetry)
            assertFalse(failed.hasGivenUp)
            assertEquals(1, rig.fetcher.calls.size)
            assertTrue(rig.retryScheduler.calls.none { it.atEpochMillis != null })
        }

    @Test
    fun `nothing is tried again while the queue is paused and it goes on after Resume All`() =
        rigTest { rig ->
            rig.failOnNetwork()
            rig.engine.download(listOf(rig.request("c1")))
            runCurrent()
            rig.engine.pauseAll()
            rig.work()

            advanceTimeBy(5.minutes.inWholeMilliseconds)
            runCurrent()
            assertEquals(DownloadStatus.Failed, rig.status(rig.chapter("c1")))
            assertEquals(1, rig.fetcher.calls.size)

            rig.engine.resumeAll()
            runCurrent()

            assertEquals(DownloadStatus.Completed, rig.status(rig.chapter("c1")))
        }

    @Test
    fun `chapters waiting for a retry are not held against the connection`() =
        rigTest { rig ->
            rig.failOnNetwork()
            rig.engine.download(listOf("c1", "c2", "c3", "c4").map { rig.request(it) })
            runCurrent()

            assertFalse(rig.store.isPaused())
            assertNull(rig.engine.state.value.pauseNotice)
            for (id in listOf("c1", "c2", "c3", "c4")) assertTrue(rig.stored(id).isWaitingToRetry, id)
            assertEquals(4, rig.fetcher.calls.size)
        }

    @Test
    fun `chapters that gave up still pause the queue after three in a row`() =
        rigTest(settings.copy(autoRetryAttempts = 1)) { rig ->
            rig.failOnNetwork()
            rig.engine.download(listOf("c1", "c2", "c3", "c4").map { rig.request(it) })
            runCurrent()
            assertFalse(rig.store.isPaused())

            advanceTimeBy(60_000)
            runCurrent()

            assertTrue(rig.store.isPaused())
            assertNotNull(rig.engine.state.value.pauseNotice)
            for (id in listOf("c1", "c2", "c3")) assertTrue(rig.stored(id).hasGivenUp, id)
            assertEquals(DownloadStatus.Queued, rig.status(rig.chapter("c4")))

            rig.work()
            rig.engine.resumeAll()
            runCurrent()
            assertEquals(DownloadStatus.Completed, rig.status(rig.chapter("c4")))
        }

    @Test
    fun `a chapter that verify found without its files is not tried again by itself`() =
        rigTest { rig ->
            rig.work()
            rig.engine.download(listOf(rig.request("c1")))
            advanceUntilIdle()
            okio.FileSystem.SYSTEM.delete(rig.files.pageFile(rig.chapter("c1"), 0))

            rig.engine.verify()
            advanceTimeBy(12.hours.inWholeMilliseconds)
            runCurrent()

            val failed = rig.stored("c1")
            assertEquals(DownloadStatus.Failed, failed.status)
            assertNull(failed.failureKind)
            assertEquals(1, rig.fetcher.calls.size)
        }

    @Test
    fun `the platform is asked once for the earliest retry and told to stop when none waits`() =
        rigTest { rig ->
            rig.failOnNetwork()
            rig.engine.download(listOf(rig.request("c1")))
            runCurrent()
            rig.engine.wake()
            runCurrent()
            rig.engine.wake()
            runCurrent()

            assertEquals(listOf(RecordingRetryScheduler.Call(60_000L, false)), rig.retryScheduler.calls)

            rig.work()
            advanceTimeBy(60_000)
            runCurrent()

            assertEquals(DownloadStatus.Completed, rig.status(rig.chapter("c1")))
            val asked = RecordingRetryScheduler.Call(60_000L, false)
            assertEquals(listOf(asked, RecordingRetryScheduler.Call(null, false)), rig.retryScheduler.calls)
        }

    @Test
    fun `the platform is asked for the earliest of several retries`() =
        rigTest { rig ->
            rig.seedWaiting("c1", attempt = 2, dueAt = 900_000L)
            rig.seedWaiting("c2", attempt = 1, dueAt = 300_000L)

            rig.engine.resumeAfterLaunch()
            runCurrent()

            assertEquals(listOf(RecordingRetryScheduler.Call(300_000L, false)), rig.retryScheduler.calls)
        }

    private suspend fun TestScope.unmeteredAsked(
        settings: DownloadSettings,
        automatic: Boolean,
    ): Boolean {
        val rig = EngineRig(testScheduler, settings)
        try {
            rig.source("ext", pages = 1)
            rig.failOnNetwork()
            val requests = listOf(rig.request("c1"))
            if (automatic) rig.engine.autoDownload(requests) else rig.engine.download(requests)
            runCurrent()
            return rig.retryScheduler.calls
                .single()
                .unmeteredOnly
        } finally {
            rig.close()
        }
    }

    @Test
    fun `the platform waits for any link when the gates let a waiting chapter use mobile data`() =
        runTest {
            assertFalse(unmeteredAsked(settings, automatic = false))
            assertFalse(unmeteredAsked(settings.copy(wifiOnlyForAutoDownloads = true), automatic = false))
        }

    @Test
    fun `the platform waits for an unmetered link when the gates would hold every waiting chapter on mobile data`() =
        runTest {
            assertTrue(unmeteredAsked(settings.copy(meteredPolicy = MeteredPolicy.Never), automatic = false))
            assertTrue(unmeteredAsked(settings.copy(meteredPolicy = MeteredPolicy.Ask), automatic = false))
            assertTrue(unmeteredAsked(settings.copy(wifiOnlyForAutoDownloads = true), automatic = true))
        }

    @Test
    fun `a background run wakes the queue and stays until the chapters it started are done`() =
        rigTest { rig ->
            rig.seedWaiting("c1", attempt = 1, dueAt = 0L)
            val gate = CompletableDeferred<Unit>()
            rig.fetcher.respond = { _, target ->
                gate.await()
                okio.FileSystem.SYSTEM.write(target) { write(ByteArray(2)) }
                PageFetch.Saved(2)
            }

            val run = async { rig.engine.runUntilIdle(10.minutes) }
            runCurrent()

            assertFalse(run.isCompleted)
            assertEquals(DownloadStatus.Downloading, rig.status(rig.chapter("c1")))

            gate.complete(Unit)
            advanceUntilIdle()

            assertTrue(run.isCompleted)
            assertEquals(DownloadStatus.Completed, rig.status(rig.chapter("c1")))
        }

    @Test
    fun `a background run with nothing to do returns after a short wait`() =
        rigTest { rig ->
            val before = testScheduler.currentTime

            rig.engine.runUntilIdle(10.minutes)

            assertEquals(8_000L, testScheduler.currentTime - before)
        }

    @Test
    fun `a background run stops waiting at its limit`() =
        rigTest { rig ->
            rig.seedWaiting("c1", attempt = 1, dueAt = 0L)
            rig.fetcher.respond = { _, _ -> awaitCancellation() }
            val before = testScheduler.currentTime

            rig.engine.runUntilIdle(1.minutes)

            assertEquals(60_000L, testScheduler.currentTime - before)
            assertEquals(DownloadStatus.Downloading, rig.status(rig.chapter("c1")))
        }
}
