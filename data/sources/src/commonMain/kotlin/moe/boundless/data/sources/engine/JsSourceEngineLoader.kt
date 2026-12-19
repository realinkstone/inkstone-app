package moe.boundless.data.sources.engine

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.Outcome
import moe.boundless.core.js.JsRuntimeFactory
import kotlin.time.Clock

/**
 * Starts [JsSourceEngine]s: a fresh runtime, the prelude, both libraries and the source, then the check that its `Source`
 * class has the four required methods. A load that fails closes its runtime, so nothing is left behind. Shared by every
 * engine, so [handlers] and [services] are the app's, not the source's.
 */
internal class JsSourceEngineLoader(
    private val runtimes: JsRuntimeFactory,
    private val services: HostServices,
    private val handlers: List<HostChannelHandler>,
    private val dispatchers: DispatcherProvider,
    private val clock: Clock,
    private val console: ConsoleSink,
) : SourceEngineLoader {
    override suspend fun load(spec: SourceEngineSpec): Outcome<SourceEngine> {
        val runtime =
            when (val created = runtimes.create()) {
                is Outcome.Failure -> return Outcome.Failure(failedToStart(spec, created.error.message))
                is Outcome.Success -> created.value
            }
        val engine = JsSourceEngine(spec.sourceId, spec.sourceName, runtime, services, handlers, dispatchers, clock, console)
        try {
            return when (val started = engine.start(spec)) {
                is Outcome.Success -> {
                    Outcome.Success(engine)
                }

                is Outcome.Failure -> {
                    engine.abandon()
                    started
                }
            }
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) { engine.abandon() }
            throw cancelled
        }
    }

    /** The runtime never started, so there is no engine to ask: the same log line and message as any other failed load. */
    private fun failedToStart(
        spec: SourceEngineSpec,
        detail: String,
    ) = EngineErrors(spec.sourceId, spec.sourceName, services.hostPolicy, services.errorLog).loadFailed(detail)
}
