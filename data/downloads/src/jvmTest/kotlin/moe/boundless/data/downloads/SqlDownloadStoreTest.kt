package moe.boundless.data.downloads

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.NoErrorLog
import moe.boundless.core.database.createInMemoryDriver
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.downloads.DownloadFailure
import moe.boundless.core.model.downloads.DownloadFailureKind
import moe.boundless.core.model.downloads.DownloadRecord
import moe.boundless.core.model.downloads.DownloadStatus
import moe.boundless.core.model.downloads.DownloadTrigger
import moe.boundless.data.testing.TestDispatcherProvider
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class SqlDownloadStoreTest {
    private val store: DownloadStore =
        SqlDownloadStore(BoundlessDatabase(createInMemoryDriver()), TestDispatcherProvider(Dispatchers.Unconfined), NoErrorLog)

    private fun chapter(
        chapterId: String,
        manga: String = "m1",
        source: String = "ext",
    ) = ChapterRef(SeriesRef(source, manga), chapterId)

    private fun record(
        chapterId: String,
        manga: String = "m1",
        trigger: DownloadTrigger = DownloadTrigger.Manual,
        at: Long = 1_000L,
    ) = DownloadRecord(
        chapter(chapterId, manga),
        "Title $manga",
        "Chapter $chapterId",
        "https://img/$manga.jpg",
        trigger,
        queuedAtEpochMillis = at,
    )

    @Test
    fun `a queued chapter takes the next place in the queue`() =
        runTest {
            assertTrue(store.enqueue(record("c1")))
            assertTrue(store.enqueue(record("c2")))
            assertTrue(store.enqueue(record("c0", manga = "m2")))

            assertEquals(listOf("c1", "c2", "c0"), store.queue().map { it.chapter.chapterId })
            assertTrue(store.queue().all { it.status == DownloadStatus.Queued })
        }

    @Test
    fun `queueing a chapter that is already tracked changes nothing`() =
        runTest {
            store.enqueue(record("c1"))

            assertFalse(store.enqueue(record("c1")))

            assertEquals(1, store.queue().size)
        }

    @Test
    fun `a completed chapter leaves the queue and counts toward its title`() =
        runTest {
            store.enqueue(record("c1"))
            store.enqueue(record("c2"))
            store.setPages(chapter("c1"), 12, scrambled = true)
            store.setProgress(chapter("c1"), 12)

            store.complete(chapter("c1"), bytes = 4_000L, atEpochMillis = 9_000L)

            val done = assertNotNullRecord(store.record(chapter("c1")))
            assertEquals(DownloadStatus.Completed, done.status)
            assertEquals(12, done.pageCount)
            assertEquals(4_000L, done.byteSize)
            assertEquals(9_000L, done.completedAtEpochMillis)
            assertTrue(done.scrambled)
            assertEquals(listOf("c2"), store.queue().map { it.chapter.chapterId })
            assertEquals(mapOf(SeriesRef("ext", "m1") to 1), store.observeCompletedCounts().first())
            assertEquals(4_000L, store.observeTotalBytes().first())
        }

    @Test
    fun `a failed chapter shows after the queue and can be armed again`() =
        runTest {
            store.enqueue(record("c1"))
            store.enqueue(record("c2"))
            store.fail(chapter("c1"), "2 pages failed to download", bytes = 100L)

            assertEquals(listOf("c2", "c1"), store.observeQueue().first().map { it.chapter.chapterId })
            assertEquals("2 pages failed to download", store.record(chapter("c1"))?.errorMessage)

            assertTrue(store.requeue(chapter("c1")))
            assertFalse(store.requeue(chapter("c2")))

            assertEquals(listOf("c2", "c1"), store.queue().map { it.chapter.chapterId })
            assertNull(store.record(chapter("c1"))?.errorMessage)
            assertEquals(DownloadStatus.Queued, store.record(chapter("c1"))?.status)
        }

    @Test
    fun `queueing a failed chapter arms it again at the back`() =
        runTest {
            store.enqueue(record("c1"))
            store.enqueue(record("c2"))
            store.fail(chapter("c1"), "x")

            assertTrue(store.enqueue(record("c1")))

            assertEquals(listOf("c2", "c1"), store.queue().map { it.chapter.chapterId })
        }

    @Test
    fun `an automatic request leaves a chapter that gave up alone and a manual one arms it again`() =
        runTest {
            store.enqueue(record("c1"))
            store.fail(chapter("c1"), "gone", failure = DownloadFailure(DownloadFailureKind.Permanent, attemptCount = 3))

            assertFalse(store.enqueue(record("c1", trigger = DownloadTrigger.Automatic)))

            val kept = assertNotNull(store.record(chapter("c1")))
            assertEquals(DownloadStatus.Failed, kept.status)
            assertEquals(3, kept.attemptCount)
            assertTrue(store.enqueue(record("c1")))
            assertEquals(DownloadStatus.Queued, store.record(chapter("c1"))?.status)
        }

    @Test
    fun `queueing the missing ones skips every chapter already tracked and counts the rest`() =
        runTest {
            store.enqueue(record("c1"))
            store.enqueue(record("c2"))
            store.fail(chapter("c2"), "x")

            val queued = store.enqueueMissing(listOf(record("c1"), record("c2"), record("c3"), record("c4"), record("c1", manga = "m2")))

            assertEquals(3, queued)
            assertEquals(listOf("c1", "c3", "c4", "c1"), store.queue().map { it.chapter.chapterId })
            assertEquals(DownloadStatus.Failed, store.record(chapter("c2"))?.status)
            assertEquals(0, store.enqueueMissing(listOf(record("c3"))))
        }

    @Test
    fun `the storage total counts the partial files of chapters that are not completed`() =
        runTest {
            store.enqueue(record("c1"))
            store.enqueue(record("c2"))
            store.enqueue(record("c1", manga = "m2"))
            store.complete(chapter("c1"), 400L, 10L)
            store.fail(chapter("c2"), "2 pages failed", bytes = 100L)
            store.fail(chapter("c1", "m2"), "1 page failed", bytes = 70L)

            assertEquals(570L, store.observeTotalBytes().first())
            val titles = store.observeTitles().first()
            assertEquals(listOf("m1"), titles.map { it.series.mangaId })
            assertEquals(1, titles.single().chapters)
            assertEquals(500L, titles.single().bytes)
        }

    @Test
    fun `reordering needs exactly the queued keys`() =
        runTest {
            store.enqueue(record("c1"))
            store.enqueue(record("c2"))
            store.enqueue(record("c3"))
            val keys = store.queue().map { it.key }

            store.reorder(listOf(keys[2], keys[0], keys[1]))
            assertEquals(listOf("c3", "c1", "c2"), store.queue().map { it.chapter.chapterId })

            store.reorder(listOf(keys[0], keys[1]))
            assertEquals(listOf("c3", "c1", "c2"), store.queue().map { it.chapter.chapterId })
        }

    @Test
    fun `a chapter left downloading by a killed process queues again after launch`() =
        runTest {
            store.enqueue(record("c1"))
            store.enqueue(record("c2"))
            store.setStatus(chapter("c1"), DownloadStatus.Downloading)
            store.setStatus(chapter("c2"), DownloadStatus.Paused)

            store.repairAfterLaunch()

            assertEquals(listOf(DownloadStatus.Queued, DownloadStatus.Queued), store.queue().map { it.status })
        }

    @Test
    fun `pause all is stored`() =
        runTest {
            assertFalse(store.isPaused())

            store.setPaused(true)

            assertTrue(store.isPaused())
            assertTrue(store.observePaused().first())
        }

    @Test
    fun `a title ever downloaded from is remembered after its chapters are deleted`() =
        runTest {
            store.enqueue(record("c1", trigger = DownloadTrigger.Automatic))
            assertFalse(store.hasEverDownloaded(SeriesRef("ext", "m1")))

            store.complete(chapter("c1"), 10L, 5L)
            store.remove(chapter("c1"))

            assertTrue(store.hasEverDownloaded(SeriesRef("ext", "m1")))
            assertEquals(setOf(SeriesRef("ext", "m1")), store.everDownloaded())
        }

    @Test
    fun `a manual download counts as ever downloaded even before it finishes`() =
        runTest {
            store.enqueue(record("c1", trigger = DownloadTrigger.Manual))

            assertTrue(store.hasEverDownloaded(SeriesRef("ext", "m1")))
        }

    @Test
    fun `removing a title and clearing everything`() =
        runTest {
            store.enqueue(record("c1"))
            store.enqueue(record("c1", manga = "m2"))

            store.removeSeries(SeriesRef("ext", "m1"))
            assertEquals(listOf("m2"), store.all().map { it.chapter.series.mangaId })

            store.clear()
            assertTrue(store.all().isEmpty())
            assertFalse(store.hasEverDownloaded(SeriesRef("ext", "m2")))
        }

    @Test
    fun `a restore adds only the missing records and never touches the queue`() =
        runTest {
            store.enqueue(record("c1"))
            val restored =
                listOf(
                    record("c1").copy(status = DownloadStatus.Completed, byteSize = 5L),
                    record("c2").copy(status = DownloadStatus.Completed, byteSize = 7L, completedAtEpochMillis = 3L),
                )

            assertEquals(1, store.adopt(restored))

            assertEquals(DownloadStatus.Queued, store.record(chapter("c1"))?.status)
            assertEquals(DownloadStatus.Completed, store.record(chapter("c2"))?.status)
            assertEquals(listOf("c1"), store.queue().map { it.chapter.chapterId })
            assertEquals(7L, store.observeTotalBytes().first())
        }

    @Test
    fun `the titles list is newest first with chapter counts and bytes`() =
        runTest {
            store.enqueue(record("c1"))
            store.enqueue(record("c2"))
            store.enqueue(record("c1", manga = "m2"))
            store.complete(chapter("c1"), 100L, 10L)
            store.complete(chapter("c2"), 50L, 20L)
            store.complete(chapter("c1", "m2"), 25L, 30L)

            val titles = store.observeTitles().first()

            assertEquals(listOf("m2", "m1"), titles.map { it.series.mangaId })
            assertEquals(2, titles.last().chapters)
            assertEquals(150L, titles.last().bytes)
            assertEquals(20L, titles.last().lastAtEpochMillis)
        }

    private fun assertNotNullRecord(record: DownloadRecord?): DownloadRecord = requireNotNull(record) { "The record is missing." }

    private val network = DownloadFailure(DownloadFailureKind.Network, attemptCount = 2, nextRetryAtEpochMillis = 9_000L)

    @Test
    fun `a failure keeps its kind the retry that waits and when it is due`() =
        runTest {
            store.enqueue(record("c1"))

            store.fail(chapter("c1"), "HTTP 503 downloading page 2", bytes = 40L, failure = network)

            val failed = assertNotNull(store.record(chapter("c1")))
            assertEquals(DownloadStatus.Failed, failed.status)
            assertEquals("HTTP 503 downloading page 2", failed.errorMessage)
            assertEquals(40L, failed.byteSize)
            assertEquals(DownloadFailureKind.Network, failed.failureKind)
            assertEquals(2, failed.attemptCount)
            assertEquals(9_000L, failed.nextRetryAtEpochMillis)
            assertTrue(failed.isWaitingToRetry)
            assertEquals(listOf(failed), store.failed())
            assertEquals(listOf(failed), store.observeQueue().first())
        }

    @Test
    fun `a failure that gave up keeps the retries it spent and no due time`() =
        runTest {
            store.enqueue(record("c1"))

            store.fail(chapter("c1"), "x", failure = DownloadFailure(DownloadFailureKind.Network, attemptCount = 3))

            val failed = assertNotNull(store.record(chapter("c1")))
            assertTrue(failed.hasGivenUp)
            assertFalse(failed.isWaitingToRetry)
            assertEquals(3, failed.attemptCount)
        }

    @Test
    fun `a failure with no kind reads as a plain failure`() =
        runTest {
            store.enqueue(record("c1"))

            store.fail(chapter("c1"), "x")

            val failed = assertNotNull(store.record(chapter("c1")))
            assertNull(failed.failureKind)
            assertEquals(0, failed.attemptCount)
            assertNull(failed.nextRetryAtEpochMillis)
        }

    @Test
    fun `a retry that came due keeps its count and goes to the back of the queue`() =
        runTest {
            store.enqueue(record("c1"))
            store.enqueue(record("c2"))
            store.fail(chapter("c1"), "HTTP 503", failure = network)

            assertTrue(store.requeueForRetry(chapter("c1")))

            val queued = assertNotNull(store.record(chapter("c1")))
            assertEquals(DownloadStatus.Queued, queued.status)
            assertEquals(DownloadFailureKind.Network, queued.failureKind)
            assertEquals(2, queued.attemptCount)
            assertNull(queued.nextRetryAtEpochMillis)
            assertNull(queued.errorMessage)
            assertEquals(listOf("c2", "c1"), store.queue().map { it.chapter.chapterId })
            assertFalse(store.requeueForRetry(chapter("c2")))
            assertFalse(store.requeueForRetry(chapter("missing")))
        }

    @Test
    fun `a tap on Retry starts the retries over`() =
        runTest {
            store.enqueue(record("c1"))
            store.fail(chapter("c1"), "HTTP 503", failure = network)

            assertTrue(store.requeue(chapter("c1")))

            val queued = assertNotNull(store.record(chapter("c1")))
            assertNull(queued.failureKind)
            assertEquals(0, queued.attemptCount)
            assertNull(queued.nextRetryAtEpochMillis)
        }

    @Test
    fun `queueing a failed chapter again starts its retries over`() =
        runTest {
            store.enqueue(record("c1"))
            store.fail(chapter("c1"), "HTTP 503", failure = network)

            assertTrue(store.enqueue(record("c1")))

            val queued = assertNotNull(store.record(chapter("c1")))
            assertEquals(DownloadStatus.Queued, queued.status)
            assertNull(queued.failureKind)
            assertEquals(0, queued.attemptCount)
            assertNull(queued.nextRetryAtEpochMillis)
        }

    @Test
    fun `a finished chapter forgets how its failures went`() =
        runTest {
            store.enqueue(record("c1"))
            store.fail(chapter("c1"), "HTTP 503", failure = network)
            store.requeueForRetry(chapter("c1"))

            store.complete(chapter("c1"), bytes = 10L, atEpochMillis = 5_000L)

            val done = assertNotNull(store.record(chapter("c1")))
            assertEquals(DownloadStatus.Completed, done.status)
            assertNull(done.failureKind)
            assertEquals(0, done.attemptCount)
            assertNull(done.nextRetryAtEpochMillis)
        }

    @Test
    fun `forgetting a retry leaves a plain failure and touches nothing else`() =
        runTest {
            store.enqueue(record("c1"))
            store.enqueue(record("c2"))
            store.fail(chapter("c1"), "HTTP 503", bytes = 40L, failure = network)
            store.fail(chapter("c2"), "HTTP 503", failure = network)
            store.requeueForRetry(chapter("c2"))

            store.forgetRetry(chapter("c1"))
            store.forgetRetry(chapter("c2"))

            val plain = assertNotNull(store.record(chapter("c1")))
            assertEquals(DownloadStatus.Failed, plain.status)
            assertEquals("HTTP 503", plain.errorMessage)
            assertEquals(40L, plain.byteSize)
            assertNull(plain.failureKind)
            assertEquals(0, plain.attemptCount)
            assertNull(plain.nextRetryAtEpochMillis)
            // A chapter back in the queue is not failed, so its count stays.
            assertEquals(2, store.record(chapter("c2"))?.attemptCount)
        }

    @Test
    fun `a chapter cut off during a retry keeps its count after a relaunch`() =
        runTest {
            store.enqueue(record("c1"))
            store.fail(chapter("c1"), "HTTP 503", failure = network)
            store.requeueForRetry(chapter("c1"))
            store.setStatus(chapter("c1"), DownloadStatus.Downloading)

            store.repairAfterLaunch()

            val queued = assertNotNull(store.record(chapter("c1")))
            assertEquals(DownloadStatus.Queued, queued.status)
            assertEquals(2, queued.attemptCount)
            assertEquals(DownloadFailureKind.Network, queued.failureKind)
        }

    @Test
    fun `a restore adds a failed record from a backup as a plain failure`() =
        runTest {
            val backup = record("c1").copy(status = DownloadStatus.Failed, errorMessage = "x")

            store.adopt(listOf(backup))

            val adopted = assertNotNull(store.record(chapter("c1")))
            assertEquals(DownloadStatus.Failed, adopted.status)
            assertNull(adopted.failureKind)
            assertEquals(0, adopted.attemptCount)
        }

    @Test
    fun `the completed counts do not emit again for a progress write`() =
        runTest(UnconfinedTestDispatcher()) {
            store.enqueue(record("c1"))
            store.enqueue(record("c2"))
            store.setPages(chapter("c2"), 10, scrambled = false)
            store.complete(chapter("c1"), bytes = 1L, atEpochMillis = 1L)
            val seen = ArrayList<Map<SeriesRef, Int>>()
            val job = launch { store.observeCompletedCounts().toList(seen) }

            repeat(5) { store.setProgress(chapter("c2"), it + 1) }
            assertEquals(1, seen.size)

            store.complete(chapter("c2"), bytes = 1L, atEpochMillis = 2L)
            assertEquals(listOf(1, 2), seen.map { it.values.single() })
            job.cancel()
        }
}
