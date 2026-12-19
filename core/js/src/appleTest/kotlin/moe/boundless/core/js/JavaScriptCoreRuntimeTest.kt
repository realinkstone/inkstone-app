package moe.boundless.core.js

import kotlinx.coroutines.Dispatchers
import moe.boundless.core.common.Outcome

/**
 * The runtime contract against the system JavaScriptCore, including that promise jobs have run when evaluate returns.
 * It cannot stop a running script, so the timeout test is skipped.
 */
class JavaScriptCoreRuntimeTest : JsRuntimeContract() {
    override val canInterrupt: Boolean = false

    override suspend fun create(options: JsRuntimeOptions): Outcome<JsRuntime> =
        JavaScriptCoreRuntimeFactory(Dispatchers.Default).create(options)
}
