package moe.boundless.core.network

import moe.boundless.core.common.Outcome

/** A request the caller fully describes, down to every header. Nothing is added except what the engine needs. */
public data class TransportRequest(
    /** Upper case verb: GET, POST, PUT, PATCH, DELETE, HEAD. */
    val method: String,
    val url: String,
    /** Sent as given. No `User-Agent` is added: the caller always names one. */
    val headers: Map<String, String> = emptyMap(),
    /** Sent as UTF-8 text. Null sends no body. */
    val body: String? = null,
    /** Sent as is, for an image. Used instead of [body] when set. */
    val bodyBytes: ByteArray? = null,
    /** Longest the whole exchange may take. */
    val timeoutMillis: Long = DEFAULT_TIMEOUT_MILLIS,
    /**
     * True when sending it twice does no harm: a read, or a write that sets a value where it would not add one. A GET or a HEAD
     * always is. Such a request is sent once more when the platform reports the connection lost under it.
     */
    val repeatable: Boolean = false,
    /** Most body bytes read, after decompression, or null for no cap. Past it the exchange fails with a network error. */
    val maxBodyBytes: Long? = null,
) {
    public companion object {
        public const val DEFAULT_TIMEOUT_MILLIS: Long = 45_000
    }
}

/** A finished exchange with the body still as bytes, because only the caller knows if it is text or an image. */
public class TransportResponse(
    public val status: Int,
    /** Header names in lower case. A header sent more than once is joined with a comma and a space. */
    public val headers: Map<String, String>,
    public val body: ByteArray,
)

/**
 * The lower HTTP seam under the source engine: any method, any headers, a body, and the answer as bytes. A status
 * other than success is still a response. Only failing to get one (offline, DNS, TLS, timeout) is a failure, as
 * [moe.boundless.core.common.AppError.Network].
 *
 * The implementation decompresses and is **stateless on the wire**: it keeps no cookies and no HTTP cache of its own,
 * on any platform, because the source engine builds the `Cookie` header from a saved session and runs its own 90 second
 * response cache. A `Set-Cookie` reply is never stored or replayed, and a repeated GET always reaches the network. It
 * has its own client configuration, so it does not share the app's other client or, on Apple, its session and pool; the
 * OkHttp targets may share one connection pool. It follows redirects, as the Flutter client did. The hops are not
 * checked against a source's host allowlist, but a hop from a public address into a local one is refused.
 */
public interface HttpTransport {
    public suspend fun execute(request: TransportRequest): Outcome<TransportResponse>

    /**
     * Drops this transport's pooled connections so the next request uses the network settings now in force, such as a
     * changed DNS setting. Requests already in flight finish on the old connections.
     */
    public fun recycleConnections()
}
