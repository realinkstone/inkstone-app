package moe.boundless.feature.reader

import kotlinx.coroutines.Job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.Volatile

/**
 * The last writes of readers that were just closed (reading position and time). A process that is about to exit waits for them
 * with [settle], so quitting right after a page turn does not lose where the reader was.
 */
public object ReaderFlushes {
    @Volatile
    private var pending: List<Job> = emptyList()

    internal fun track(job: Job) {
        pending = pending.filter { it.isActive } + job
    }

    /** Waits up to [timeoutMs] for the writes of closed readers to finish. */
    public suspend fun settle(timeoutMs: Long = DEFAULT_WAIT_MS) {
        val jobs = pending.filter { it.isActive }
        if (jobs.isEmpty()) return
        withTimeoutOrNull(timeoutMs) { jobs.joinAll() }
    }

    private const val DEFAULT_WAIT_MS = 3_000L
}
