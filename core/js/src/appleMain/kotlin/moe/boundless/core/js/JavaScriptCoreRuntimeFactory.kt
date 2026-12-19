package moe.boundless.core.js

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import moe.boundless.core.common.Outcome

/**
 * Makes JavaScriptCore runtimes. [dispatcher] is where their scripts run. JavaScriptCore has no heap limit, stack limit or
 * timeout to set, so the memory, stack and time options of [JsRuntimeOptions] are not used: it sizes its own stack to the
 * thread, and a runaway script is the caller's to abandon.
 */
internal class JavaScriptCoreRuntimeFactory(
    private val dispatcher: CoroutineDispatcher,
) : JsRuntimeFactory {
    override suspend fun create(options: JsRuntimeOptions): Outcome<JsRuntime> {
        val opened = arrayOfNulls<JavaScriptCoreContext>(1)
        val outcome =
            try {
                // Not cancellable: a context that was opened must reach a runtime or be released, never be dropped half way.
                withContext(dispatcher + NonCancellable) {
                    val result = JavaScriptCoreContext.open()
                    if (result is Outcome.Success) opened[0] = result.value
                    result
                }
            } catch (cancelled: CancellationException) {
                // The caller gave up while the context opened, and the value never reaches it.
                opened[0]?.release()
                throw cancelled
            }
        return when (outcome) {
            is Outcome.Success -> Outcome.Success(JavaScriptCoreRuntime(outcome.value, dispatcher))
            is Outcome.Failure -> outcome
        }
    }
}
