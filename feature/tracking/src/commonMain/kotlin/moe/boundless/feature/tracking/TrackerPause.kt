package moe.boundless.feature.tracking

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import moe.boundless.core.common.AppError
import moe.boundless.core.model.tracking.TrackerId

/**
 * Holds a tracker back after a failure that more requests would not cure: the phone has no network, the tracker asked for a wait
 * (429), or it is failing on its side. Background reads skip a paused tracker without a request and without a log line, so a library
 * of hundreds of linked titles costs one request and one line, not hundreds. A reader's own action is never held back by it.
 */
internal class TrackerPause(
    private val nowMs: () -> Long,
) {
    private val gate = Mutex()
    private val until = HashMap<TrackerId, Long>()
    private val spoken = HashMap<String, Long>()

    suspend fun isPaused(tracker: TrackerId): Boolean = gate.withLock { (until[tracker] ?: 0L) > nowMs() }

    /** Pauses [tracker] for [seconds]. True when it was not paused before, so the caller says so once. */
    suspend fun pause(
        tracker: TrackerId,
        seconds: Int,
    ): Boolean =
        gate.withLock {
            val now = nowMs()
            val wasPaused = (until[tracker] ?: 0L) > now
            val end = now + seconds.coerceAtLeast(1) * MS_PER_SECOND
            if (end > (until[tracker] ?: 0L)) until[tracker] = end
            !wasPaused
        }

    suspend fun resume(tracker: TrackerId) {
        gate.withLock { until.remove(tracker) }
    }

    /** True at most once per [windowMs] for [key], so one message repeated for every title is written once. */
    suspend fun shouldSpeak(
        key: String,
        windowMs: Long = SPEAK_WINDOW_MS,
    ): Boolean =
        gate.withLock {
            val now = nowMs()
            val last = spoken[key]
            if (last != null && now - last < windowMs) return@withLock false
            if (spoken.size > MAX_KEYS) spoken.clear()
            spoken[key] = now
            true
        }

    companion object {
        const val NETWORK_PAUSE_SECONDS = 90
        const val RATE_LIMIT_PAUSE_SECONDS = 60
        const val SERVER_PAUSE_SECONDS = 30
        private const val SPEAK_WINDOW_MS = 60_000L
        private const val MAX_KEYS = 200
        private const val MS_PER_SECOND = 1000L
        private const val TOO_MANY = 429
        private const val SERVER_FIRST = 500
        private const val SERVER_LAST = 599

        /** The seconds a failure asks a tracker to rest for, or null when the failure is the title's own and more requests may work. */
        fun restFor(error: AppError): Int? =
            when {
                error is AppError.Network -> NETWORK_PAUSE_SECONDS
                error is AppError.Http && error.status == TOO_MANY -> error.retryAfterSeconds ?: RATE_LIMIT_PAUSE_SECONDS
                error is AppError.Http && error.status in SERVER_FIRST..SERVER_LAST -> error.retryAfterSeconds ?: SERVER_PAUSE_SECONDS
                else -> null
            }
    }
}
