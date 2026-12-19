package moe.boundless.data.sources.http

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import moe.boundless.core.testing.FakeHttpTransport
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

@OptIn(ExperimentalCoroutinesApi::class)
class SourceHttpClientCacheTest {
    private fun counting(body: (String) -> String = { "body" }): Pair<HttpHarness, () -> Int> {
        var calls = 0
        val harness =
            HttpHarness { request ->
                calls++
                FakeHttpTransport.ok(body(request.url))
            }
        return harness to { calls }
    }

    @Test
    fun `a second GET to the same URL is served from the cache and not the network`() =
        runTest {
            val (harness, calls) = counting()

            val first = harness.get("https://example.com/a").success()
            val second = harness.get("https://example.com/a").success()

            assertEquals(1, calls())
            assertEquals(first.body, second.body)
        }

    @Test
    fun `different URLs are cached independently`() =
        runTest {
            val (harness, calls) = counting()

            harness.get("https://example.com/a")
            harness.get("https://example.com/b")
            harness.get("https://example.com/a")

            assertEquals(2, calls())
        }

    @Test
    fun `a response that is not a success is never cached`() =
        runTest {
            var calls = 0
            val harness =
                HttpHarness {
                    calls++
                    FakeHttpTransport.ok("not found", status = 404)
                }

            harness.get("https://example.com/missing")
            harness.get("https://example.com/missing")

            assertEquals(2, calls)
        }

    @Test
    fun `invalidateAll sends the next call back to the network`() =
        runTest {
            val (harness, calls) = counting()

            harness.get("https://example.com/a")
            harness.client.invalidateAll()
            harness.get("https://example.com/a")

            assertEquals(2, calls())
        }

    @Test
    fun `invalidateAll on one client never affects another instance`() =
        runTest {
            val (first, firstCalls) = counting()
            val (second, _) = counting()

            first.get("https://example.com/a")
            second.client.invalidateAll()
            first.get("https://example.com/a")

            assertEquals(1, firstCalls())
        }

    @Test
    fun `a cached answer lives for 90 seconds`() =
        runTest {
            val (harness, calls) = counting()
            harness.get("https://example.com/a")

            harness.clock.advance(89.seconds)
            harness.get("https://example.com/a")
            assertEquals(1, calls())

            harness.clock.advance(1.seconds)
            harness.get("https://example.com/a")
            assertEquals(2, calls())
        }

    @Test
    fun `an expired entry is replaced by the fresh answer`() =
        runTest {
            var version = 0
            val harness = HttpHarness { FakeHttpTransport.ok("v${++version}") }
            harness.get("https://example.com/a")
            harness.clock.advance(91.seconds)

            val fresh = harness.get("https://example.com/a").success()
            val again = harness.get("https://example.com/a").success()

            assertEquals("v2", fresh.body)
            assertEquals("v2", again.body)
        }

    @Test
    fun `a clock that goes back does not keep an entry alive`() =
        runTest {
            val (harness, calls) = counting()
            harness.get("https://example.com/a")

            harness.clock.advance((-5).seconds)
            harness.get("https://example.com/a")

            assertEquals(2, calls())
        }

    @Test
    fun `the cache holds at most 200 entries and drops the oldest first`() =
        runTest {
            val (harness, calls) = counting { "x" }
            for (i in 0 until 260) harness.get("https://example.com/p/$i")
            assertEquals(200, harness.client.cache.entryCount())
            assertEquals(260, calls())

            harness.get("https://example.com/p/259")
            assertEquals(260, calls())
            harness.get("https://example.com/p/0")
            assertEquals(261, calls())
        }

    @Test
    fun `the cache holds at most 8 MB counting two bytes a character`() =
        runTest {
            val (harness, _) = counting { "a".repeat(100_000) }
            for (i in 0 until 60) {
                harness.get("https://example.com/big/$i")
                assertTrue(harness.client.cache.byteCount() <= 8 * 1024 * 1024)
            }

            val entries = harness.client.cache.entryCount()
            assertTrue(entries < 60)
            assertTrue(entries > 30)
            assertEquals(entries * 200_000, harness.client.cache.byteCount())
        }

    @Test
    fun `one body bigger than the whole cap is not kept`() =
        runTest {
            val (harness, calls) = counting { "a".repeat(8 * 1024 * 1024 / 2 + 10) }

            harness.get("https://example.com/huge")
            harness.get("https://example.com/huge")

            assertEquals(2, calls())
            assertEquals(0, harness.client.cache.entryCount())
            assertEquals(0, harness.client.cache.byteCount())
        }

    @Test
    fun `a repeated URL replaces its entry and does not double count`() =
        runTest {
            val (harness, _) = counting { "a".repeat(1_000) }
            harness.get("https://example.com/same")
            harness.client.invalidateAll()
            harness.get("https://example.com/same")
            assertEquals(1, harness.client.cache.entryCount())
            assertEquals(2_000, harness.client.cache.byteCount())

            harness.client.invalidateAll()

            assertEquals(0, harness.client.cache.byteCount())
        }

    @Test
    fun `expired entries leave from the front as new ones arrive`() =
        runTest {
            val (harness, _) = counting()
            for (i in 0 until 5) harness.get("https://example.com/old/$i")
            harness.clock.advance(91.seconds)

            harness.get("https://example.com/new")

            assertEquals(1, harness.client.cache.entryCount())
        }

    @Test
    fun `the cost of a send does not grow with the number of entries held`() =
        runTest {
            val (harness, _) = counting { "x" }
            for (i in 0 until 200) harness.get("https://example.com/f/$i")

            val start = TimeSource.Monotonic.markNow()
            for (i in 0 until 2_000) harness.get("https://example.com/f/${i % 200}")

            // 2,000 hits over 200 entries. A scan of every entry per send would be 400,000 steps. The bound is generous, it
            // only catches a regression to something much slower.
            assertTrue(start.elapsedNow() < 2.seconds)
        }
}
