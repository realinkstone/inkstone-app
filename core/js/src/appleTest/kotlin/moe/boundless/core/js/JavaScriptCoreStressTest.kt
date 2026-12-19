package moe.boundless.core.js

import kotlinx.coroutines.Dispatchers
import moe.boundless.core.common.Outcome

/** The stress contract against the system JavaScriptCore, which has no heap limit and cannot stop a script. */
class JavaScriptCoreStressTest : JsRuntimeStressContract() {
    override val canInterrupt: Boolean = false
    override val enforcesMemoryLimit: Boolean = false

    override suspend fun create(options: JsRuntimeOptions): Outcome<JsRuntime> =
        JavaScriptCoreRuntimeFactory(Dispatchers.Default).create(options)
}
