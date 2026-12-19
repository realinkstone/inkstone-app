package moe.boundless.core.network

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout

/** Requests to one host the transport runs at once. The source layer's origin gate uses the same number, so its queue is the only one. */
public const val TRANSPORT_MAX_REQUESTS_PER_HOST: Int = 6

/** Requests the transport runs at once across all hosts. */
public const val TRANSPORT_MAX_REQUESTS: Int = 128

/**
 * Builds the client [KtorHttpTransport] uses in production, on the platform's own engine. It is stateless on the wire on
 * every platform: no cookie store and no HTTP cache, set explicitly where an engine would otherwise keep them.
 */
internal expect fun createPlatformTransportClient(): HttpClient

/**
 * True when [failure] is the platform saying the connection it reused had died. That is Apple's "The network connection was lost",
 * usual on the first request after the app wakes: the session does not send the request again by itself. OkHttp checks a kept
 * connection before it reuses one and sends again on a fresh one, so only Apple answers yes.
 */
internal expect fun connectionWasLost(failure: Throwable): Boolean

/**
 * The part of the transport client's configuration every engine shares. It is deliberately not [createHttpClient]: no
 * `UserAgent` plugin (that plugin appends a header the caller did not name), no `HttpCookies`, no `HttpCache`, and no
 * default timeout, because a source needs 45 seconds where the app's other client has 15. `HttpTimeout` is installed
 * with no value of its own so each request can set its own through `timeout {}`.
 *
 * Redirects are followed by [KtorHttpTransport], not by the client, so it can drop credentials on a hop to another site.
 */
internal fun HttpClientConfig<*>.configureTransportClient() {
    expectSuccess = false
    followRedirects = false
    install(HttpTimeout)
}

/** The transport client on [engine]. Production passes none and gets [createPlatformTransportClient]; tests pass a mock. */
internal fun createTransportClient(engine: HttpClientEngine? = null): HttpClient =
    if (engine ==
        null
    ) {
        createPlatformTransportClient()
    } else {
        HttpClient(engine) { configureTransportClient() }
    }
