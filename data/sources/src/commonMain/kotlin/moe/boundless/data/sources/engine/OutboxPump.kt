package moe.boundless.data.sources.engine

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.js.JsRuntime
import kotlin.concurrent.Volatile
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * Runs a script and then reads what it left in the outbox. A promise reaction runs only after the script that queued it
 * has finished, so the read is always a second evaluate (design document, "Host protocol"). The two evaluates and the
 * hand over of the messages happen under one lock, and messages reach [dispatch] in the order they were sent. Only the read
 * of the outbox is shielded from cancellation: the script itself can be given up on, so a runtime that cannot stop a runaway
 * one (JavaScriptCore) does not keep the lock, and every later caller waiting on it, for as long as the script runs.
 *
 * [dispatch] must not call back into the pump while it runs: it routes, it does not wait.
 */
internal class OutboxPump(
    private val runtime: JsRuntime,
    private val dispatch: suspend (HostMessage) -> Unit,
) {
    private val lock = Mutex()

    @Volatile
    private var closed = false

    /** The time every evaluate of this runtime has taken so far, read after its outbox. Written under the lock, read without it. */
    @Volatile
    var scriptMillis: Long = 0
        private set

    /** Evaluates [script], hands over what it sent, and returns the outcome of [script]. After [close] it evaluates nothing. */
    suspend fun run(
        script: String,
        sourceName: String = "script.js",
    ): Outcome<String?> =
        lock.withLock {
            if (closed) return@withLock Outcome.Failure(AppError.Source(CLOSED))
            val began = TimeSource.Monotonic.markNow()
            val outcome =
                try {
                    runtime.evaluate(script, sourceName)
                } catch (cancelled: CancellationException) {
                    // A runtime that stops its script is free at once, and what the script sent before is read. One that cannot
                    // stop it is busy until it ends: reading would wait for that, so the messages wait for the next run.
                    if (runtime.canInterrupt) withContext(NonCancellable) { readOutbox() }
                    throw cancelled
                }
            withContext(NonCancellable) { readOutbox() }
            scriptMillis += began.elapsedNow().inWholeMilliseconds
            outcome
        }

    /** Waits for the script that is running, then closes the runtime. A late reply finds the pump closed and never reaches it. */
    suspend fun close() {
        // Not under the lock: a script this pump cannot stop may hold it for good.
        closed = true
        // Bounded: a runtime still busy with a script it cannot stop closes when that script ends, and nobody waits for it.
        withTimeoutOrNull(CLOSE_WAIT) { runtime.close() }
    }

    private suspend fun readOutbox() {
        val drained = runtime.evaluate(EnginePrelude.DRAIN)
        val text = (drained as? Outcome.Success)?.value ?: return
        for (message in decodeOutbox(text)) {
            try {
                dispatch(message)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // A bad message must not cost the ones behind it. The engine's router records its own failures.
                continue
            }
        }
    }
}

private val CLOSE_WAIT = 5.seconds
private const val CLOSED = "The JavaScript runtime is closed."

/**
 * The messages in the text `__drain()` returned. A script can send anything with `__send`, so an entry that is not
 * `{c: string, p: object}` is skipped and the rest are kept.
 */
internal fun decodeOutbox(text: String): List<HostMessage> {
    if (text == "[]") return emptyList()
    val array =
        try {
            Json.parseToJsonElement(text) as? JsonArray
        } catch (_: SerializationException) {
            null
        } ?: return emptyList()
    return array.mapNotNull { entry ->
        val message = entry as? JsonObject ?: return@mapNotNull null
        val channel = message.textOrNull("c") ?: return@mapNotNull null
        val payload = message["p"] as? JsonObject ?: return@mapNotNull null
        HostMessage(channel, payload)
    }
}
