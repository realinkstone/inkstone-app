package moe.boundless.data.sources.state

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.security.SecretStore
import moe.boundless.data.sources.SecretKeys
import moe.boundless.data.sources.SourceLimits

/**
 * [SourceStateStore] on the `SecretStore`. A source's whole state is one JSON object under `SecretKeys.state(id)`, so
 * the cap is a cap on one value and removing the state is removing one key. Nothing is written to SQLite.
 *
 * One lock covers every read-modify-write and every clear, so two writes of different keys cannot lose each other and a
 * clear cannot be undone by a write that read the state before it. Writes are rare and the platform store serialises
 * its own puts, so one lock for all sources costs nothing.
 */
internal class SecretSourceStateStore(
    private val secrets: SecretStore,
    private val errorLog: ErrorLog,
) : SourceStateStore {
    private val lock = Mutex()

    override suspend fun store(
        sourceId: String,
        key: String,
        value: JsonElement,
    ): Outcome<Unit> =
        lock.withLock {
            // A read the platform store refuses fails the write: writing on top of state we could not see would erase it.
            val current =
                when (val read = readState(sourceId)) {
                    is Outcome.Success -> read.value
                    is Outcome.Failure -> return@withLock read
                }
            val text = JsonObject(current + (key to value)).toString()
            // The same measure as stateSizeBytes: the UTF-8 length of the object that is written.
            if (text.encodeToByteArray().size > SourceLimits.MAX_STATE_BYTES) return@withLock Outcome.Failure(stateTooLarge())
            secrets.put(SecretKeys.state(sourceId), text)
        }

    override suspend fun retrieve(
        sourceId: String,
        key: String,
    ): JsonElement? =
        when (val read = readState(sourceId)) {
            is Outcome.Success -> {
                read.value[key]
            }

            is Outcome.Failure -> {
                errorLog.record("Could not read the state of \"$sourceId\": ${read.error.message}", LogLevel.Warning)
                null
            }
        }

    override suspend fun clearFor(sourceId: String): Outcome<Unit> = lock.withLock { secrets.remove(SecretKeys.state(sourceId)) }

    /** The stored object, empty when there is none or it is no longer a JSON object. Fails only when the store refuses. */
    private suspend fun readState(sourceId: String): Outcome<Map<String, JsonElement>> =
        when (val read = secrets.get(SecretKeys.state(sourceId))) {
            is Outcome.Failure -> read
            is Outcome.Success -> Outcome.Success(parse(sourceId, read.value))
        }

    private fun parse(
        sourceId: String,
        text: String?,
    ): Map<String, JsonElement> {
        if (text == null) return emptyMap()
        val parsed =
            try {
                Json.parseToJsonElement(text) as? JsonObject
            } catch (_: IllegalArgumentException) {
                null
            }
        if (parsed == null) errorLog.record("The saved state of \"$sourceId\" is not valid JSON and was ignored.", LogLevel.Warning)
        return parsed.orEmpty()
    }
}
