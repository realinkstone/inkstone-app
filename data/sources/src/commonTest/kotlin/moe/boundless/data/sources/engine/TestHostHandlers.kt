package moe.boundless.data.sources.engine

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.data.sources.http.SourceRequest

// Just enough of the real handlers (the engine-host task builds those) for the engine's own tests to have a script ask
// for a request or keep some state. They apply the table of the design document, "Host allowlist", through checkAddress.

/** `schedule`: checks the address, sends through the fake client, and answers with `{status, headers, data}`. */
internal class TestRequestHandler : HostChannelHandler {
    override val channel: String = HostChannels.REQUEST

    override suspend fun handle(
        payload: JsonObject,
        context: HostContext,
    ): HostReply {
        val request = payload["request"] as? JsonObject ?: return HostReply.Reject(HostErrorKind.Source, "The request needs a url.")
        val access = context.services.hostPolicy.checkAddress(context.sourceId, request.textOrNull("url"))
        val origin =
            when (access) {
                is AddressAccess.Allowed -> {
                    access.url.origin
                }

                AddressAccess.NotHttp -> {
                    return HostReply.Reject(HostErrorKind.Blocked, "Only http and https addresses can be requested.")
                }

                is AddressAccess.NotAllowed -> {
                    return HostReply.Reject(HostErrorKind.Blocked, hostNotAllowedMessage(access.url.host))
                }

                is AddressAccess.NotInstalled -> {
                    return HostReply.Reject(HostErrorKind.NotFound, "${context.sourceName} is no longer available.")
                }
            }
        val headers = (request["headers"] as? JsonObject).orEmpty().mapValues { (it.value as JsonPrimitive).content }
        context.knownHeaders.record(origin, headers)
        val sent =
            SourceRequest(
                method = request.textOrNull("method") ?: "GET",
                url = request.textOrNull("url").orEmpty(),
                headers = headers,
                body = request.textOrNull("body"),
            )
        return when (val result = context.services.http.send(sent)) {
            is Outcome.Success -> {
                HostReply.Resolve(
                    JsonObject(
                        mapOf(
                            "status" to JsonPrimitive(result.value.status),
                            "headers" to JsonObject(result.value.headers.mapValues { JsonPrimitive(it.value) }),
                            "data" to JsonPrimitive(result.value.body),
                        ),
                    ),
                )
            }

            is Outcome.Failure -> {
                when (val error = result.error) {
                    is AppError.Challenge -> HostReply.Reject(HostErrorKind.Challenge, error.message, origin)
                    else -> HostReply.Reject(HostErrorKind.Source, error.message)
                }
            }
        }
    }
}

/** `state.store(key, value)` into the fake state store, rejecting `source` with the store's message when it refuses. */
internal class TestStateStoreHandler : HostChannelHandler {
    override val channel: String = HostChannels.STATE_STORE

    override suspend fun handle(
        payload: JsonObject,
        context: HostContext,
    ): HostReply {
        val key = payload.textOrNull("key") ?: return HostReply.Reject(HostErrorKind.Source, "A state key must be text.")
        return when (val result = context.services.stateStore.store(context.sourceId, key, payload["value"] ?: JsonNull)) {
            is Outcome.Success -> HostReply.Resolve(null)
            is Outcome.Failure -> HostReply.Reject(HostErrorKind.Source, result.error.message)
        }
    }
}

/** `state.retrieve(key)` from the fake state store. */
internal class TestStateRetrieveHandler : HostChannelHandler {
    override val channel: String = HostChannels.STATE_RETRIEVE

    override suspend fun handle(
        payload: JsonObject,
        context: HostContext,
    ): HostReply {
        val key = payload.textOrNull("key") ?: return HostReply.Resolve(null)
        return HostReply.Resolve(context.services.stateStore.retrieve(context.sourceId, key))
    }
}

internal fun testHandlers(): List<HostChannelHandler> = listOf(TestRequestHandler(), TestStateStoreHandler(), TestStateRetrieveHandler())
