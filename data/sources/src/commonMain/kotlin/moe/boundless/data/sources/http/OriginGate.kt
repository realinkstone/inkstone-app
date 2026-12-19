package moe.boundless.data.sources.http

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import moe.boundless.data.sources.SourceLimits

/**
 * Bounds how many requests to one origin run at once, whatever concurrency a source's script or a screen's image grid
 * fires them with. A browser caps connections per host at 6, and a burst past that is the strongest sign to Cloudflare's
 * bot management that traffic is a script, which turns "solve a check once" into an address level rate limit. Capping it
 * here protects every source without any of them knowing. Waiters get a slot in the order they came, and a waiter that
 * is cancelled gives its place up.
 */
internal class OriginGate(
    private val limit: Int = SourceLimits.MAX_CONCURRENT_PER_ORIGIN,
) {
    private val lock = Mutex()
    private val gates = mutableMapOf<String, Semaphore>()

    suspend fun <T> run(
        origin: String,
        block: suspend () -> T,
    ): T {
        val gate = lock.withLock { gates.getOrPut(origin) { Semaphore(limit) } }
        return gate.withPermit { block() }
    }
}
