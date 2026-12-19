package moe.boundless.feature.backup.icloud

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * Keeps automatic work to one run in a [gap]: a run that comes too soon waits for the gap to pass, or is skipped when it would only
 * repeat the last one. The first run goes at once. The clock is a parameter so a test sets it.
 */
internal class SyncPacer(
    private val gap: Duration = 60.seconds,
    private val now: () -> Long =
        TimeSource.Monotonic.let { source ->
            val start = source.markNow();
            { start.elapsedNow().inWholeMilliseconds }
        },
) {
    private var lastRun: Long? = null

    /** How long until a run may start: zero when it may go now. */
    fun waitMillis(): Long {
        val last = lastRun ?: return 0L
        return (last + gap.inWholeMilliseconds - now()).coerceAtLeast(0L)
    }

    /** Whether a run may start now. */
    fun isOpen(): Boolean = waitMillis() == 0L

    /** A run started now. */
    fun ran() {
        lastRun = now()
    }
}
