package moe.boundless.feature.downloads.engine

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.downloads.AutoDownloadScope
import moe.boundless.core.model.downloads.DownloadGate
import moe.boundless.core.model.downloads.DownloadPaths
import moe.boundless.core.model.downloads.DownloadSettings
import moe.boundless.core.model.downloads.DownloadStatus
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
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalCoroutinesApi::class)
class DownloadEngineTest {
    private fun rigTest(
        settings: DownloadSettings = DownloadSettings(retryDelayMs = 500),
        suspendingPauseCheck: Boolean = false,
        block: suspend TestScope.(EngineRig) -> Unit,
    ) = runTest {
        val rig = EngineRig(testScheduler, settings, suspendingPauseCheck)
        try {
            block(rig)
        } finally {
            rig.close()
        }
    }

    @Test
    fun `a chapter downloads page by page and completes`() =
        rigTest { rig ->
            rig.engine.download(listOf(rig.request("c1")))
            advanceUntilIdle()

            val record = assertNotNull(rig.record(rig.chapter("c1")))
            assertEquals(DownloadStatus.Completed, record.status)
            assertEquals(3, record.pageCount)
            assertEquals(3, record.downloadedPageCount)
            assertEquals(30L, record.byteSize)
            assertNotNull(rig.files.pagePaths(rig.chapter("c1"), 3))
            assertTrue(
                rig.engine.state.value.active
                    .isEmpty(),
            )
            assertEquals(3, rig.fetcher.calls.size)
        }

    @Test
    fun `progress is written once a second and flushed at the end of the chapter`() =
        rigTest { rig ->
            rig.source("ext", pages = 20)
            rig.fetcher.respond = { _, target ->
                kotlinx.coroutines.delay(100)
                okio.FileSystem.SYSTEM.write(target) { write(ByteArray(10) { 1 }) }
                PageFetch.Saved(10L)
            }
            rig.engine.download(listOf(rig.request("c1")))
            advanceUntilIdle()

            val writes = rig.hooks.progressWrites
            assertEquals(DownloadStatus.Completed, rig.status(rig.chapter("c1")))
            assertTrue(writes.size < 8, "writes were $writes")
            assertEquals(20, writes.last())
        }

    @Test
    fun `a page that already exists is not fetched again`() =
        rigTest { rig ->
            rig.files.prepare(rig.chapter("c1"))
            okio.FileSystem.SYSTEM.write(rig.files.pageFile(rig.chapter("c1"), 0)) { write(ByteArray(4)) }

            rig.engine.download(listOf(rig.request("c1")))
            advanceUntilIdle()

            assertEquals(2, rig.fetcher.calls.size)
            assertEquals(DownloadStatus.Completed, rig.status(rig.chapter("c1")))
        }

    @Test
    fun `a scrambled page is put back in order before it is kept`() =
        rigTest { rig ->
            rig.source("ext", pages = 1, scrambled = true)
            rig.fetcher.respond = { _, target ->
                okio.FileSystem.SYSTEM.write(target) { write(byteArrayOf(1, 2, 3)) }
                PageFetch.Saved(3, mapOf("x-seed" to "42"))
            }

            rig.engine.download(listOf(rig.request("c1")))
            advanceUntilIdle()

            val record = assertNotNull(rig.record(rig.chapter("c1")))
            assertEquals(DownloadStatus.Completed, record.status)
            assertFalse(record.scrambled)
            assertEquals(listOf(mapOf("x-seed" to "42")), rig.descrambler.calls)
            assertEquals(
                listOf<Byte>(3, 2, 1),
                okio.FileSystem.SYSTEM
                    .read(rig.files.pageFile(rig.chapter("c1"), 0)) { readByteArray() }
                    .toList(),
            )
        }

    @Test
    fun `a page that cannot be put back in order fails the chapter without keeping the page`() =
        rigTest { rig ->
            rig.source("ext", pages = 1, scrambled = true)
            rig.descrambler.failWith = AppError.Parse("bad layer")

            rig.engine.download(listOf(rig.request("c1")))
            advanceUntilIdle()

            assertEquals(DownloadStatus.Failed, rig.status(rig.chapter("c1")))
            assertEquals(listOf(0), rig.files.missingPages(rig.chapter("c1"), 1))
        }

