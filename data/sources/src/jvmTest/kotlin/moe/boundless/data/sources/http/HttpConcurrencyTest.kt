package moe.boundless.data.sources.http

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import moe.boundless.core.testing.FakeClock
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

/** The shared pieces of the HTTP client are called from many threads at once in the app, so they are tried that way here. */
class HttpConcurrencyTest {
    private fun body(size: Int) = SourceResponse(200, emptyMap(), "x".repeat(size))

    @Test
    fun `reservations made from many threads get distinct slots`() =
        runBlocking(Dispatchers.Default) {
            val lane = DefaultRateLane(FakeClock())
            lane.configure(requestsPerSecond = 100.0, requestsPerMinute = null)

            val waits = (0 until 2_000).map { async { lane.reserve() } }.awaitAll()

            assertEquals(2_000, waits.toSet().size)
            assertEquals(10.milliseconds * 1_999, waits.max())
        }

    @Test
    fun `a lane asked for from many threads is one lane`() =
        runBlocking(Dispatchers.Default) {
            val lanes = DefaultRateLanes(FakeClock())

            val found = (0 until 500).map { async { lanes.forSource("shared") } }.awaitAll()

            assertEquals(1, found.map { System.identityHashCode(it) }.toSet().size)
        }

    @Test
    fun `strikes counted from many threads are all counted`() =
        runBlocking(Dispatchers.Default) {
            val lane = DefaultRateLane(FakeClock())

            (0 until 400).map { launch { lane.backOff(null) } }.forEach { it.join() }

            assertEquals(400, lane.strikes)
        }

    @Test
    fun `the cache stays within its caps under concurrent use`() =
        runBlocking(Dispatchers.Default) {
            val cache = ResponseCache(FakeClock())

            (0 until 4_000)
                .map { i ->
                    launch {
                        cache.put("k${i % 500}", body(1_000))
                        cache.get("k${(i * 7) % 500}")
                        if (i % 997 == 0) cache.invalidateAll()
                    }
                }.forEach { it.join() }

            val entries = cache.entryCount()
            assertTrue(entries <= 200)
            assertEquals(entries * 2_000, cache.byteCount())
        }

    @Test
    fun `an invalidation is never lost to a concurrent store`() =
        runBlocking(Dispatchers.Default) {
            val cache = ResponseCache(FakeClock())
            (0 until 100).map { launch { cache.put("k$it", body(10)) } }.forEach { it.join() }

            cache.invalidateAll()

            assertEquals(0, cache.entryCount())
        }

    @Test
    fun `the gate never lets more than six through at once`() =
        runBlocking(Dispatchers.Default) {
            val gate = OriginGate()
            val inside = AtomicInteger()
            val highest = AtomicInteger()

            (0 until 200)
                .map {
                    launch {
                        gate.run("https://example.com") {
                            val now = inside.incrementAndGet()
                            highest.updateAndGet { maxOf(it, now) }
                            delay(2)
                            inside.decrementAndGet()
                        }
                    }
                }.forEach { it.join() }

            assertEquals(6, highest.get())
            assertEquals(0, inside.get())
        }
}
