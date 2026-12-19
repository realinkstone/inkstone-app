package moe.boundless.data.testing

import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.downloads.DownloadFailure
import moe.boundless.core.model.downloads.DownloadFailureKind
import moe.boundless.core.model.downloads.DownloadRecord
import moe.boundless.core.model.downloads.DownloadStatus
import moe.boundless.core.model.downloads.DownloadTrigger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The fake keeps the retry state of a failed chapter the way the SQL store does, so a screen's test sees the same rows. */
class FakeDownloadStoreRetryTest {
    private val chapter = ChapterRef(SeriesRef("ext", "m1"), "c1")
    private val waiting = DownloadFailure(DownloadFailureKind.Network, attemptCount = 2, nextRetryAtEpochMillis = 9_000L)

    private suspend fun FakeDownloadStore.failedWaiting() {
        enqueue(DownloadRecord(chapter, "T", "Chapter 1", null, DownloadTrigger.Manual))
        fail(chapter, "HTTP 503", failure = waiting)
    }

    @Test
    fun `a failure keeps its kind the retry that waits and when it is due`() =
        runTest {
            val store = FakeDownloadStore()
            store.failedWaiting()

            val failed = assertNotNull(store.record(chapter))
            assertEquals(DownloadStatus.Failed, failed.status)
            assertEquals(DownloadFailureKind.Network, failed.failureKind)
            assertEquals(2, failed.attemptCount)
            assertEquals(9_000L, failed.nextRetryAtEpochMillis)
            assertTrue(failed.isWaitingToRetry)
        }

    @Test
    fun `a failure with no kind is a plain failure`() =
        runTest {
            val store = FakeDownloadStore()
            store.enqueue(DownloadRecord(chapter, "T", "Chapter 1", null, DownloadTrigger.Manual))

            store.fail(chapter, "x")

            val failed = assertNotNull(store.record(chapter))
            assertNull(failed.failureKind)
            assertEquals(0, failed.attemptCount)
            assertNull(failed.nextRetryAtEpochMillis)
        }

    @Test
    fun `a retry that came due keeps its count and a tap on Retry starts over`() =
        runTest {
            val store = FakeDownloadStore()
            store.failedWaiting()

            assertTrue(store.requeueForRetry(chapter))
            val due = assertNotNull(store.record(chapter))
            assertEquals(DownloadStatus.Queued, due.status)
            assertEquals(2, due.attemptCount)
            assertEquals(DownloadFailureKind.Network, due.failureKind)
            assertNull(due.nextRetryAtEpochMillis)
            assertFalse(store.requeueForRetry(chapter))

            store.fail(chapter, "HTTP 503", failure = waiting)
            assertTrue(store.requeue(chapter))
            val tapped = assertNotNull(store.record(chapter))
            assertEquals(0, tapped.attemptCount)
            assertNull(tapped.failureKind)
        }

    @Test
    fun `a finished chapter and a forgotten retry clear the state`() =
        runTest {
            val store = FakeDownloadStore()
            store.failedWaiting()

            store.forgetRetry(chapter)
            assertEquals(0, assertNotNull(store.record(chapter)).attemptCount)

            store.fail(chapter, "x", failure = waiting)
            store.complete(chapter, bytes = 10L, atEpochMillis = 1L)
            val done = assertNotNull(store.record(chapter))
            assertEquals(0, done.attemptCount)
            assertNull(done.failureKind)
            assertNull(done.nextRetryAtEpochMillis)
        }
}
