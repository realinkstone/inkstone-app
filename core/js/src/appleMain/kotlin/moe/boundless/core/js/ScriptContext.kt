package moe.boundless.core.js

import moe.boundless.core.common.Outcome

/**
 * One script context that a runtime drives, one evaluation at a time from any thread. It is a seam so the runtime's lane,
 * its handling of callers that give up and its close can be tested without the engine.
 */
internal interface ScriptContext {
    /** Runs [script] and gives its completion value as text, or the failure. Promise jobs have run when this returns. */
    fun evaluate(
        script: String,
        sourceName: String,
    ): Outcome<String?>

    /** Frees the context. Safe to call twice. */
    fun release()
}
