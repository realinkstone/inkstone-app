package moe.boundless.data.sources.engine.host

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.WebUrl
import moe.boundless.data.sources.engine.AddressAccess
import moe.boundless.data.sources.engine.HostChannels
import moe.boundless.data.sources.engine.HostContext
import moe.boundless.data.sources.engine.HostErrorKind
import moe.boundless.data.sources.engine.HostReply
import moe.boundless.data.sources.engine.Waits
import moe.boundless.data.sources.engine.checkAddress
import moe.boundless.data.sources.engine.hostNotAllowedMessage
import moe.boundless.data.sources.engine.textOrNull
import moe.boundless.data.sources.http.MAX_THROTTLE_RETRIES
import moe.boundless.data.sources.http.RequestTrace
import moe.boundless.data.sources.http.SourceRequest
import moe.boundless.data.sources.http.SourceResponse
import moe.boundless.data.sources.http.isThrottle
import kotlin.time.TimeSource

/**
 * `App.createRequestManager().schedule(request)`. The address goes through [checkAddress] and nothing else parses or
 * splits a host, so a refused, non http or removed source address never reaches the rate lane or the client. Then the
 * request is paced on the source's lane, sent, and a throttle reply is waited out and retried before the source sees it.
 */
internal class RequestHandler : GuardedHandler() {
    override val channel: String = HostChannels.REQUEST

    override suspend fun answer(
        payload: JsonObject,
        context: HostContext,
    ): HostReply {
        val request = payload["request"] as? JsonObject
        val address = request?.textOrNull("url") ?: return HostReply.Reject(HostErrorKind.Source, "The request needs a url.")
        val allowed =
            when (val access = context.services.hostPolicy.checkAddress(context.sourceId, address)) {
                is AddressAccess.Allowed -> {
                    access.url
                }

                AddressAccess.NotHttp -> {
                    return HostReply.Reject(HostErrorKind.Blocked, ONLY_HTTP_MESSAGE)
                }

                is AddressAccess.NotAllowed -> {
                    return HostReply.Reject(HostErrorKind.Blocked, hostNotAllowedMessage(access.url.host))
                }

                is AddressAccess.NotInstalled -> {
                    return HostReply.Reject(HostErrorKind.NotFound, "${context.sourceName} is no longer available.")
                }
            }
        val method = request.textOrNull("method")?.takeIf { it.isNotEmpty() }?.uppercase() ?: "GET"
        if (method !in ALLOWED_METHODS) return HostReply.Reject(HostErrorKind.Source, "The method \"${method.take(20)}\" is not supported.")
        val headers = request.textMapOrEmpty("headers")
        // Recorded before the send and whatever the status, as the Flutter app did.
        context.knownHeaders.record(allowed.origin, headers)
        val sent =
            SourceRequest(
                method = method,
                url = address,
                headers = headers,
                body = request["body"]?.let(::bodyText),
            )
        return when (val outcome = sendPaced(context, sent, allowed.origin)) {
            is Outcome.Success -> HostReply.Resolve(responseJson(outcome.value))
            is Outcome.Failure -> failureReply(outcome.error, allowed)
        }
    }

    /**
     * Sends through the source's lane: paced to its `rateLimit`, and on a throttle reply paused (the origin for every source) then retried. After
     * [MAX_THROTTLE_RETRIES] retries the throttle reply itself is handed over, so a site that keeps refusing costs four
     * sends and four strikes, as in the Flutter app.
     */
    private suspend fun sendPaced(
        context: HostContext,
        request: SourceRequest,
        origin: String,
    ): Outcome<SourceResponse> {
        val lanes = context.services.rateLanes
        val lane = lanes.forSource(context.sourceId)
        var retries = 0
        while (true) {
            val waited = TimeSource.Monotonic.markNow()
            lane.acquire(origin)
            val laneMillis = waited.elapsedNow().inWholeMilliseconds
            val trace = RequestTrace()
            request.trace = trace
            val outcome = context.services.http.send(request)
            val response = (outcome as? Outcome.Success)?.value
            val throttled = response != null && isThrottle(response.status, response.headers)
            context.ledger.add(
                Waits(
                    requests = 1,
                    throttled = if (throttled) 1 else 0,
                    networkMillis = trace.networkMillis,
                    laneMillis = laneMillis,
                    gateMillis = trace.gateMillis,
                    checkMillis = trace.checkMillis,
                ),
            )
            if (response == null) return outcome
            if (!throttled) {
                lane.recovered()
                return outcome
            }
            // The site pushed back at every source, not at this one: the others on the origin wait too.
            lanes.backOffOrigin(origin, lane.backOff(response.headers["retry-after"]))
            if (retries >= MAX_THROTTLE_RETRIES) return outcome
            retries++
        }
    }

    /**
     * A string body goes as it is and any other value as its JSON text, which is what the prelude already made of it. A
     * JSON null is no body.
     */
    private fun bodyText(body: JsonElement): String? =
        when {
            body is JsonNull -> null
            body is JsonPrimitive && body.isString -> body.content
            else -> body.toString()
        }

    private fun responseJson(response: SourceResponse): JsonObject =
        JsonObject(
            mapOf(
                "status" to JsonPrimitive(response.status),
                "headers" to JsonObject(response.headers.mapValues { JsonPrimitive(it.value) }),
                "data" to JsonPrimitive(response.body),
            ),
        )

    /**
     * A security check that stands in the way is a `challenge` rejection, and its origin is the one [checkAddress] allowed,
     * never text the client or the script supplied. Every other failure, a site that could not be reached included, is
     * the source's to report.
     */
    private fun failureReply(
        error: AppError,
        allowed: WebUrl,
    ): HostReply =
        when (error) {
            is AppError.Challenge -> HostReply.Reject(HostErrorKind.Challenge, error.message, allowed.origin)
            else -> HostReply.Reject(HostErrorKind.Source, error.message)
        }

    private companion object {
        val ALLOWED_METHODS = setOf("GET", "POST", "PUT", "PATCH", "DELETE", "HEAD", "OPTIONS")
        const val ONLY_HTTP_MESSAGE = "Only http and https addresses can be requested."
    }
}
