package moe.boundless.core.js

import kotlinx.coroutines.Dispatchers
import moe.boundless.core.common.Outcome

/** The runtime contract against the real QuickJS engine. */
class QuickJsRuntimeTest : JsRuntimeContract() {
    override suspend fun create(options: JsRuntimeOptions): Outcome<JsRuntime> = QuickJsRuntimeFactory(Dispatchers.Default).create(options)
}
