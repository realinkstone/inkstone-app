package moe.boundless.data.testing

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.data.sources.runtime.SourceClient
import moe.boundless.data.sources.runtime.SourceRuntime

/** A [SourceRuntime] that serves the clients a test registers and remembers which ids were asked for or invalidated. */
public class FakeSourceRuntime : SourceRuntime {
    /** The clients served, by source id. */
    public val clients: MutableMap<String, SourceClient> = mutableMapOf()

    /** A source whose load fails, with the error its client request returns. */
    public val loadFailures: MutableMap<String, AppError> = mutableMapOf()

    /** The ids asked for, in order. */
    public val requested: MutableList<String> = mutableListOf()

    /** The ids whose engine was dropped, in order. */
    public val invalidated: MutableList<String> = mutableListOf()

    override suspend fun clientFor(sourceId: String): Outcome<SourceClient> {
        requested += sourceId
        loadFailures[sourceId]?.let { return Outcome.Failure(it) }
        return clients[sourceId]?.let { Outcome.Success(it) } ?: Outcome.Failure(AppError.NotFound("$sourceId is not installed."))
    }

    override fun isLoaded(sourceId: String): Boolean = sourceId in clients

    override suspend fun invalidate(sourceId: String) {
        invalidated += sourceId
    }
}