    @Test
    fun `a plain source is never sent to the descrambler`() =
        rigTest { rig ->
            rig.engine.download(listOf(rig.request("c1")))
            advanceUntilIdle()

            assertTrue(rig.descrambler.calls.isEmpty())
        }

    @Test
    fun `one title downloads one chapter at a time`() =
        rigTest { rig ->
            val gate = CompletableDeferred<Unit>()
            var inFlight = 0
            var peak = 0
            rig.fetcher.respond = { _, target ->
                inFlight++
                peak = maxOf(peak, inFlight)
                gate.await()
                okio.FileSystem.SYSTEM.write(target) { write(ByteArray(5)) }
                inFlight--
                PageFetch.Saved(5)
            }
            rig.preferences.update { it.copy(pageThreads = 1) }

            rig.engine.download(listOf(rig.request("c1"), rig.request("c2")))
            runCurrent()

            assertEquals(DownloadStatus.Downloading, rig.status(rig.chapter("c1")))
            assertEquals(DownloadStatus.Queued, rig.status(rig.chapter("c2")))
            assertEquals(1, peak)

            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(DownloadStatus.Completed, rig.status(rig.chapter("c1")))
            assertEquals(DownloadStatus.Completed, rig.status(rig.chapter("c2")))
        }

    @Test
    fun `concurrent series lets two titles download together`() =
        rigTest(DownloadSettings(maxActiveSeries = 2, retryDelayMs = 500)) { rig ->
            val gate = CompletableDeferred<Unit>()
            rig.fetcher.respond = { _, target ->
                gate.await()
                okio.FileSystem.SYSTEM.write(target) { write(ByteArray(5)) }
                PageFetch.Saved(5)
            }

            rig.engine.download(listOf(rig.request("c1", manga = "m1"), rig.request("c1", manga = "m2")))
            runCurrent()

            assertEquals(DownloadStatus.Downloading, rig.status(rig.chapter("c1", "m1")))
            assertEquals(DownloadStatus.Downloading, rig.status(rig.chapter("c1", "m2")))
            gate.complete(Unit)
            advanceUntilIdle()
        }

    @Test
    fun `a page that answers 404 fails the chapter and keeps the pages that came`() =
        rigTest { rig ->
            rig.fetcher.respond = { request, target ->
                if (request.url.endsWith("/1.jpg")) {
                    PageFetch.Status(404, null)
                } else {
                    okio.FileSystem.SYSTEM.write(target) { write(ByteArray(7)) }
                    PageFetch.Saved(7)
                }
            }

            rig.engine.download(listOf(rig.request("c1")))
            advanceUntilIdle()

            val record = assertNotNull(rig.record(rig.chapter("c1")))
            assertEquals(DownloadStatus.Failed, record.status)
            assertEquals("1 page failed to download", record.errorMessage)
            assertEquals(14L, record.byteSize)
            assertEquals(listOf(1), rig.files.missingPages(rig.chapter("c1"), 3))
        }

    @Test
    fun `a 503 is retried after the doubling wait and then succeeds`() =
        rigTest { rig ->
            var tries = 0
            rig.fetcher.respond = { _, target ->
                tries++
                if (tries <= 2) {
                    PageFetch.Status(503, null)
                } else {
                    okio.FileSystem.SYSTEM.write(target) { write(ByteArray(3)) }
                    PageFetch.Saved(3)
                }
            }
            rig.source("ext", pages = 1)

            rig.engine.download(listOf(rig.request("c1")))
            runCurrent()
            assertEquals(1, tries)
            advanceTimeBy(499)
            runCurrent()
            assertEquals(1, tries)
            advanceTimeBy(1)
            runCurrent()
            assertEquals(2, tries)
            advanceTimeBy(1000)
            runCurrent()
            assertEquals(3, tries)
            advanceUntilIdle()

            assertEquals(DownloadStatus.Completed, rig.status(rig.chapter("c1")))
        }

