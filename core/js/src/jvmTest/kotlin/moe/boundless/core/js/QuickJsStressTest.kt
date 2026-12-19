package moe.boundless.core.js

import kotlinx.coroutines.Dispatchers
import moe.boundless.core.common.Outcome

/** The stress contract against the real QuickJS engine. */
class QuickJsStressTest : JsRuntimeStressContract() {
    override suspend fun create(options: JsRuntimeOptions): Outcome<JsRuntime> = QuickJsRuntimeFactory(Dispatchers.Default).create(options)
}
