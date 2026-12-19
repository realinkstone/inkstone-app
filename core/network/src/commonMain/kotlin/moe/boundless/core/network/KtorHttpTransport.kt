package moe.boundless.core.network

import io.ktor.client.HttpClient
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.timeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpMethod
import io.ktor.http.IllegalHeaderNameException
import io.ktor.http.IllegalHeaderValueException
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.Buffer
import kotlinx.io.readByteArray
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** How long a replaced client lives on, so the requests already on it finish before its connections are closed. */
internal val RETIRED_CLIENT_GRACE: Duration = 30.seconds

private const val TIMED_OUT = "The request timed out."
private const val UNKNOWN_FAILURE = "The request failed."
private const val TOO_MANY_REDIRECTS = "The site redirected the request too many times."
private const val REDIRECT_TO_LOCAL = "The site redirected to an address on this device or its network, which is not followed."
private const val BAD_HEADER = "A request header is not valid."
private const val READ_CHUNK = 16 * 1024
private const val TOO_LARGE = "The response is too large."
private const val BODY_NOT_ALLOWED = "A GET or HEAD request cannot carry a body."

/** The only headers that follow a request to another site: a source's own token or signed header must not. Lower case. */
private val crossSiteHeaders = setOf("accept", "accept-language", "accept-encoding", "user-agent")

/** Headers that describe a body the request no longer has. Lower case. */
private val bodyHeaders = setOf("content-type", "content-length")

/**
 * [HttpTransport] on Ktor. [createClient] builds the stateless client (see [createPlatformTransportClient]); the transport
 * owns it and swaps it for a fresh one in [recycleConnections]. Its client is its own, never the app's shared one, and it
 * adds no cookie, no cache and no `User-Agent`. The only headers that appear beside the caller's are the ones the stack
 * always writes: Ktor's accept-anything `Accept` when none is named, and the engine's own `Host`, `Connection` and transfer headers.
 *
 * Redirects are followed here, not by the client: the rules of the Flutter client (GET and HEAD follow any redirect, a POST
 * follows a 303 as a GET, at most 5), without checking a hop against a source's host allowlist, which is a known gap kept
 * on purpose. On a hop to another site only Accept, Accept-Language, Accept-Encoding and User-Agent are kept, so a saved
 * session or a source's token header does not leak to a host the source never named.
 */
internal class KtorHttpTransport(
    private val createClient: () -> HttpClient,
    private val scope: CoroutineScope,
    private val retiredClientGrace: Duration = RETIRED_CLIENT_GRACE,
    private val connectionLost: (Throwable) -> Boolean = ::connectionWasLost,
) : HttpTransport {
    private val client = MutableStateFlow(createClient())

    override suspend fun execute(request: TransportRequest): Outcome<TransportResponse> =
        try {
            withTimeoutOrNull(request.timeoutMillis) { exchangeAgainIfLost(request) }
                ?: Outcome.Failure(AppError.Network(TIMED_OUT))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            Outcome.Failure(AppError.Network(describe(failure)))
        }

    /**
     * One exchange, and a second when the first lost its connection and the request may be sent twice. A kept connection that died
     * while the app slept fails the first request sent on it, which showed as an error for a page or a sync that a second try
     * loads. Both tries share the request's one time allowance.
     */
    private suspend fun exchangeAgainIfLost(request: TransportRequest): Outcome<TransportResponse> =
        try {
            exchange(client.value, request)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            if (!request.maySendTwice || !connectionLost(failure)) throw failure
            exchange(client.value, request)
        }

    /** Swaps in a fresh client now and closes the retired one after the grace period. */
    override fun recycleConnections() {
        val fresh = createClient()
        val retired = client.getAndUpdate { fresh }
        scope.launch {
            delay(retiredClientGrace)
            retired.close()
        }
    }

    private suspend fun exchange(
        client: HttpClient,
        request: TransportRequest,
    ): Outcome<TransportResponse> {
        var method = request.method
        var url = request.url
        var headers = request.headers
        var body = request.body
        var bytes = request.bodyBytes
        // Ktor and every platform engine drop a body on these, which would send a different request than the source asked for.
        if ((body != null || bytes != null) &&
            (method == "GET" || method == "HEAD")
        ) {
            return Outcome.Failure(AppError.Network(BODY_NOT_ALLOWED))
        }
        var redirects = 0
        while (true) {
            val response = client.request(encodeRequestUrl(url)) { applyRequest(method, headers, body, bytes, request.timeoutMillis) }
            val step =
                nextRedirect(method, response.status.value, response.headers["Location"], url)
                    ?: return response.toTransportResponse(request.maxBodyBytes)?.let { Outcome.Success(it) }
                        ?: Outcome.Failure(AppError.Network(TOO_LARGE))
            if (redirects == MAX_REDIRECTS) return Outcome.Failure(AppError.Network(TOO_MANY_REDIRECTS))
            if (isLocalAddress(step.url) && !isLocalAddress(url)) return Outcome.Failure(AppError.Network(REDIRECT_TO_LOCAL))
            redirects += 1
            headers = headersForHop(headers, from = url, to = step)
            if (step.dropBody) {
                body = null
                bytes = null
            }
            method = step.method
            url = step.url
        }
    }

    private fun headersForHop(
        headers: Map<String, String>,
        from: String,
        to: RedirectStep,
    ): Map<String, String> {
        val crossSite = isOtherSite(from, to.url)
        if (!crossSite && !to.dropBody) return headers
        return headers.filterKeys {
            val name = it.lowercase()
            !(crossSite && name !in crossSiteHeaders) && !(to.dropBody && name in bodyHeaders)
        }
    }

    private fun describe(failure: Exception): String =
        when (failure) {
            is HttpRequestTimeoutException, is ConnectTimeoutException, is SocketTimeoutException -> TIMED_OUT

            // These carry the offending header text, which can be a token.
            is IllegalHeaderNameException, is IllegalHeaderValueException -> BAD_HEADER

            else -> readableFailure(failure.message) ?: UNKNOWN_FAILURE
        }
}

