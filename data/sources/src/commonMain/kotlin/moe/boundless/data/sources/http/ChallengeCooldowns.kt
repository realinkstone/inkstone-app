package moe.boundless.data.sources.http

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import moe.boundless.data.sources.SourceLimits
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant

/**
 * Which sites just failed a Cloudflare check. For a short while after a failure no request to the site is even tried,
 * because a retry loop against a check that just failed (a screen rebuilding and sending the same request again) is what
 * turns one challenge into an address level ban.
 */
internal class ChallengeCooldowns(
    private val clock: Clock,
    private val length: Duration = SourceLimits.challengeFailureCooldown,
) {
    private val lock = Mutex()
    private val until = mutableMapOf<String, Instant>()

    suspend fun isActive(origin: String): Boolean =
        lock.withLock {
            val end = until[origin] ?: return@withLock false
            if (clock.now() < end) return@withLock true
            until.remove(origin)
            false
        }

    suspend fun start(origin: String) {
        lock.withLock { until[origin] = clock.now() + length }
    }

    suspend fun clear(origin: String) {
        lock.withLock { until.remove(origin) }
    }
}
