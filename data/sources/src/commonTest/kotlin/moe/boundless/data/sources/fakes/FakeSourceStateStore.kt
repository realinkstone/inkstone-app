package moe.boundless.data.sources.fakes

import kotlinx.serialization.json.JsonElement
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.data.sources.SourceLimits
import moe.boundless.data.sources.state.SourceStateStore
import moe.boundless.data.sources.state.stateSizeBytes
import moe.boundless.data.sources.state.stateTooLarge

/** An in-memory [SourceStateStore] that keeps each source's keys together, as the real one does, and enforces the same cap. */
internal class FakeSourceStateStore : SourceStateStore {
    private val states = mutableMapOf<String, Map<String, JsonElement>>()

    /** When set, every write and every clear fails with it and changes nothing, as a refusing keystore would. */
    var failure: AppError? = null

    override suspend fun store(
        sourceId: String,
        key: String,
        value: JsonElement,
    ): Outcome<Unit> {
        failure?.let { return Outcome.Failure(it) }
        val next = states[sourceId].orEmpty() + (key to value)
        if (stateSizeBytes(next) > SourceLimits.MAX_STATE_BYTES) return Outcome.Failure(stateTooLarge())
        states[sourceId] = next
        return Outcome.Success(Unit)
    }

    override suspend fun retrieve(
        sourceId: String,
        key: String,
    ): JsonElement? = states[sourceId]?.get(key)

    override suspend fun clearFor(sourceId: String): Outcome<Unit> {
        failure?.let { return Outcome.Failure(it) }
        states.remove(sourceId)
        return Outcome.Success(Unit)
    }
}
