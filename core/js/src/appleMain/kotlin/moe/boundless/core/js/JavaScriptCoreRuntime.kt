package moe.boundless.core.js

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome

/**
 * The system JavaScriptCore behind [JsRuntime].
 *
 * JavaScriptCore allows serial use from any thread, so evaluations take turns on a lane and run on [dispatcher], never on
 * the caller. It cannot stop a script that never ends, so a caller that gives up leaves its script running: the caller is
 * released at once, the script's result is dropped, and the lane stays taken until the script ends.
 */
internal class JavaScriptCoreRuntime(
    private val context: ScriptContext,
    dispatcher: CoroutineDispatcher,
) : JsRuntime {
    private val lane = Mutex()

    override val canInterrupt: Boolean get() = false

    // Work runs here, not in the caller, so a caller can walk away from a script it cannot stop. Close runs here too, so
    // a caller that gives up waiting does not leave the context open.
    private val work = CoroutineScope(SupervisorJob() + dispatcher)
    private var closed = false

    override suspend fun evaluate(
        script: String,
        sourceName: String,
    ): Outcome<String?> {
        val call = work.async { lane.withLock { evaluateNow(script, sourceName) } }
        try {
            return call.await()
        } catch (cancelled: CancellationException) {
            // A script still waiting for the lane never starts. One already running carries on and its result is dropped.
            call.cancel()
            throw cancelled
        }
    }

    private fun evaluateNow(
        script: String,
        sourceName: String,
    ): Outcome<String?> {
        if (closed) return Outcome.Failure(AppError.Source(CLOSED_MESSAGE))
        return try {
            context.evaluate(script, sourceName)
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            Outcome.Failure(AppError.Source("The script could not be run: ${failure.message}"))
        }
    }

    override suspend fun close() {
        work.launch { lane.withLock { release() } }.join()
    }

    private fun release() {
        if (closed) return
        closed = true
        context.release()
    }

    private companion object {
        const val CLOSED_MESSAGE = "The JavaScript runtime is closed."
    }
}
