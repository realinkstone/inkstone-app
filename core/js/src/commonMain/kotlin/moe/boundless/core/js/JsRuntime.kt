package moe.boundless.core.js

import moe.boundless.core.common.Outcome

/**
 * One isolated JavaScript context: its own globals, its own heap. Source code and the bundled libraries live in it
 * for as long as it is open.
 *
 * The contract every platform implementation keeps, and every caller may rely on:
 * - **One at a time.** Calls on one runtime never overlap; later calls wait for earlier ones.
 * - **Jobs are drained.** When [evaluate] returns, every promise reaction the script queued has run. A script that
 *   ends while a promise still waits on something outside (a host reply) leaves it waiting.
 * - **Failures are values.** A script error, a script that ran too long, and a runtime that is already closed all come
 *   back as [Outcome.Failure] with [moe.boundless.core.common.AppError.Source]. Only coroutine cancellation throws.
 * - **No host callbacks.** A runtime never calls back into Kotlin. Scripts talk to the app by leaving messages for it
 *   to read (see the source engine design), which keeps every platform engine behind this one small interface.
 */
public interface JsRuntime {
    /**
     * Runs [script] and returns its completion value as text. Strings come back as they are, numbers and booleans in
     * their JavaScript text form, and `undefined` and `null` as null. Objects are not converted: `JSON.stringify`
     * them in the script. [sourceName] only labels errors and stack traces.
     */
    public suspend fun evaluate(
        script: String,
        sourceName: String = "script.js",
    ): Outcome<String?>

    /**
     * False where a running script cannot be stopped (JavaScriptCore): a caller that gives up leaves its script running and the
     * runtime is blocked until it ends, so the engine above retires such a runtime instead of waiting on it.
     */
    public val canInterrupt: Boolean get() = true

    /** Releases the context. Safe to call twice. Waits for a running [evaluate] to finish first. */
    public suspend fun close()
}

/** Limits for one runtime. A limit of zero means the engine default. */
public data class JsRuntimeOptions(
    /** Heap limit. A source that allocates past it fails with an out of memory error instead of taking the app down. */
    val memoryLimitBytes: Long = DEFAULT_MEMORY_LIMIT_BYTES,
    /**
     * Native stack limit, which bounds recursion depth. Zero keeps the engine default, which is what to use unless the
     * threads that run scripts are known to have more stack: a limit above the real stack crashes instead of throwing.
     */
    val maxStackSizeBytes: Long = 0,
    /**
     * Longest one [JsRuntime.evaluate] may run. It bounds a single synchronous stretch (parsing a page, a loop), not a
     * call that waits on the network. Honoured where the engine can interrupt a script (QuickJS), ignored where it
     * cannot (JavaScriptCore).
     */
    val evaluationTimeoutMillis: Long = DEFAULT_EVALUATION_TIMEOUT_MILLIS,
) {
    public companion object {
        public const val DEFAULT_MEMORY_LIMIT_BYTES: Long = 128L * 1024 * 1024
        public const val DEFAULT_EVALUATION_TIMEOUT_MILLIS: Long = 30_000
    }
}

/** Creates runtimes. The platform supplies it through [jsPlatformModule]: QuickJS on Android, JavaScriptCore on Apple. */
public interface JsRuntimeFactory {
    /** A new, empty runtime, or a failure when the engine cannot start. */
    public suspend fun create(options: JsRuntimeOptions = JsRuntimeOptions()): Outcome<JsRuntime>
}