    @Test
    fun `a retry after header holds the page back for that long`() =
        rigTest { rig ->
            var tries = 0
            rig.fetcher.respond = { _, target ->
                tries++
                if (tries == 1) {
                    PageFetch.Status(429, "30")
                } else {
                    okio.FileSystem.SYSTEM.write(target) { write(ByteArray(3)) }
                    PageFetch.Saved(3)
                }
            }
            rig.source("ext", pages = 1)

            rig.engine.download(listOf(rig.request("c1")))
            runCurrent()
            advanceTimeBy(29_999)
            runCurrent()
            assertEquals(1, tries)
            advanceTimeBy(1)
            runCurrent()
            assertEquals(2, tries)
            advanceUntilIdle()
        }

    @Test
    fun `a page that keeps failing gives up after the retry count`() =
        rigTest(DownloadSettings(retryCount = 1, retryDelayMs = 500, autoRetryFailed = false)) { rig ->
            rig.fetcher.respond = { _, _ -> PageFetch.Failed("offline") }
            rig.source("ext", pages = 1)

            rig.engine.download(listOf(rig.request("c1")))
            advanceUntilIdle()

            assertEquals(2, rig.fetcher.calls.size)
            assertEquals(DownloadStatus.Failed, rig.status(rig.chapter("c1")))
        }

    @Test
    fun `an empty body is a failure that is not retried`() =
        rigTest { rig ->
            rig.fetcher.respond = { _, target ->
                okio.FileSystem.SYSTEM.write(target) { }
                PageFetch.Saved(0)
            }
            rig.source("ext", pages = 1)

            rig.engine.download(listOf(rig.request("c1")))
            advanceUntilIdle()

            assertEquals(1, rig.fetcher.calls.size)
            assertEquals(DownloadStatus.Failed, rig.status(rig.chapter("c1")))
        }

    @Test
    fun `three chapters in a row failing on the network pause the queue`() =
        rigTest(DownloadSettings(retryCount = 0, pageThreads = 1, retryDelayMs = 500, autoRetryFailed = false)) { rig ->
            rig.fetcher.respond = { _, _ -> PageFetch.Failed("offline") }
            rig.source("ext", pages = 1)

            rig.engine.download(listOf(rig.request("c1"), rig.request("c2"), rig.request("c3"), rig.request("c4")))
            advanceUntilIdle()

            assertTrue(rig.store.isPaused())
            assertNotNull(rig.engine.state.value.pauseNotice)
            assertEquals(DownloadStatus.Queued, rig.status(rig.chapter("c4")))

            rig.fetcher.respond = { _, target ->
                okio.FileSystem.SYSTEM.write(target) { write(ByteArray(2)) }
                PageFetch.Saved(2)
            }
            rig.engine.resumeAll()
            advanceUntilIdle()

            assertNull(rig.engine.state.value.pauseNotice)
            assertEquals(DownloadStatus.Completed, rig.status(rig.chapter("c4")))
        }

    @Test
    fun `a chapter with no pages fails with a plain message`() =
        rigTest { rig ->
            rig.source("ext", pages = 0)

            rig.engine.download(listOf(rig.request("c1")))
            advanceUntilIdle()

            assertEquals("This chapter has no downloadable pages.", assertNotNull(rig.record(rig.chapter("c1"))).errorMessage)
        }

    @Test
    fun `a source that is not installed fails its chapter`() =
        rigTest { rig ->
            rig.installed.remove("ext")

            rig.engine.download(listOf(rig.request("c1")))
            advanceUntilIdle()

            assertEquals("ext is no longer installed.", assertNotNull(rig.record(rig.chapter("c1"))).errorMessage)
        }

