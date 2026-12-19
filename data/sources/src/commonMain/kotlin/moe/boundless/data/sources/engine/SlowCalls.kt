package moe.boundless.data.sources.engine

import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.data.sources.SourceLimits
import kotlin.concurrent.Volatile
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * Says in the Error Log where the time of a slow source call went, so a reader's "this source is slow" can be told apart: the
 * site answering slowly, the source's own rate limit, a pause after throttle replies, a queue for a free connection, a security
 * check, or the script. A call is slow from [SourceLimits.slowCall], and a source is reported at most once a minute, so a source
 * that is slow on every call does not fill the log. No address and no title is named.
 */
internal class SlowCalls(
    private val sourceId: String,
    private val errorLog: ErrorLog,
    private val clock: Clock,
) {
    @Volatile
    private var lastAt: Instant? = null

    fun report(
        method: String,
        took: Duration,
        spent: Waits,
        answered: Boolean,
    ) {
        if (took < SourceLimits.slowCall) return
        val now = clock.now()
        val last = lastAt
        if (last != null && now - last < QUIET) return
        lastAt = now
        errorLog.record(describe(method, took, spent, answered), LogLevel.Warning, sourceId)
    }

    internal companion object {
        private val QUIET = 1.minutes

        fun describe(
            method: String,
            took: Duration,
            spent: Waits,
            answered: Boolean,
        ): String {
            val parts = mutableListOf<String>()
            if (spent.requests > 0) {
                val throttled = if (spent.throttled > 0) ", ${spent.throttled} throttled" else ""
                parts += "the network ${seconds(spent.networkMillis)} over ${spent.requests} requests$throttled"
            }
            if (spent.laneMillis >= SHOWN) parts += "its own pace and the pauses after throttle replies ${seconds(spent.laneMillis)}"
            if (spent.gateMillis >= SHOWN) parts += "waiting for a free connection to the site ${seconds(spent.gateMillis)}"
            if (spent.checkMillis >= SHOWN) parts += "security checks ${seconds(spent.checkMillis)}"
            if (spent.scriptMillis >= SHOWN) parts += "the script ${seconds(spent.scriptMillis)}"
            val head = "A slow source call: $method ${if (answered) "took" else "gave no answer after"} ${seconds(
                took.inWholeMilliseconds,
            )}"
            return if (parts.isEmpty()) "$head. Nothing it asked of the app took long." else "$head. Spent on ${parts.joinToString("; ")}."
        }

        /** Below this a part is not worth saying. */
        private const val SHOWN = 500L

        /** Milliseconds as seconds with one decimal. */
        fun seconds(millis: Long): String {
            val tenths = (millis + 50) / 100
            return "${tenths / 10}.${tenths % 10} s"
        }
    }
}
