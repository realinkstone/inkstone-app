package moe.boundless.data.sources.fakes

import moe.boundless.data.sources.http.RateLane
import moe.boundless.data.sources.http.RateLanes
import kotlin.time.Duration
import kotlin.time.Instant

/** A lane that never waits and writes down what it was asked, so a test can assert on pacing decisions. */
internal class FakeRateLane : RateLane {
    override var declaredInterval: Duration = Duration.ZERO
    override var pausedUntil: Instant? = null
    override var strikes: Int = 0
    override var nextFreeAt: Instant? = null
    override val isPaced: Boolean get() = declaredInterval > Duration.ZERO

    val configured = mutableListOf<Pair<Double?, Double?>>()
    var acquired = 0
        private set
    val backOffs = mutableListOf<String?>()
    var recoveries = 0
        private set

    override fun configure(
        requestsPerSecond: Double?,
        requestsPerMinute: Double?,
    ) {
        configured += requestsPerSecond to requestsPerMinute
    }

    override suspend fun acquire() {
        acquired++
    }

    override fun backOff(retryAfter: String?): Duration {
        backOffs += retryAfter
        strikes++
        return Duration.ZERO
    }

    override fun recovered() {
        recoveries++
        strikes = 0
    }
}

/** One [FakeRateLane] per source id, created on first use. */
internal class FakeRateLanes : RateLanes {
    private val lanes = mutableMapOf<String, FakeRateLane>()

    override fun forSource(sourceId: String): FakeRateLane = lanes.getOrPut(sourceId) { FakeRateLane() }
}