    @Test
    fun `a security check holds the source and lets another one go on`() =
        rigTest(DownloadSettings(maxActiveSeries = 2, retryDelayMs = 500)) { rig ->
            var solved = false
            rig.source("ext") { _, _ ->
                if (solved) {
                    Outcome.Success(
                        moe.boundless.core.model
                            .ChapterContent(listOf("https://img.example/p.jpg"), null, null),
                    )
                } else {
                    Outcome.Failure(AppError.Challenge("https://ext.example", "Check needed"))
                }
            }

            rig.engine.download(listOf(rig.request("c1", source = "ext"), rig.request("c1", manga = "m2", source = "other")))
            runCurrent()
            advanceTimeBy(1_000)
            runCurrent()

            assertEquals(DownloadStatus.Queued, rig.status(rig.chapter("c1", source = "ext")))
            assertEquals(DownloadStatus.Completed, rig.status(rig.chapter("c1", "m2", "other")))
            assertEquals(
                1,
                rig.clients
                    .getValue("ext")
                    .pagesCalls.size,
            )

            solved = true
            advanceTimeBy(5.minutes.inWholeMilliseconds + 1_000)
            advanceUntilIdle()

            assertEquals(DownloadStatus.Completed, rig.status(rig.chapter("c1", source = "ext")))
        }

    @Test
    fun `download over cellular ask holds a manual chapter until the reader allows it`() =
        rigTest(DownloadSettings(meteredPolicy = MeteredPolicy.Ask, retryDelayMs = 500)) { rig ->
            rig.network.current = NetworkClass.Cellular
            val heard = ArrayList<DownloadGate>()
            backgroundScope.launch { rig.engine.heldEvents.collect { heard += it } }
            runCurrent()

            rig.engine.download(listOf(rig.request("c1")))
            runCurrent()

            assertEquals(DownloadStatus.Queued, rig.status(rig.chapter("c1")))
            assertEquals(DownloadWait.CellularApproval, rig.engine.state.value.waits[rig.record(rig.chapter("c1"))!!.key])
            assertEquals(DownloadGate.AskCellular, rig.engine.state.value.held)
            assertEquals(listOf(DownloadGate.AskCellular), heard)

            rig.engine.allowCellularThisSession()
            advanceUntilIdle()

            assertEquals(DownloadStatus.Completed, rig.status(rig.chapter("c1")))
            assertTrue(
                rig.engine.state.value.waits
                    .isEmpty(),
            )
        }

    @Test
    fun `never on cellular holds until wifi comes back`() =
        rigTest(DownloadSettings(meteredPolicy = MeteredPolicy.Never, retryDelayMs = 500)) { rig ->
            rig.network.current = NetworkClass.Cellular

            rig.engine.download(listOf(rig.request("c1")))
            runCurrent()
            assertEquals(DownloadStatus.Queued, rig.status(rig.chapter("c1")))
            assertEquals(DownloadGate.BlockedCellular, rig.engine.state.value.held)

            rig.network.move(NetworkClass.Wifi)
            advanceUntilIdle()

            assertEquals(DownloadStatus.Completed, rig.status(rig.chapter("c1")))
        }

    @Test
    fun `wifi only for auto downloads holds an automatic chapter and not a manual one`() =
        rigTest(DownloadSettings(wifiOnlyForAutoDownloads = true, retryDelayMs = 500)) { rig ->
            rig.network.current = NetworkClass.Cellular

            rig.engine.autoDownload(listOf(rig.request("auto")))
            rig.engine.download(listOf(rig.request("manual", manga = "m2")))
            advanceUntilIdle()

            assertEquals(DownloadStatus.Queued, rig.status(rig.chapter("auto")))
            assertEquals(DownloadStatus.Completed, rig.status(rig.chapter("manual", "m2")))
        }

    @Test
    fun `pause all stops the chapter in flight after its page and resume finishes it`() =
        rigTest(DownloadSettings(pageThreads = 1, retryDelayMs = 500)) { rig ->
            val first = CompletableDeferred<Unit>()
            rig.fetcher.respond = { request, target ->
                if (request.url.endsWith("/0.jpg")) first.await()
                okio.FileSystem.SYSTEM.write(target) { write(ByteArray(5)) }
                PageFetch.Saved(5)
            }

            rig.engine.download(listOf(rig.request("c1")))
            runCurrent()
            rig.engine.pauseAll()
            first.complete(Unit)
            advanceUntilIdle()

            assertEquals(DownloadStatus.Paused, rig.status(rig.chapter("c1")))
            assertEquals(1, rig.fetcher.calls.size)

            rig.engine.resumeAll()
            advanceUntilIdle()

            assertEquals(DownloadStatus.Completed, rig.status(rig.chapter("c1")))
            assertEquals(
                3,
                rig.fetcher.calls.size
                    .coerceAtMost(3),
            )
        }

