package moe.boundless.data.sources.engine.declarative

import moe.boundless.core.common.Outcome
import moe.boundless.data.sources.engine.HostServices
import moe.boundless.data.sources.engine.SourceEngine
import moe.boundless.data.sources.engine.SourceEngineLoader
import moe.boundless.data.sources.engine.SourceEngineSpec

/** Starts a [DeclarativeSourceEngine] from the source file, which is JSON. A file that is not a valid spec fails the load with the reason. */
internal class DeclarativeEngineLoader(
    private val services: HostServices,
) : SourceEngineLoader {
    override suspend fun load(spec: SourceEngineSpec): Outcome<SourceEngine> =
        when (val parsed = DeclarativeSpec.parse(spec.sourceCode)) {
            is Outcome.Failure -> parsed
            is Outcome.Success -> Outcome.Success(DeclarativeSourceEngine(spec.sourceId, spec.sourceName, parsed.value, services))
        }
}

/**
 * Starts whichever engine a source file needs: a spec in the declarative format runs natively, anything else is a program for the
 * JavaScript engine. The file is told apart by what it says, so the catalog, the installer and the updates treat both the same.
 */
internal class DispatchingEngineLoader(
    private val scripts: SourceEngineLoader,
    private val declarative: SourceEngineLoader,
) : SourceEngineLoader {
    override suspend fun load(spec: SourceEngineSpec): Outcome<SourceEngine> =
        if (DeclarativeSpec.looksDeclarative(spec.sourceCode)) declarative.load(spec) else scripts.load(spec)
}
