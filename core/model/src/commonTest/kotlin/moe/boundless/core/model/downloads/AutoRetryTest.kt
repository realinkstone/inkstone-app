package moe.boundless.core.model.downloads

import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AutoRetryTest {
    private fun record(
        status: DownloadStatus = DownloadStatus.Failed,
        kind: DownloadFailureKind? = DownloadFailureKind.Network,
        attempts: Int = 0,
        retryAt: Long? = null,
    ) = DownloadRecord(
        chapter = ChapterRef(SeriesRef("ext", "m1"), "c1"),
        mangaTitle = "T",
        chapterLabel = "Chapter 1",
        coverUrl = null,
        trigger = DownloadTrigger.Manual,
        status = status,
        failureKind = kind,
        attemptCount = attempts,
        nextRetryAtEpochMillis = retryAt,
    )

    @Test
    fun `a failure kind is stored by name and an unknown or missing name reads as none`() {
        assertEquals(DownloadFailureKind.Network, DownloadFailureKind.of("network"))
        assertEquals(DownloadFailureKind.Permanent, DownloadFailureKind.of("permanent"))
        assertNull(DownloadFailureKind.of("odd"))
        assertNull(DownloadFailureKind.of(null))
        for (kind in DownloadFailureKind.entries) assertEquals(kind, DownloadFailureKind.of(kind.storedName))
    }

    @Test
    fun `a failed chapter with a due time is waiting to retry`() {
        assertTrue(record(attempts = 1, retryAt = 5_000L).isWaitingToRetry)
        assertFalse(record(attempts = 1, retryAt = 5_000L).hasGivenUp)
    }

    @Test
    fun `a chapter that is not failed is never waiting to retry`() {
        for (status in DownloadStatus.entries.filter { it != DownloadStatus.Failed }) {
            assertFalse(record(status = status, attempts = 1, retryAt = 5_000L).isWaitingToRetry, status.name)
            assertFalse(record(status = status, attempts = 3).hasGivenUp, status.name)
        }
    }

    @Test
    fun `a chapter that spent its retries on the network and has no due time has given up`() {
        assertTrue(record(attempts = 3).hasGivenUp)
        assertFalse(record(attempts = 3).isWaitingToRetry)
    }

    @Test
    fun `a failure with no retries made or a kind that cannot be helped has not given up`() {
        assertFalse(record(attempts = 0).hasGivenUp)
        assertFalse(record(kind = DownloadFailureKind.Permanent, attempts = 3).hasGivenUp)
        assertFalse(record(kind = null, attempts = 3).hasGivenUp)
    }

    @Test
    fun `a new record has no failure and no retry`() {
        val fresh = DownloadRecord(ChapterRef(SeriesRef("ext", "m1"), "c1"), "T", "Chapter 1", null, DownloadTrigger.Manual)

        assertNull(fresh.failureKind)
        assertEquals(0, fresh.attemptCount)
        assertNull(fresh.nextRetryAtEpochMillis)
        assertFalse(fresh.isWaitingToRetry)
        assertFalse(fresh.hasGivenUp)
    }

    @Test
    fun `a wait reads in whole minutes rounded up`() {
        assertEquals("1 min", RetryWaitText.inText(60_000L))
        assertEquals("5 min", RetryWaitText.inText(5 * 60_000L))
        assertEquals("5 min", RetryWaitText.inText(4 * 60_000L + 1L))
        assertEquals("4 min", RetryWaitText.inText(4 * 60_000L))
        assertEquals("15 min", RetryWaitText.inText(15 * 60_000L))
        assertEquals("59 min", RetryWaitText.inText(59 * 60_000L))
    }

    @Test
    fun `less than a minute still reads one minute and a time that is past reads zero`() {
        assertEquals("1 min", RetryWaitText.inText(1L))
        assertEquals("1 min", RetryWaitText.inText(59_999L))
        assertEquals("0 min", RetryWaitText.inText(0L))
        assertEquals("0 min", RetryWaitText.inText(-5_000L))
    }

    @Test
    fun `a wait of an hour or more reads in hours and minutes`() {
        assertEquals("1 h", RetryWaitText.inText(60 * 60_000L))
        assertEquals("1 h 1 min", RetryWaitText.inText(61 * 60_000L))
        assertEquals("1 h 30 min", RetryWaitText.inText(90 * 60_000L))
        assertEquals("3 h", RetryWaitText.inText(3 * 60 * 60_000L))
        assertEquals("6 h", RetryWaitText.inText(6 * 60 * 60_000L))
        assertEquals("5 h 59 min", RetryWaitText.inText(5 * 60 * 60_000L + 58 * 60_000L + 1L))
    }

    @Test
    fun `every wait the policy schedules reads as the plain number`() {
        val texts = (1..6).map { RetryWaitText.inText(DownloadPolicy.autoRetryDelay(it).inWholeMilliseconds) }

        assertEquals(listOf("1 min", "5 min", "15 min", "1 h", "3 h", "6 h"), texts)
    }
}