    @Test
    fun `a resume before the pages in flight end does not complete the chapter without the page a pause stopped`() =
        rigTest(DownloadSettings(pageThreads = 2, requestDelayMs = 1_000, retryDelayMs = 500)) { rig ->
            val first = CompletableDeferred<Unit>()
            rig.fetcher.respond = { request, target ->
                if (request.url.endsWith("/0.jpg")) first.await()
                okio.FileSystem.SYSTEM.write(target) { write(ByteArray(5)) }
                PageFetch.Saved(5)
            }

            rig.engine.download(listOf(rig.request("c1")))
            runCurrent()
            // Page 0 is in flight and page 1 waits out the source's spacing when the pause comes, and the resume follows at once.
            rig.engine.pauseAll()
            runCurrent()
            rig.engine.resumeAll()
            first.complete(Unit)
            advanceUntilIdle()

            assertEquals(DownloadStatus.Completed, rig.status(rig.chapter("c1")))
            assertEquals(emptyList(), rig.files.missingPages(rig.chapter("c1"), 3))
        }

    @Test
    fun `a page the device cannot keep pauses the queue and is not retried for a better link`() =
        rigTest(DownloadSettings(pageThreads = 1, retryDelayMs = 500)) { rig ->
            rig.fetcher.respond = { request, target ->
                if (request.url.endsWith("/1.jpg")) {
                    PageFetch.NotSaved("No space left on device")
                } else {
                    okio.FileSystem.SYSTEM.write(target) { write(ByteArray(5)) }
                    PageFetch.Saved(5)
                }
            }

            rig.engine.download(listOf(rig.request("c1")))
            advanceUntilIdle()

            assertEquals(DownloadStatus.Paused, rig.status(rig.chapter("c1")))
            assertTrue(rig.store.isPaused())
            val notice = rig.engine.state.value.pauseNotice
            assertTrue(notice != null && "no room" in notice, notice)
            assertEquals(1, rig.fetcher.calls.count { it.endsWith("/1.jpg") })
            assertTrue(rig.retryScheduler.calls.none { it.atEpochMillis != null })
        }

    @Test
    fun `a title waiting out the delay between chapters keeps the engine busy`() =
        rigTest(DownloadSettings(chapterDelaySeconds = 30, retryDelayMs = 500)) { rig ->
            rig.engine.download(listOf(rig.request("c1"), rig.request("c2")))
            advanceTimeBy(10_000)
            runCurrent()

            assertEquals(DownloadStatus.Completed, rig.status(rig.chapter("c1")))
            assertEquals(emptySet(), rig.engine.state.value.active)
            assertTrue(rig.engine.state.value.busy, "c2 waits out the delay")

            advanceUntilIdle()

            assertEquals(DownloadStatus.Completed, rig.status(rig.chapter("c2")))
            assertFalse(rig.engine.state.value.busy)
        }

    @Test
    fun `cancelling the chapter in flight removes its record and its files`() =
        rigTest(DownloadSettings(pageThreads = 1, retryDelayMs = 500)) { rig ->
            val gate = CompletableDeferred<Unit>()
            rig.fetcher.respond = { _, target ->
                gate.await()
                okio.FileSystem.SYSTEM.write(target) { write(ByteArray(5)) }
                PageFetch.Saved(5)
            }

            rig.engine.download(listOf(rig.request("c1")))
            runCurrent()
            rig.engine.cancel(rig.chapter("c1"))
            gate.complete(Unit)
            advanceUntilIdle()

            assertNull(rig.record(rig.chapter("c1")))
            assertFalse(okio.FileSystem.SYSTEM.exists(rig.files.chapterDir(rig.chapter("c1"))))
        }

    @Test
    fun `cancelling a queued chapter removes it at once`() =
        rigTest(DownloadSettings(meteredPolicy = MeteredPolicy.Never, retryDelayMs = 500)) { rig ->
            rig.network.current = NetworkClass.Cellular
            rig.engine.download(listOf(rig.request("c1")))
            runCurrent()

            rig.engine.cancel(rig.chapter("c1"))

            assertNull(rig.record(rig.chapter("c1")))
        }

