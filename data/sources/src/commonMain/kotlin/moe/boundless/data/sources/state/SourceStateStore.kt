package moe.boundless.data.sources.state

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.data.sources.SourceLimits

/**
 * Backs `App.createSourceStateManager()`: state a source keeps for itself, such as the session token a POST login
 * returned. Not the reader's settings. Values are JSON, so a source gets back what it stored. Keyed by source id and
 * key, kept until the source is removed.
 *
 * **Every value is a secret.** It is kept in the `SecretStore` (Keystore, Keychain), never in SQLite, because a source
 * decides what it stores and that is usually a token. A source's whole state is one JSON object under one secret key
 * (`SecretKeys.state`), so it can be capped and removed as one value. A write the platform store refuses is a failure
 * the script sees. A read that fails is logged and answers as if the key were absent.
 *
 * **State is capped** at [SourceLimits.MAX_STATE_BYTES] for all of a source's keys together, measured by
 * [stateSizeBytes]. A write that would pass it fails with [stateTooLarge] and changes nothing, whatever the other keys
 * hold. A write replacing a key is measured by the result, so a smaller value always fits where the old one did. A write
 * whose current state cannot be read fails with `Storage` instead of overwriting what it could not see.
 */
internal interface SourceStateStore {
    /** Fails with `Storage` when the platform store refuses and with [stateTooLarge] over the cap. Nothing is written then. */
    suspend fun store(
        sourceId: String,
        key: String,
        value: JsonElement,
    ): Outcome<Unit>

    /** The stored value, or null for a key never stored, one whose stored text is no longer valid JSON, or an unreadable secret. */
    suspend fun retrieve(
        sourceId: String,
        key: String,
    ): JsonElement?

    /**
     * Drops every key the source stored, when the source is uninstalled. Fails with `Storage` when the platform store
     * refuses; the keys may then still be there, so the uninstall must fail too, or a reinstall under the same id would
     * read an old token. Succeeds when the source stored nothing.
     */
    suspend fun clearFor(sourceId: String): Outcome<Unit>
}

/**
 * What the state cap is measured in: the UTF-8 bytes of a source's whole state written as one JSON object, which is
 * what the real store keeps under one secret key. The fake measures the same way, so the contract holds for both.
 */
internal fun stateSizeBytes(entries: Map<String, JsonElement>): Int = JsonObject(entries).toString().encodeToByteArray().size

/** The refusal for a write over [SourceLimits.MAX_STATE_BYTES]. The handler passes its message to the script. */
internal fun stateTooLarge(): AppError.InvalidInput =
    AppError.InvalidInput("A source can keep at most ${SourceLimits.MAX_STATE_BYTES / BYTES_PER_KB} KB of state.")

private const val BYTES_PER_KB = 1024
