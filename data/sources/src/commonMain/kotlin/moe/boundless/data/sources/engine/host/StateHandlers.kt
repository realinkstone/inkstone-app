package moe.boundless.data.sources.engine.host

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import moe.boundless.core.common.Outcome
import moe.boundless.data.sources.engine.HostChannels
import moe.boundless.data.sources.engine.HostContext
import moe.boundless.data.sources.engine.HostErrorKind
import moe.boundless.data.sources.engine.HostReply
import moe.boundless.data.sources.engine.textOrNull

/**
 * `createSourceStateManager().store(key, value)`. Resolves `undefined`, or rejects `source` with the store's own message
 * when it refuses or when the source's whole state would pass the cap. A refusal writes nothing. A missing value is a
 * stored null, as `JSON.stringify` leaves `undefined` out of the message.
 */
internal class StateStoreHandler : GuardedHandler() {
    override val channel: String = HostChannels.STATE_STORE

    override suspend fun answer(
        payload: JsonObject,
        context: HostContext,
    ): HostReply {
        val key = payload.textOrNull("key") ?: return HostReply.Reject(HostErrorKind.Source, "A state key must be text.")
        return when (val stored = context.services.stateStore.store(context.sourceId, key, payload["value"] ?: JsonNull)) {
            is Outcome.Success -> HostReply.Resolve(null)
            is Outcome.Failure -> HostReply.Reject(HostErrorKind.Source, stored.error.message)
        }
    }
}

/**
 * `createSourceStateManager().retrieve(key)`. Resolves the stored value, or `undefined` for a key never stored, a stored
 * null, a key that is not text, or a secret that cannot be read. Never rejects.
 */
internal class StateRetrieveHandler : GuardedHandler() {
    override val channel: String = HostChannels.STATE_RETRIEVE

    override suspend fun answer(
        payload: JsonObject,
        context: HostContext,
    ): HostReply {
        val key = payload.textOrNull("key") ?: return HostReply.Resolve(null)
        val value = context.services.stateStore.retrieve(context.sourceId, key)
        return HostReply.Resolve(value.takeUnless { it is JsonNull })
    }

    override fun failed(): HostReply = HostReply.Resolve(null)
}