    @Test
    fun `a failed chapter can be armed again`() =
        rigTest { rig ->
            rig.fetcher.respond = { _, _ -> PageFetch.Status(404, null) }
            rig.engine.download(listOf(rig.request("c1")))
            advanceUntilIdle()
            assertEquals(DownloadStatus.Failed, rig.status(rig.chapter("c1")))

            rig.fetcher.respond = { _, target ->
                okio.FileSystem.SYSTEM.write(target) { write(ByteArray(2)) }
                PageFetch.Saved(2)
            }
            rig.engine.retry(rig.chapter("c1"))
            advanceUntilIdle()

            assertEquals(DownloadStatus.Completed, rig.status(rig.chapter("c1")))
        }

    private fun EngineRig.novelText(text: String) {
        novelSource("ext")
        source("ext") { _, _ -> Outcome.Success(ChapterContent(emptyList(), null, text)) }
    }

    @Test
    fun `a novel chapter is saved as its text and completes`() =
        rigTest { rig ->
            rig.novelText("Once upon a time.\n\nThe end.")

            rig.engine.download(listOf(rig.request("c1")))
            advanceUntilIdle()

            assertEquals(DownloadStatus.Completed, rig.status(rig.chapter("c1")))
            assertEquals("Once upon a time.\n\nThe end.", rig.files.readText(rig.chapter("c1")))
            assertEquals(1, rig.record(rig.chapter("c1"))?.pageCount)
            assertTrue(rig.fetcher.calls.isEmpty())
            assertTrue((rig.record(rig.chapter("c1"))?.byteSize ?: 0L) > 0L)
        }

    @Test
    fun `a novel chapter with no text fails instead of saving nothing`() =
        rigTest { rig ->
            rig.novelText("   ")

            rig.engine.download(listOf(rig.request("c1")))
            advanceUntilIdle()

            assertEquals(DownloadStatus.Failed, rig.status(rig.chapter("c1")))
            assertNull(rig.files.readText(rig.chapter("c1")))
        }

    @Test
    fun `verify keeps a novel chapter with its text and demotes one that lost it`() =
        rigTest { rig ->
            rig.novelText("Text.")
            rig.engine.download(listOf(rig.request("c1"), rig.request("c2")))
            advanceUntilIdle()
            okio.FileSystem.SYSTEM.delete(rig.files.chapterDir(rig.chapter("c2")) / DownloadPaths.TEXT_FILE_NAME)

            val result = rig.engine.verify()

            assertEquals(VerifyResult(verified = 1, missing = 1), result)
            assertEquals(DownloadStatus.Completed, rig.status(rig.chapter("c1")))
            assertEquals(DownloadStatus.Failed, rig.status(rig.chapter("c2")))
        }

    @Test
    fun `auto download scope limited to titles with downloads skips a new title`() =
        rigTest(DownloadSettings(autoDownloadScope = AutoDownloadScope.OnlyTitlesWithDownloads, retryDelayMs = 500)) { rig ->
            rig.engine.autoDownload(listOf(rig.request("c1", manga = "new")), fromLibraryUpdate = true)
            advanceUntilIdle()
            assertNull(rig.record(rig.chapter("c1", "new")))

            rig.engine.download(listOf(rig.request("c1", manga = "old")))
            advanceUntilIdle()
            rig.engine.autoDownload(listOf(rig.request("c2", manga = "old")), fromLibraryUpdate = true)
            advanceUntilIdle()

            assertEquals(DownloadStatus.Completed, rig.status(rig.chapter("c2", "old")))
        }

    @Test
    fun `the delay between chapters keeps the title waiting`() =
        rigTest(DownloadSettings(chapterDelaySeconds = 3, retryDelayMs = 500)) { rig ->
            rig.engine.download(listOf(rig.request("c1"), rig.request("c2")))
            runCurrent()
            advanceTimeBy(1_000)
            runCurrent()

            assertEquals(DownloadStatus.Completed, rig.status(rig.chapter("c1")))
            assertEquals(DownloadStatus.Queued, rig.status(rig.chapter("c2")))

            advanceTimeBy(3_000)
            advanceUntilIdle()

            assertEquals(DownloadStatus.Completed, rig.status(rig.chapter("c2")))
        }

