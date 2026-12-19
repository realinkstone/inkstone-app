package moe.boundless.core.js

import com.dokar.quickjs.QuickJs
import com.dokar.quickjs.evaluate
import kotlinx.coroutines.CoroutineDispatcher

/** The stack limit when a caller asks for none. It is what QuickJS uses without being told, written down so a new library cannot change it. */
internal const val DEFAULT_STACK_LIMIT_BYTES: Long = 1L * 1024 * 1024

/** The largest stack limit a caller may ask for. The script thread has twice this. */
internal const val MAX_STACK_LIMIT_BYTES: Long = 2L * 1024 * 1024

/**
 * What [QuickJsRuntime] needs from the QuickJS library: one evaluation and a close. It is a seam so the failure paths
 * of the runtime can be tested with an engine that misbehaves on purpose.
 */
internal interface QuickJsEngine {
    /** Runs [script] and returns its completion value as the library converts it. Throws what the library throws. */
    suspend fun evaluate(
        script: String,
        sourceName: String,
    ): Any?

    /** Frees the native runtime. */
    fun close()
}

internal class LibraryQuickJsEngine(
    private val quickJs: QuickJs,
) : QuickJsEngine {
    override suspend fun evaluate(
        script: String,
        sourceName: String,
    ): Any? = quickJs.evaluate<Any?>(script, filename = sourceName)

    override fun close() = quickJs.close()
}

/** Opens the real QuickJS engine with [options] applied. Frees it again when a limit is refused. */
internal fun openLibraryEngine(
    jobDispatcher: CoroutineDispatcher,
    options: JsRuntimeOptions,
): QuickJsEngine {
    val quickJs = QuickJs.create(jobDispatcher)
    try {
        if (options.memoryLimitBytes > 0) quickJs.memoryLimit = options.memoryLimitBytes
        // A request past what the script thread holds would run off its end, so it is cut.
        quickJs.maxStackSize =
            if (options.maxStackSizeBytes > 0) options.maxStackSizeBytes.coerceAtMost(MAX_STACK_LIMIT_BYTES) else DEFAULT_STACK_LIMIT_BYTES
        if (options.evaluationTimeoutMillis > 0) quickJs.evaluationTimeoutMillis = options.evaluationTimeoutMillis
    } catch (
        @Suppress("TooGenericExceptionCaught") failure: Throwable,
    ) {
        quickJs.close()
        throw failure
    }
    return LibraryQuickJsEngine(quickJs)
}
