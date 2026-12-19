package moe.boundless.core.testing

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.network.TransportRequest
import moe.boundless.core.network.TransportResponse

/**
 * An [HttpTransport] that never touches the network: it records requests and answers with [handler]. The default
 * answers 200 with an empty body.
 */
public class FakeHttpTransport(
    private val handler: suspend (TransportRequest) -> Outcome<TransportResponse> = { ok("") },
) : HttpTransport {
    public val requests: MutableList<TransportRequest> = mutableListOf()

    /** How many times [recycleConnections] was called. */
    public var recycles: Int = 0
        private set

    override suspend fun execute(request: TransportRequest): Outcome<TransportResponse> {
        requests += request
        return handler(request)
    }

    override fun recycleConnections() {
        recycles++
    }

    public companion object {
        /** A response with [body] as UTF-8 text. [headers] names are lower cased, as the contract promises. */
        public fun ok(
            body: String,
            status: Int = 200,
            headers: Map<String, String> = emptyMap(),
        ): Outcome<TransportResponse> = bytes(body.encodeToByteArray(), status, headers)

        public fun bytes(
            body: ByteArray,
            status: Int = 200,
            headers: Map<String, String> = emptyMap(),
        ): Outcome<TransportResponse> = Outcome.Success(TransportResponse(status, headers.mapKeys { it.key.lowercase() }, body))

        /** The request never produced a response: offline, DNS, TLS or a timeout. */
        public fun unreachable(message: String = "The request failed."): Outcome<TransportResponse> =
            Outcome.Failure(AppError.Network(message))
    }
}