    @Test
    fun `workers that finish together never run past the last page`() =
        rigTest(DownloadSettings(pageThreads = 2, requestDelayMs = 0, retryDelayMs = 500), suspendingPauseCheck = true) { rig ->
            rig.fetcher.respond = { _, target ->
                okio.FileSystem.SYSTEM.write(target) { write(ByteArray(2)) }
                PageFetch.Saved(2)
            }

            rig.engine.download(listOf(rig.request("c1")))
            advanceUntilIdle()

            assertEquals(DownloadStatus.Completed, rig.status(rig.chapter("c1")))
            assertEquals(emptyList(), rig.files.missingPages(rig.chapter("c1"), 3))
        }

    @Test
    fun `the request delay spaces the pages of one source`() =
        rigTest(DownloadSettings(requestDelayMs = 500, pageThreads = 3, retryDelayMs = 500)) { rig ->
            val starts = ArrayList<Long>()
            rig.fetcher.respond = { _, target ->
                starts += testScheduler.currentTime
                okio.FileSystem.SYSTEM.write(target) { write(ByteArray(2)) }
                PageFetch.Saved(2)
            }

            rig.engine.download(listOf(rig.request("c1")))
            advanceUntilIdle()

            assertEquals(3, starts.size)
            assertTrue(starts[1] - starts[0] >= 500L, starts.toString())
            assertTrue(starts[2] - starts[1] >= 500L, starts.toString())
        }

    @Test
    fun `verify demotes a completed chapter whose files are gone`() =
        rigTest { rig ->
            rig.engine.download(listOf(rig.request("c1"), rig.request("c2")))
            advanceUntilIdle()
            okio.FileSystem.SYSTEM.delete(rig.files.pageFile(rig.chapter("c2"), 1))

            val result = rig.engine.verify()

            assertEquals(VerifyResult(verified = 1, missing = 1), result)
            assertEquals(DownloadStatus.Failed, rig.status(rig.chapter("c2")))
            assertEquals("Downloaded files are missing on disk.", rig.record(rig.chapter("c2"))?.errorMessage)
        }

    @Test
    fun `cleaning orphans frees folders no record names`() =
        rigTest { rig ->
            rig.engine.download(listOf(rig.request("c1")))
            advanceUntilIdle()
            rig.files.prepare(rig.chapter("stray"))
            okio.FileSystem.SYSTEM.write(rig.files.pageFile(rig.chapter("stray"), 0)) { write(ByteArray(9)) }

            val swept = rig.engine.cleanOrphanedFiles()

            assertEquals(1, swept.folders)
            assertEquals(9L, swept.bytesFreed)
            assertNotNull(rig.files.pagePaths(rig.chapter("c1"), 3))
        }

    @Test
    fun `delete all clears the records and the folder`() =
        rigTest { rig ->
            rig.engine.download(listOf(rig.request("c1")))
            advanceUntilIdle()

            rig.engine.deleteAll()

            assertTrue(rig.store.all().isEmpty())
            assertTrue(
                okio.FileSystem.SYSTEM.listRecursively(rig.root).none {
                    okio.FileSystem.SYSTEM
                        .metadataOrNull(it)
                        ?.isRegularFile ==
                        true
                },
            )
        }

    @Test
    fun `download all missing queues the chapters nobody tracks yet and counts the skips`() =
        rigTest { rig ->
            rig.clients.getValue("ext").chaptersHandler = { id ->
                Outcome.Success(
                    listOf(
                        moe.boundless.core.model.SourceChapter(
                            id = "a",
                            name = "Chapter A",
                            number = 1.0,
                            timeEpochMillis = null,
                            scanlator = null,
                            volume = null,
                        ),
                        moe.boundless.core.model.SourceChapter(
                            id = "b",
                            name = "Chapter B",
                            number = 2.0,
                            timeEpochMillis = null,
                            scanlator = null,
                            volume = null,
                        ),
                    ),
                )
            }
            rig.clients.getValue("other").chaptersHandler = { Outcome.Failure(AppError.Challenge("https://other.example", "Check")) }
            rig.engine.download(listOf(rig.request("a", manga = "t1")))
            advanceUntilIdle()

            val result =
                rig.engine.downloadAllMissing(
                    listOf(
                        DownloadTitle(SeriesRef("ext", "t1"), "T1", null),
                        DownloadTitle(SeriesRef("other", "t2"), "T2", null),
                        DownloadTitle(SeriesRef("gone", "t3"), "T3", null),
                    ),
                )
            advanceUntilIdle()

            assertEquals(DownloadAllResult(queuedChapters = 1, queuedTitles = 1, failedTitles = 1, skippedTitles = 1), result)
            assertEquals(DownloadStatus.Completed, rig.status(rig.chapter("b", "t1")))
        }

