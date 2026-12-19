package moe.boundless.data.tracking

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.testing.FakeHttpTransport
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AniListLimitsTest {
    private fun tracker(
        status: Int,
        body: String,
        headers: Map<String, String> = emptyMap(),
    ) = AniListTracker(FakeHttpTransport { FakeHttpTransport.ok(body, status, headers) }, AGENT, CountingRandom())

    @Test
    fun `a 429 carries the wait AniList asked for`() =
        runTest {
            val error =
                tracker(
                    429,
                    """{"errors":[{"message":"Too Many Requests.","status":429}]}""",
                    mapOf("Retry-After" to "47"),
                ).findEntry("t", "1", "2").error() as AppError.Http
            assertEquals(429, error.status)
            assertEquals(47, error.retryAfterSeconds)
            assertTrue(error.message.contains("Too Many Requests"))
        }

    @Test
    fun `a refused field is named in the message`() =
        runTest {
            val error =
                tracker(
                    400,
                    """{"errors":[{"message":"validation","status":400,"validation":{"status":["The selected status is invalid."]}}]}""",
                ).findEntry("t", "1", "2").error() as AppError.Http
            assertEquals("AniList: validation (status: The selected status is invalid.)", error.message)
        }

    @Test
    fun `a plain error keeps AniList's own words`() =
        runTest {
            val error =
                tracker(500, """{"errors":[{"message":"Internal Server Error"}]}""").findEntry("t", "1", "2").error() as AppError.Http
            assertEquals("AniList: Internal Server Error", error.message)
        }

    @Test
    fun `the bucket lets a burst through and then spaces requests`() =
        runTest {
            var now = 0L
            val waits = mutableListOf<Long>()
            val bucket =
                RequestBucket(capacity = 3, refillMs = 1_000, elapsedMs = { now }, wait = {
                    waits += it
                    now += it
                })
            repeat(3) { bucket.take() }
            assertTrue(waits.isEmpty(), "the burst is not held back")
            bucket.take()
            bucket.take()
            assertEquals(listOf(1_000L, 1_000L), waits)
        }

    @Test
    fun `a long run of AniList requests stays under thirty in any minute`() =
        runTest {
            var now = 0L
            val bucket = RequestBucket(ANILIST_BURST, ANILIST_REFILL_MS, elapsedMs = { now }, wait = { now += it })
            val sentAt = ArrayList<Long>()
            repeat(200) {
                bucket.take()
                sentAt += now
            }

            val busiestMinute = sentAt.maxOf { start -> sentAt.count { it >= start && it < start + 60_000 } }
            assertTrue(busiestMinute <= 30, "the busiest minute held $busiestMinute requests")
        }

    @Test
    fun `the bucket refills with time and never holds more than its capacity`() =
        runTest {
            var now = 0L
            val waits = mutableListOf<Long>()
            val bucket =
                RequestBucket(capacity = 2, refillMs = 1_000, elapsedMs = { now }, wait = {
                    waits += it
                    now += it
                })
            repeat(2) { bucket.take() }
            now += 60_000
            repeat(2) { bucket.take() }
            assertTrue(waits.isEmpty(), "a rest refills the bucket")
            bucket.take()
            assertEquals(1, waits.size, "but only up to its capacity")
        }
}