/** A GET or a HEAD changes nothing, and the caller vouches for a request it marks. */
private val TransportRequest.maySendTwice: Boolean get() = repeatable || method == "GET" || method == "HEAD"

private val nsErrorSentence = Regex("""Code=-?\d+ "([^"]+)"""")

/**
 * What a platform said went wrong, as a sentence a reader can use, or null when it said nothing. Apple's engine reports its `NSError`
 * whole (`Exception in http request: Error Domain=NSURLErrorDomain Code=-1009 "The Internet connection appears to be offline."
 * UserInfo={...}`), and that went to the error screens and the error log as it was. Only the sentence inside it is kept.
 */
internal fun readableFailure(message: String?): String? {
    val text = message?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    if ("Error Domain=" !in text) return text
    val sentence = nsErrorSentence.find(text)?.groupValues?.get(1)
    return sentence?.takeIf { it.isNotBlank() } ?: text.substringBefore(" UserInfo=")
}

private fun HttpRequestBuilder.applyRequest(
    verb: String,
    given: Map<String, String>,
    text: String?,
    bytes: ByteArray?,
    timeoutMillis: Long,
) {
    method = HttpMethod.parse(verb)
    given.forEach { (name, value) -> headers.append(name, value) }
    if (bytes != null) {
        setBody(bytes)
    } else if (text != null) {
        setBody(text)
    }
    timeout {
        requestTimeoutMillis = timeoutMillis
        connectTimeoutMillis = timeoutMillis
        socketTimeoutMillis = timeoutMillis
    }
}

/** The answer, or null when the body is longer than [limit] bytes. The read stops one byte past the limit. */
private suspend fun HttpResponse.toTransportResponse(limit: Long?): TransportResponse? {
    val joined = LinkedHashMap<String, String>()
    for ((name, values) in headers.entries()) {
        val key = name.lowercase()
        val line = values.joinToString(", ")
        joined[key] = joined[key]?.let { "$it, $line" } ?: line
    }
    if (limit == null) return TransportResponse(status.value, joined, bodyAsBytes())
    if ((this.headers["Content-Length"]?.toLongOrNull() ?: 0L) > limit) return null
    val channel = bodyAsChannel()
    val out = Buffer()
    val chunk = ByteArray(READ_CHUNK)
    while (true) {
        val read = channel.readAvailable(chunk, 0, chunk.size)
        if (read < 0) break
        out.write(chunk, 0, read)
        if (out.size > limit) return null
    }
    return TransportResponse(status.value, joined, out.readByteArray())
}
