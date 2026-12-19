package moe.boundless.data.sources.http

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant

/**
 * One lane per source for the life of the app. The same instance is bound as [RateLanes] for the engine and as
 * [RateLaneStatuses] for a screen or a background job, so what they read is the lane the engine paces on.
 */
internal class DefaultRateLanes(
    private val clock: Clock,
) : RateLanes {
    private val lanes = MutableStateFlow<Map<String, DefaultRateLane>>(emptyMap())

    // Pauses by origin, so thirty sources on one host stop together when one of them is throttled. Expired ones are dropped on write.
    private val origins = MutableStateFlow<Map<String, Instant>>(emptyMap())

    override fun forSource(sourceId: String): RateLane {
        lanes.value[sourceId]?.let { return it }
        val created = DefaultRateLane(clock, ::originPausedUntil)
        val before = lanes.getAndUpdate { if (sourceId in it) it else it + (sourceId to created) }
        return before[sourceId] ?: created
    }

    override fun backOffOrigin(
        origin: String,
        pause: Duration,
    ) {
        val now = clock.now()
        val until = now + pause
        origins.update { current ->
            val live = current.filterValues { it > now }
            if ((live[origin] ?: until) > until) live else live + (origin to until)
        }
    }

    override fun originPausedUntil(origin: String): Instant? = origins.value[origin]?.takeIf { it > clock.now() }
}
