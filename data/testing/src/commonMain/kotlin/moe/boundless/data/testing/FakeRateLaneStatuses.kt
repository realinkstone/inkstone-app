package moe.boundless.data.testing

import moe.boundless.data.sources.http.RateLaneStatus
import moe.boundless.data.sources.http.RateLaneStatuses
import kotlin.time.Duration
import kotlin.time.Instant

/** A [RateLaneStatus] a test writes by hand. The defaults are an idle lane. */
public data class FakeRateLane(
    override val isPaced: Boolean = false,
    override val declaredInterval: Duration = Duration.ZERO,
    override val pausedUntil: Instant? = null,
    override val strikes: Int = 0,
    override val nextFreeAt: Instant? = null,
) : RateLaneStatus

/**
 * A [RateLaneStatuses] whose lanes the test sets, so the update check and the search fan out can be driven past a paced
 * source or one paused after a throttle reply. A source nobody set reports an idle lane, as the real lookup does.
 */
public class FakeRateLaneStatuses : RateLaneStatuses {
    private val lanes = mutableMapOf<String, RateLaneStatus>()

    /** Makes [sourceId] report [lane] from now on. */
    public fun set(
        sourceId: String,
        lane: RateLaneStatus,
    ) {
        lanes[sourceId] = lane
    }

    /** Spaces the requests of [sourceId] by [interval], as a source that declared a rate limit. */
    public fun pace(
        sourceId: String,
        interval: Duration,
    ) {
        set(sourceId, FakeRateLane(isPaced = true, declaredInterval = interval))
    }

    /** Pauses [sourceId] until [until], as a lane does after a throttle reply. */
    public fun pause(
        sourceId: String,
        until: Instant,
        strikes: Int = 1,
    ) {
        val current = lanes[sourceId] ?: FakeRateLane()
        set(sourceId, FakeRateLane(current.isPaced, current.declaredInterval, until, strikes, current.nextFreeAt))
    }

    /** Ends the pause of [sourceId] and forgets its strikes, as an answer that was not a throttle reply does. */
    public fun resume(sourceId: String) {
        val current = lanes[sourceId] ?: return
        set(sourceId, FakeRateLane(current.isPaced, current.declaredInterval, null, 0, current.nextFreeAt))
    }

    /**
     * Takes the next slot of [sourceId]'s lane at [now], as a request does in the real lane: returns how long the request waits for
     * it and moves the moment the lane is free again by one gap. A source that declared no pace never waits.
     */
    public fun reserve(
        sourceId: String,
        now: Instant,
    ): Duration {
        val current = lanes[sourceId] ?: return Duration.ZERO
        if (!current.isPaced) return Duration.ZERO
        val slot = maxOf(now, current.nextFreeAt ?: now, current.pausedUntil ?: now)
        set(
            sourceId,
            FakeRateLane(current.isPaced, current.declaredInterval, current.pausedUntil, current.strikes, slot + current.declaredInterval),
        )
        return slot - now
    }

    /** Makes [sourceId] idle again. */
    public fun clear(sourceId: String) {
        lanes.remove(sourceId)
    }

    override fun statusOf(sourceId: String): RateLaneStatus = lanes[sourceId] ?: IDLE

    private companion object {
        val IDLE: RateLaneStatus = FakeRateLane()
    }
}
