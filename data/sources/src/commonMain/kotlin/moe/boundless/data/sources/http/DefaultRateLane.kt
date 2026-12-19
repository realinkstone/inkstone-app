package moe.boundless.data.sources.http

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import moe.boundless.data.sources.SourceLimits
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private const val MILLIS_PER_SECOND = 1000.0
private const val MILLIS_PER_MINUTE = 60_000.0

/**
 * One source's request lane. Paces requests to the `rateLimit` the source declared and pauses after a throttle reply.
 * Kept for the life of the app and shared by every call and every engine of the source, so any thread may call any
 * method: the state is one immutable value changed by compare and set, and [acquire] reserves its slot in that one step.
 * The [clock] is injected so tests do not sleep.
 */
internal class DefaultRateLane(
    private val clock: Clock,
    /** When requests to an origin are paused until, for every source (see [RateLanes.backOffOrigin]). */
    private val originPause: (String) -> Instant? = { null },
) : RateLane {
    private data class State(
        val interval: Duration = Duration.ZERO,
        val nextSlot: Instant = NEVER,
        val pausedUntil: Instant = NEVER,
        val strikes: Int = 0,
        /** The origin this source last asked for, whose pause the lane's status includes. */
        val origin: String? = null,
    )

    private val state = MutableStateFlow(State())

    override val declaredInterval: Duration get() = state.value.interval

    override val isPaced: Boolean get() = declaredInterval > Duration.ZERO

    override val pausedUntil: Instant?
        get() {
            val current = state.value
            return maxOf(current.pausedUntil, originPauseOf(current.origin)).takeIf { it > clock.now() }
        }

    override val strikes: Int get() = state.value.strikes

    override val nextFreeAt: Instant?
        get() {
            val now = clock.now()
            return slotAt(state.value, now).takeIf { it > now }
        }

    override fun configure(
        requestsPerSecond: Double?,
        requestsPerMinute: Double?,
    ) {
        val gaps =
            listOfNotNull(
                requestsPerSecond?.takeIf { it > 0 }?.let { MILLIS_PER_SECOND / it },
                requestsPerMinute?.takeIf { it > 0 }?.let { MILLIS_PER_MINUTE / it },
            )
        if (gaps.isEmpty()) return
        val interval = ceil(gaps.reduce(::max)).toLong().milliseconds
        state.update { it.copy(interval = interval) }
    }

    override suspend fun acquire() {
        val wait = reserve()
        if (wait > Duration.ZERO) delay(wait)
    }

    override suspend fun acquire(origin: String) {
        val wait = reserve(origin)
        if (wait > Duration.ZERO) delay(wait)
    }

    /** How long the next request must wait for its slot. The slot is reserved by the same step that works this out. */
    fun reserve(origin: String? = null): Duration {
        val now = clock.now()
        val before =
            state.getAndUpdate {
                val seen = origin ?: it.origin
                it.copy(nextSlot = slotAt(it.copy(origin = seen), now) + it.interval, origin = seen)
            }
        return slotAt(before.copy(origin = origin ?: before.origin), now) - now
    }

    override fun backOff(retryAfter: String?): Duration {
        val now = clock.now()
        val told = parseRetryAfter(retryAfter, now)
        val after =
            state.updateAndGet { current ->
                val strikes = current.strikes + 1
                val until = now + pauseFor(strikes, told)
                current.copy(strikes = strikes, pausedUntil = if (until > current.pausedUntil) until else current.pausedUntil)
            }
        return pauseFor(after.strikes, told)
    }

    override fun recovered() {
        state.update { it.copy(strikes = 0) }
    }

    private fun slotAt(
        current: State,
        now: Instant,
    ): Instant = maxOf(now, current.nextSlot, current.pausedUntil, originPauseOf(current.origin))

    private fun originPauseOf(origin: String?): Instant = origin?.let(originPause) ?: NEVER

    private companion object {
        val NEVER: Instant = Instant.fromEpochMilliseconds(0)
    }
}

/** The pause for the [strikes]th throttle reply in a row: the site's own [told] gap, else the ladder, never above the cap. */
private fun pauseFor(
    strikes: Int,
    told: Duration?,
): Duration {
    val ladder = min(BACK_OFF_LADDER_CAP_SECONDS, 1 shl min(strikes, BACK_OFF_MAX_DOUBLINGS)).seconds
    return (told ?: ladder).coerceAtMost(SourceLimits.maxThrottlePause)
}

/** `Retry-After` as a gap: whole seconds, else an HTTP date (a date already past is no wait). Null when it is neither. */
private fun parseRetryAfter(
    value: String?,
    now: Instant,
): Duration? {
    val text = value?.trim() ?: return null
    text.toLongOrNull()?.let { return max(0L, it).seconds }
    val at = parseHttpDate(text) ?: return null
    return (at - now).coerceAtLeast(Duration.ZERO)
}
