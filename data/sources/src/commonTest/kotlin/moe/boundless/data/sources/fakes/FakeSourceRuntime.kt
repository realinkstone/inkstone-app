package moe.boundless.data.sources.fakes

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.data.sources.runtime.SourceClient
import moe.boundless.data.sources.runtime.SourceRuntime

/** A [SourceRuntime] that serves the clients a test registers and remembers which ids were invalidated. */
internal class FakeSourceRuntime : SourceRuntime {
    val clients = mutableMapOf<String, SourceClient>()
    val invalidated = mutableListOf<String>()

    override suspend fun clientFor(sourceId: String): Outcome<SourceClient> =
        clients[sourceId]?.let { Outcome.Success(it) } ?: Outcome.Failure(AppError.NotFound("$sourceId is not installed."))

    override fun isLoaded(sourceId: String): Boolean = sourceId in clients

    override suspend fun invalidate(sourceId: String) {
        invalidated += sourceId
    }
}
