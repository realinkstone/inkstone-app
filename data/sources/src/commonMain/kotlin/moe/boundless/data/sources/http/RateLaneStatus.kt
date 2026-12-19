package moe.boundless.data.sources.http

import kotlin.time.Duration
import kotlin.time.Instant

/**
 * What a source's request lane is doing, read only. Background work such as the library update checker and library
 * migration reads it to spread requests to a slow or throttled source instead of adding to the pressure.
 */
public interface RateLaneStatus {
    /** Whether the source declared a `rateLimit` that spaces its requests. */
    public val isPaced: Boolean

    /** The gap the source declared between requests, zero when it declared none. */
    public val declaredInterval: Duration

    /**
     * When the lane is paused until after a throttle reply, or null when it is not paused now. Includes a pause on the origin the
     * source last called, which another source's throttle reply may have set.
     */
    public val pausedUntil: Instant?

    /** Throttle replies in a row since the last answer that was not one. */
    public val strikes: Int

    /**
     * When the lane can next serve a request without making it wait, after its pace and after any pause; null when it can serve
     * one now. The library update check starts a title of a paced source only then, so no title sits asleep in the lane holding
     * one of the check's slots.
     */
    public val nextFreeAt: Instant?
}

/** Looks up the read only [RateLaneStatus] of a source. A source that never declared a limit reports an idle lane. */
public interface RateLaneStatuses {
    public fun statusOf(sourceId: String): RateLaneStatus

    /**
     * When requests to [origin] (`https://host`) are paused until, for every source, after any source got a throttle reply from it;
     * null when they are not. A scheduler that spreads work over many sources reads it to leave a throttled site alone.
     */
    public fun originPausedUntil(origin: String): Instant? = null
}
