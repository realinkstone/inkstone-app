package moe.boundless.feature.downloads.engine

import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import moe.boundless.core.model.downloads.DownloadPolicy
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * Spaces the page requests to each source and caps how many run at once across every title of it (the Flutter `DownloadPacer`).
 * Not thread safe: the engine calls it from its one control thread. [now] is the clock in milliseconds and [sleep] the wait the
 * engine can cut short, so a test can run it on a virtual clock.
 */
internal class DownloadPacer(
    private val now: () -> Long,
    private val sleep: suspend (Duration) -> Unit,
    private val maxInFlight: Int = DownloadPolicy.MAX_IN_FLIGHT_PER_SOURCE,
) {
    private class Lane(
        permits: Int,
    ) {
        val slots = Semaphore(permits)
        var nextStart = 0L
        var inFlight = 0
    }

    private val lanes = HashMap<String, Lane>()

    private fun lane(sourceId: String): Lane = lanes.getOrPut(sourceId) { Lane(maxInFlight) }

    /** Runs [request] once a slot of [sourceId] is free and [spacing] has passed since the last start of that source. */
    suspend fun <T> run(
        sourceId: String,
        spacing: Duration,
        request: suspend () -> T,
    ): T {
        val lane = lane(sourceId)
        return lane.slots.withPermit {
            lane.inFlight++
            try {
                val time = now()
                val start = maxOf(lane.nextStart, time)
                lane.nextStart = start + spacing.inWholeMilliseconds
                val wait = start - time
                if (wait > 0L) sleep(wait.milliseconds)
                request()
            } finally {
                lane.inFlight--
            }
        }
    }

    /** Holds back every later request to [sourceId] for [delay]. */
    fun holdFor(
        sourceId: String,
        delay: Duration,
    ) {
        val lane = lane(sourceId)
        val until = now() + delay.inWholeMilliseconds
        if (until > lane.nextStart) lane.nextStart = until
    }

    /** How many requests of [sourceId] are in flight now. */
    fun inFlightFor(sourceId: String): Int = lanes[sourceId]?.inFlight ?: 0
}
