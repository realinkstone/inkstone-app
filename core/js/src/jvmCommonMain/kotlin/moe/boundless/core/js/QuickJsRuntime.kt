package moe.boundless.core.js

import com.dokar.quickjs.QuickJsException
import com.dokar.quickjs.QuickJsInterruptedException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import java.util.concurrent.atomic.AtomicReference

/**
 * Makes QuickJS runtimes. [jobDispatcher] is the library's own dispatcher for host function jobs, which this module
 * never registers; scripts run on a private thread of their own (see [newScriptDispatcher]).
 */
internal class QuickJsRuntimeFactory(
    private val jobDispatcher: CoroutineDispatcher,
    private val openEngine: (CoroutineDispatcher, JsRuntimeOptions) -> QuickJsEngine = ::openLibraryEngine,
) : JsRuntimeFactory {
    override suspend fun create(options: JsRuntimeOptions): Outcome<JsRuntime> {
        val scripts = newScriptDispatcher()
        val opened = AtomicReference<QuickJsEngine?>()
        val engine =
            try {
                // Not cancellable: an engine that was opened must reach a runtime or be closed, never be dropped half way.
                withContext(scripts + NonCancellable) { openEngine(jobDispatcher, options).also { opened.set(it) } }
            } catch (cancelled: CancellationException) {
                // The caller gave up while the engine opened, and the value never reaches it.
                opened.get()?.closeQuietly()
                throw cancelled
            } catch (
                @Suppress("TooGenericExceptionCaught") failure: Exception,
            ) {
                return startFailure(failure)
            } catch (failure: LinkageError) {
                // A missing or unusable native library (wrong ABI, a 16 KB page device) is a value, not a crash.
                return startFailure(failure)
            }
        return Outcome.Success(QuickJsRuntime(engine, scripts))
    }

    private fun startFailure(failure: Throwable): Outcome<Nothing> =
        Outcome.Failure(AppError.Source("The JavaScript engine could not start: ${failure.message}"))
}

/**
 * One QuickJS context. Evaluations are serialised by a lane and run on [scripts], a thread with room for deep recursion.
 *
 * A cancelled caller stops its own script: the library interrupts a running evaluation when its coroutine is cancelled,
 * and the runtime stays usable.
 *
 * QuickJS reports a promise that rejects with no handler as a failure of the evaluation that sees it, where
 * JavaScriptCore stays silent. The script's effects have all happened, so a caller that does not need the value of
 * such an evaluation (a reply delivered to a script, a timer) should ignore its failure.
 */
internal class QuickJsRuntime(
    private val engine: QuickJsEngine,
    private val scripts: CoroutineDispatcher,
) : JsRuntime {
    private val lane = Mutex()

    // Close runs here, not in the caller, so a caller that gives up waiting does not leave the runtime open.
    private val releases = CoroutineScope(SupervisorJob() + scripts)
    private var closed = false

    override suspend fun evaluate(
        script: String,
        sourceName: String,
    ): Outcome<String?> =
        withContext(scripts) {
            lane.withLock {
                if (closed) return@withLock Outcome.Failure(AppError.Source(CLOSED_MESSAGE))
                run(script, sourceName)
            }
        }

    private suspend fun run(
        script: String,
        sourceName: String,
    ): Outcome<String?> =
        try {
            val value = engine.evaluate(script, sourceName)
            val outcome = Outcome.Success(quickJsText(value))
            if (!value.isPlain()) clearPendingException()
            outcome
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: QuickJsInterruptedException) {
            clearPendingException()
            Outcome.Failure(AppError.Source(INTERRUPTED_MESSAGE))
        } catch (failure: QuickJsException) {
            clearPendingException()
            Outcome.Failure(AppError.Source(quickJsFailureText(failure)))
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            Outcome.Failure(AppError.Source("The script could not be run: ${failure.message}"))
        } catch (_: OutOfMemoryError) {
            Outcome.Failure(AppError.Source(TOO_LARGE_MESSAGE))
        }

    /**
     * After it fails to convert a result (a symbol, or an object with a symbol key such as `Math`) quickjs-kt can leave a
     * JavaScript exception pending, and the next evaluation fails with "cannot convert symbol to string" for no fault of its
     * own. One throwaway evaluation takes it, so the next caller never sees it.
     */
    private suspend fun clearPendingException() {
        try {
            engine.evaluate("0", "flush.js")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") _: Exception,
        ) {
            // This is the exception being cleared.
        }
    }

    private fun Any?.isPlain(): Boolean = this == null || this is String || this is Boolean || this is Int || this is Long || this is Double

    override suspend fun close() {
        releases.launch { lane.withLock { release() } }.join()
    }

    private fun release() {
        if (closed) return
        closed = true
        engine.closeQuietly()
    }

    private companion object {
        const val CLOSED_MESSAGE = "The JavaScript runtime is closed."
        const val INTERRUPTED_MESSAGE = "The script ran too long and was stopped."
        const val TOO_LARGE_MESSAGE = "The script produced more text than the app can hold."
    }
}

/** Closes the engine, ignoring a refusal: the runtime is unusable either way and close must not throw. */
private fun QuickJsEngine.closeQuietly() {
    try {
        close()
    } catch (
        @Suppress("TooGenericExceptionCaught") _: Exception,
    ) {
        // Nothing to recover: the native memory may leak, which is better than a crash on close.
    }
}
