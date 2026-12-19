package moe.boundless.data.sources.engine

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import kotlin.coroutines.CoroutineContext

/**
 * The host half of `setTimeout` and `clearTimeout`. The script sends `{id, ms}` and the engine fires `__fire(id)` after
 * the delay; `{id, cancel: true}` stops a wait that is no longer needed, so a cleared timer wakes nothing. Everything
 * runs in the engine's scope, so closing the engine ends every wait.
 */
internal class EngineTimers(
    private val scope: CoroutineScope,
    private val context: CoroutineContext,
    private val maxLive: Int = MAX_LIVE_TIMERS,
    private val maxBareZeroDelay: Int = MAX_BARE_ZERO_DELAY_TIMERS,
    /** Called once a script's timers run away. The timers are all gone by then, and no timer is armed for this message. */
    private val onStorm: suspend (reason: String) -> Unit = {},
    private val fire: suspend (timerId: Long) -> Unit,
) {
    private val lock = Mutex()
    private val waiting = mutableMapOf<Long, Job>()
    private var bareZeroDelay = 0

    /** The script waited on the host (a request, a reply, a finished call), so a run of immediate timers is not a storm. */
    suspend fun noteHostWork() {
        lock.withLock { bareZeroDelay = 0 }
    }

    /** Stops every wait. For an engine that went idle after a call was cut short: nobody wants what its script scheduled. */
    suspend fun cancelAll() {
        val jobs =
            lock.withLock {
                waiting.values.toList().also {
                    waiting.clear()
                    bareZeroDelay = 0
                }
            }
        jobs.forEach { it.cancel() }
    }

    suspend fun handle(payload: JsonObject) {
        val id = payload.wholeNumberOrNull("id") ?: return
        if (payload.flagOrNull("cancel") == true) {
            lock.withLock { waiting.remove(id) }?.cancel()
            return
        }
        val delayMillis = (payload.wholeNumberOrNull("ms") ?: 0L).coerceIn(0L, MAX_DELAY_MILLIS)
        var storm: String? = null
        val stopped =
            lock.withLock {
                if (delayMillis == 0L) bareZeroDelay += 1 else bareZeroDelay = 0
                storm =
                    when {
                        bareZeroDelay > maxBareZeroDelay -> STORM_IMMEDIATE
                        id !in waiting && waiting.size >= maxLive -> STORM_LIVE
                        else -> null
                    }
                if (storm == null) {
                    null
                } else {
                    waiting.values.toList().also {
                        waiting.clear()
                        bareZeroDelay = 0
                    }
                }
            }
        if (stopped != null) {
            stopped.forEach { it.cancel() }
            onStorm(storm.orEmpty())
            return
        }
        lock.withLock {
            waiting.remove(id)?.cancel()
            waiting[id] =
                scope.launch(context) {
                    delay(delayMillis)
                    lock.withLock { waiting.remove(id) }
                    fire(id)
                }
        }
    }

    internal companion object {
        const val STORM_IMMEDIATE = "The source kept scheduling timers that fire at once without waiting for anything."
        const val STORM_LIVE = "The source scheduled too many timers at the same time."

        /** Timers one engine keeps waiting at once. A source needs a handful. */
        const val MAX_LIVE_TIMERS = 256

        /** Timers set with no delay, one after another with no host work between, before the run is a storm. */
        const val MAX_BARE_ZERO_DELAY_TIMERS = 5_000

        /** The largest delay the prelude sends, 2147483647 milliseconds as in browsers. */
        const val MAX_DELAY_MILLIS = 2_147_483_647L
    }
}
