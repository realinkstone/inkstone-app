package moe.boundless.data.servers

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.timeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpMethod
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.Buffer
import kotlinx.io.readByteArray
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.network.TransportRequest
import moe.boundless.core.network.TransportResponse

/** The certificate a server presented when it could not be validated: what the reader is asked to trust. */
public data class PresentedCertificate(
    /** The SHA-256 of the leaf certificate, lower case hex. */
    val sha256: String,
    /** Who it was issued to, as the platform reads it. */
    val subject: String,
)

/** How a client checks the server's certificate. */
internal sealed interface TlsMode {
    /** The platform's own validation. Plain http needs none. */
    data object System : TlsMode

    /** The platform's validation, and the one leaf with this SHA-256 (lower case hex) accepted besides. */
    data class Pinned(
        val sha256: String,
    ) : TlsMode

    /**
     * Accepts any certificate and reports its leaf. Only for the test connection's probe, which sends no login, so nothing
     * secret reaches a server that was not validated.
     */
    class Capture(
        val onCertificate: (PresentedCertificate) -> Unit,
    ) : TlsMode
}

/** The stateless client for one server: no cookies, no cache, no redirect of its own, and [mode] for its certificate. Per platform. */
internal expect fun createServerClient(mode: TlsMode): HttpClient

/** True when [failure] is the platform refusing the server's certificate. Per platform. */
internal expect fun isCertificateFailure(failure: Throwable): Boolean

internal const val CERTIFICATE_NOT_TRUSTED = "The server's certificate is not trusted."
internal const val CERTIFICATE_CHANGED = "The server's certificate is not the one you trusted. It may have been renewed."
internal const val RESPONSE_TOO_LARGE = "The response is too large."
private const val TIMED_OUT = "The server did not answer in time."
private const val UNKNOWN_FAILURE = "The request to your server failed."
private const val TOO_MANY_REDIRECTS = "The server redirected the request too many times."
private const val BODY_NOT_ALLOWED = "A GET or HEAD request cannot carry a body."
private const val READ_CHUNK = 16 * 1024
private const val MAX_REDIRECTS = 5
private val followsWithSameVerb = setOf(307, 308)
private val redirectStatuses = setOf(301, 302, 303, 307, 308)

/** What every platform's server client shares: no failure on a status, no redirect of its own, timeouts per request. */
internal fun HttpClientConfig<*>.configureServerClient() {
    expectSuccess = false
    followRedirects = false
    install(HttpTimeout)
}

/**
 * [HttpTransport] to one server. It follows a redirect only inside the server's own origin: a hop to another scheme, host or port
 * ends the request with a sentence that names where the server wanted to go (an http address that redirects to https says to use
 * the https address), so the login never follows the request anywhere else. Plain http is allowed here and only here. The response
 * is cut at the request's [TransportRequest.maxBodyBytes] and timeouts are the request's own.
 */