    @Test
    fun `a transfer that saw the pause is queued again when the resume ran before its write`() =
        rigTest { rig ->
            val gate = CompletableDeferred<Unit>()
            rig.source("ext", pages = 1) { _, _ ->
                gate.await()
                Outcome.Success(ChapterContent(listOf("https://img.example/ext/m1/c1/0.jpg"), null, null))
            }
            rig.engine.download(listOf(rig.request("c1")))
            runCurrent()
            rig.store.setPaused(true)
            var resumed = false
            rig.hooks.beforeSetStatus = { _, status ->
                if (status == DownloadStatus.Paused && !resumed) {
                    resumed = true
                    rig.store.setPaused(false)
                }
            }

            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(DownloadStatus.Completed, rig.status(rig.chapter("c1")))
        }

    @Test
    fun `a wake just after a chapter completes does not skip the delay between chapters`() =
        rigTest(DownloadSettings(chapterDelaySeconds = 30, retryDelayMs = 500)) { rig ->
            rig.source("ext", pages = 1)
            var woke = false
            rig.hooks.onIsPaused = {
                if (!woke && rig.store.record(rig.chapter("c1"))?.status == DownloadStatus.Completed) {
                    woke = true
                    rig.engine.wake()
                }
            }

            rig.engine.download(listOf(rig.request("c1"), rig.request("c2")))
            advanceTimeBy(1_000)
            runCurrent()

            assertEquals(DownloadStatus.Completed, rig.status(rig.chapter("c1")))
            assertEquals(DownloadStatus.Queued, rig.status(rig.chapter("c2")))
            advanceUntilIdle()
            assertEquals(DownloadStatus.Completed, rig.status(rig.chapter("c2")))
        }

    @Test
    fun `an automatic request does not retry a chapter that failed for good`() =
        rigTest { rig ->
            rig.source("ext", pages = 1) { _, _ -> Outcome.Failure(AppError.NotFound("gone")) }
            rig.engine.download(listOf(rig.request("c1")))
            advanceUntilIdle()
            assertEquals(DownloadStatus.Failed, rig.status(rig.chapter("c1")))
            val calls =
                rig.clients
                    .getValue("ext")
                    .pagesCalls.size

            rig.engine.autoDownload(listOf(rig.request("c1")), fromLibraryUpdate = false)
            advanceUntilIdle()

            assertEquals(DownloadStatus.Failed, rig.status(rig.chapter("c1")))
            assertEquals(
                calls,
                rig.clients
                    .getValue("ext")
                    .pagesCalls.size,
            )
        }

    @Test
    fun `download all missing queues the untracked chapters of a title in one go`() =
        rigTest { rig ->
            rig.clients.getValue("ext").chaptersHandler =
                {
                    Outcome.Success(
                        (1..3).map {
                            moe.boundless.data.testing
                                .testChapter(id = "c$it", name = "Chapter $it")
                        },
                    )
                }
            rig.engine.download(listOf(rig.request("c2")))
            advanceUntilIdle()

            val result = rig.engine.downloadAllMissing(listOf(DownloadTitle(SeriesRef("ext", "m1"), "Title m1", null)))
            advanceUntilIdle()

            assertEquals(2, result.queuedChapters)
            assertEquals(1, result.queuedTitles)
            assertEquals(
                listOf("c1", "c2", "c3"),
                rig.store
                    .all()
                    .map { it.chapter.chapterId }
                    .sorted(),
            )
        }
}
