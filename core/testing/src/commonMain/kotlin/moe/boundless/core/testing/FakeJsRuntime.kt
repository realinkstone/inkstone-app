package moe.boundless.core.testing

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.js.JsRuntime
import moe.boundless.core.js.JsRuntimeFactory
import moe.boundless.core.js.JsRuntimeOptions

/**
 * A [JsRuntime] that runs no JavaScript: it records every script and answers with [respond]. For tests of code that
 * drives a runtime and reads its outbox; tests that need real script behaviour use the real engine on the JVM.
 */
public class FakeJsRuntime(
    private val respond: (script: String) -> Outcome<String?> = { Outcome.Success(null) },
) : JsRuntime {
    /** Every script passed to [evaluate], in order. */
    public val evaluated: MutableList<String> = mutableListOf()

    public var isClosed: Boolean = false
        private set

    /** What [canInterrupt] answers, so a test can play JavaScriptCore. */
    override var canInterrupt: Boolean = true

    override suspend fun evaluate(
        script: String,
        sourceName: String,
    ): Outcome<String?> {
        if (isClosed) return Outcome.Failure(AppError.Source("The JavaScript runtime is closed."))
        evaluated += script
        return respond(script)
    }

    override suspend fun close() {
        isClosed = true
    }
}

/** Hands out [FakeJsRuntime]s and keeps them so a test can inspect what each one was asked to do. */
public class FakeJsRuntimeFactory(
    private val newRuntime: () -> FakeJsRuntime = { FakeJsRuntime() },
) : JsRuntimeFactory {
    public val created: MutableList<FakeJsRuntime> = mutableListOf()

    /** When set, [create] fails with it instead of making a runtime. */
    public var failure: AppError? = null

    override suspend fun create(options: JsRuntimeOptions): Outcome<JsRuntime> {
        failure?.let { return Outcome.Failure(it) }
        return Outcome.Success(newRuntime().also { created += it })
    }
}