internal class ServerTransport(
    private val client: HttpClient,
    private val pinned: Boolean = false,
) : HttpTransport {
    override suspend fun execute(request: TransportRequest): Outcome<TransportResponse> =
        try {
            withTimeoutOrNull(request.timeoutMillis) { exchange(request) } ?: Outcome.Failure(AppError.Network(TIMED_OUT))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            Outcome.Failure(AppError.Network(describe(failure)))
        }

    override fun recycleConnections() = Unit

    private suspend fun exchange(request: TransportRequest): Outcome<TransportResponse> {
        var method = request.method
        var url = request.url
        var body = request.body
        var bytes = request.bodyBytes
        if ((body != null || bytes != null) && (method == "GET" || method == "HEAD")) {
            return Outcome.Failure(AppError.Network(BODY_NOT_ALLOWED))
        }
        var redirects = 0
        while (true) {
            val response = client.request(url) { apply(method, request.headers, body, bytes, request.timeoutMillis) }
            val status = response.status.value
            val location = response.headers["Location"]
            val next = if (status in redirectStatuses && !location.isNullOrBlank()) resolve(url, location.trim()) else null
            val readsOnly = method == "GET" || method == "HEAD"
            if (next == null || !(readsOnly || status in followsWithSameVerb)) {
                val body = response.toTransport(request.maxBodyBytes)
                return if (body != null) Outcome.Success(body) else Outcome.Failure(AppError.Network(RESPONSE_TOO_LARGE))
            }
            if (!ServerAddress.sameOrigin(url, next)) return Outcome.Failure(AppError.Network(redirectAdvice(url, next)))
            if (redirects == MAX_REDIRECTS) return Outcome.Failure(AppError.Network(TOO_MANY_REDIRECTS))
            redirects += 1
            if (status == 303 || (!readsOnly && status !in followsWithSameVerb)) {
                method = "GET"
                body = null
                bytes = null
            }
            url = next
        }
    }

    private fun describe(failure: Exception): String =
        when {
            isCertificateFailure(failure) -> if (pinned) CERTIFICATE_CHANGED else CERTIFICATE_NOT_TRUSTED
            failure is HttpRequestTimeoutException || failure is ConnectTimeoutException || failure is SocketTimeoutException -> TIMED_OUT
            else -> readableFailure(failure.message) ?: UNKNOWN_FAILURE
        }

    private fun HttpRequestBuilder.apply(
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
}

/** The sentence for a server that sends the reader elsewhere. */
internal fun redirectAdvice(
    from: String,
    to: String,
): String {
    val target = ServerAddress.originOf(to) ?: return "The server redirected to another address. Check the address you entered."
    val source = ServerAddress.originOf(from)
    val upgrade = source != null && source.startsWith("http://") && target.startsWith("https://") && hostOf(source) == hostOf(target)
    return if (upgrade) {
        "The server wants a secure connection. Use $target as the address."
    } else {
        "The server redirects to $target. Use that address instead."
    }
}

private fun hostOf(origin: String): String = origin.substringAfter("://").substringBefore(':')

private val schemeStart = Regex("^[A-Za-z][A-Za-z0-9+.-]*:")

/** The absolute address a `Location` names relative to [base], or null for anything but http and https. */
internal fun resolve(
    base: String,
    location: String,
): String? {
    val scheme =
        schemeStart
            .find(location)
            ?.value
            ?.dropLast(1)
            ?.lowercase()
    if (scheme != null) return location.takeIf { scheme == "http" || scheme == "https" }
    val schemeEnd = base.indexOf("://")
    if (schemeEnd < 0) return null
    val authorityEnd = base.indexOfAny(charArrayOf('/', '?', '#'), schemeEnd + 3).let { if (it < 0) base.length else it }
    val origin = base.substring(0, authorityEnd)
    return when {
        location.startsWith("//") -> {
            base.substring(0, schemeEnd) + ":" + location
        }

        location.startsWith("/") -> {
            origin + location
        }

        else -> {
            val path = base.substring(authorityEnd).substringBefore('?').substringBefore('#')
            origin + path.substringBeforeLast('/', "") + "/" + location
        }
    }
}

private val nsErrorSentence = Regex("""Code=-?\d+ "([^"]+)"""")

/** A platform failure as a sentence: Apple's engine reports its whole `NSError`, of which only the sentence is kept. */
internal fun readableFailure(message: String?): String? {
    val text = message?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    if ("Error Domain=" !in text) return text
    return nsErrorSentence
        .find(text)
        ?.groupValues
        ?.get(1)
        ?.takeIf { it.isNotBlank() } ?: text.substringBefore(" UserInfo=")
}

/** The answer, or null when the body is longer than [limit] bytes. The read stops one byte past the limit. */
private suspend fun HttpResponse.toTransport(limit: Long?): TransportResponse? {
    val joined = LinkedHashMap<String, String>()
    for ((name, values) in headers.entries()) {
        val key = name.lowercase()
        val line = values.joinToString(", ")
        joined[key] = joined[key]?.let { "$it, $line" } ?: line
    }
    if (limit == null) return TransportResponse(status.value, joined, bodyAsBytes())
    if ((headers["Content-Length"]?.toLongOrNull() ?: 0L) > limit) return null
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

/**
 * The transports of the saved servers, one client per server and certificate, kept for reuse so connections are. A changed pin gets
 * a new client. Tests pass [make] to run on a mock engine.
 */
internal class ServerTransports(
    private val make: (TlsMode) -> HttpClient = ::createServerClient,
) {
    private class Kept(
        val pin: String?,
        val transport: ServerTransport,
    )

    private val kept = MutableStateFlow<Map<String, Kept>>(emptyMap())

    /** The transport for [id] with [pin] as its trusted certificate. */
    fun get(
        id: String,
        pin: String?,
    ): HttpTransport {
        kept.value[id]?.takeIf { it.pin == pin }?.let { return it.transport }
        val fresh = Kept(pin, ServerTransport(make(if (pin == null) TlsMode.System else TlsMode.Pinned(pin)), pinned = pin != null))
        kept.update { it + (id to fresh) }
        return kept.value[id]?.takeIf { it.pin == pin }?.transport ?: fresh.transport
    }

    fun forget(id: String) {
        kept.update { it - id }
    }
}

/** The reader's failure for a status a server answered with, or null for a success. A refused login names what to check. */
internal fun statusFailure(response: TransportResponse): AppError? =
    when (response.status) {
        in 200..299 -> {
            null
        }

        401 -> {
            AppError.Http(401, "Your server refused the login. Check the API key, or the username and password.")
        }

        403 -> {
            AppError.Http(403, "Your server does not let this account read that.")
        }

        404 -> {
            AppError.NotFound("Your server does not have that.")
        }

        else -> {
            AppError.Http(
                response.status,
                "Your server answered with HTTP ${response.status}.",
                response.headers["retry-after"]?.trim()?.toIntOrNull(),
            )
        }
    }
