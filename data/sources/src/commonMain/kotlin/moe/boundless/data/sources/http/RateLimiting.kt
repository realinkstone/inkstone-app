package moe.boundless.data.sources.http

import kotlin.time.Duration

/** How many times a throttled request is retried before the throttle reply itself is handed to the source. */
internal const val MAX_THROTTLE_RETRIES: Int = 3

/** Whether a reply means the site wants this source to slow down: a 429, or a 503 that says when to come back. */
internal fun isThrottle(
    status: Int,
    headers: Map<String, String>,
): Boolean = status == 429 || (status == 503 && headers.containsKey("retry-after"))

/**
 * One source's request lane: spaces requests to the rate the source declared and pauses when the site pushes back.
 * Shared by every call and every engine of that source for the life of the app.
 */
internal interface RateLane : RateLaneStatus {
    /**
     * From the source's `rateLimit` option. Of the two limits given, the stricter (the larger gap) wins. That result
     * **replaces** the lane's interval, so a source that raises its limit takes effect the next time it loads; it is not
     * merged with an earlier, stricter one. A limit that is null, zero or negative is ignored, and with no usable limit
     * the interval stays as it was.
     */
    fun configure(
        requestsPerSecond: Double?,
        requestsPerMinute: Double?,
    )

    /** Suspends until this request's slot. Slots are handed out in call order. */
    suspend fun acquire()

    /**
     * [acquire] for a request to [origin]: it also waits out a pause that another source's throttle reply put on that origin,
     * and the lane remembers the origin, so its status reads that pause too.
     */
    suspend fun acquire(origin: String) {
        acquire()
    }

    /**
     * Pauses the lane after a throttle reply: for [retryAfter] (seconds, or an HTTP date) when it parses, otherwise 2,
     * 4, 8, 16, then 30 seconds. Never more than 60 seconds, and never shorter than a pause already in force. Counts a
     * strike. Returns the pause applied.
     */
    fun backOff(retryAfter: String?): Duration

    /** A reply that was not a throttle: the back-off ladder starts again from two seconds. */
    fun recovered()
}

/** Hands out the lane for a source, creating it on first use. */
internal interface RateLanes : RateLaneStatuses {
    fun forSource(sourceId: String): RateLane

    override fun statusOf(sourceId: String): RateLaneStatus = forSource(sourceId)

    /** Pauses every source's requests to [origin] for [pause], because one source got a throttle reply from it. */
    fun backOffOrigin(
        origin: String,
        pause: Duration,
    ) {}
}

/** Without a `Retry-After` the pause is two to the power of the strikes in a row, in seconds, doubling up to this many strikes. */
internal const val BACK_OFF_MAX_DOUBLINGS: Int = 5

/** The longest pause of the back-off ladder when the site names none: 2, 4, 8, 16, then 30 seconds. */
internal const val BACK_OFF_LADDER_CAP_SECONDS: Int = 30
