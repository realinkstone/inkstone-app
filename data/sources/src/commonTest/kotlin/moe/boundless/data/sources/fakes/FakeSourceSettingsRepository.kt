package moe.boundless.data.sources.fakes

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.data.sources.state.SourceSettingsRepository

/** An in-memory [SourceSettingsRepository]. */
internal class FakeSourceSettingsRepository : SourceSettingsRepository {
    private val values = MutableStateFlow<Map<String, Map<String, String>>>(emptyMap())

    /** When set, every write and every clear fails with it and changes nothing, as a refusing keystore would for a secure value. */
    var failure: AppError? = null

    override fun observe(sourceId: String): Flow<Map<String, String>> = values.map { it[sourceId].orEmpty() }

    override suspend fun all(sourceId: String): Map<String, String> = values.value[sourceId].orEmpty()

    override suspend fun get(
        sourceId: String,
        key: String,
    ): String? = values.value[sourceId]?.get(key)

    override suspend fun set(
        sourceId: String,
        key: String,
        value: String,
    ): Outcome<Unit> {
        failure?.let { return Outcome.Failure(it) }
        values.value = values.value + (sourceId to (values.value[sourceId].orEmpty() + (key to value)))
        return Outcome.Success(Unit)
    }

    override suspend fun clear(sourceId: String): Outcome<Unit> {
        failure?.let { return Outcome.Failure(it) }
        values.value = values.value - sourceId
        return Outcome.Success(Unit)
    }
}
