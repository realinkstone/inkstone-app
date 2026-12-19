package moe.boundless.data.tracking

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.TimeSource

/**
 * Spaces a service's requests: up to [capacity] at once, then one every [refillMs]. A caller that finds the bucket empty waits its turn
 * (callers are served in the order they came), so a sweep over a whole library cannot outrun the limit the service sets and be answered
 * with 429. The clock and the wait are parameters so a test runs without real time.
 */
internal class RequestBucket(
    private val capacity: Int,
    private val refillMs: Long,
    private val elapsedMs: () -> Long = monotonicMillis(),
    private val wait: suspend (Long) -> Unit = { delay(it) },
) {
    private val gate = Mutex()
    private var tokens = capacity.toDouble()
    private var lastAt = elapsedMs()

    suspend fun take() {
        gate.withLock {
            refill()
            while (tokens < 1.0) {
                val missing = ((1.0 - tokens) * refillMs).toLong().coerceAtLeast(1L)
                wait(missing)
                refill()
            }
            tokens -= 1.0
        }
    }

    private fun refill() {
        val now = elapsedMs()
        val gained = (now - lastAt).coerceAtLeast(0L).toDouble() / refillMs
        if (gained > 0.0) {
            tokens = (tokens + gained).coerceAtMost(capacity.toDouble())
            lastAt = now
        }
    }

    private companion object {
        fun monotonicMillis(): () -> Long {
            val start = TimeSource.Monotonic.markNow()
            return { start.elapsedNow().inWholeMilliseconds }
        }
    }
}
