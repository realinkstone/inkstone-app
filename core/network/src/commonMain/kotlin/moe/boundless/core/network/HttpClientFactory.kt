package moe.boundless.core.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.UserAgent

private const val REQUEST_TIMEOUT_MILLIS = 15_000L

/**
 * The app's single HTTP client configuration. Pass [engine] only from tests; production picks the platform engine
 * that the target's dependencies bring in.
 */
public fun createHttpClient(
    userAgent: String,
    engine: HttpClientEngine? = null,
): HttpClient {
    val configure: io.ktor.client.HttpClientConfig<*>.() -> Unit = {
        expectSuccess = false
        install(HttpTimeout) {
            requestTimeoutMillis = REQUEST_TIMEOUT_MILLIS
            connectTimeoutMillis = REQUEST_TIMEOUT_MILLIS
        }
        install(UserAgent) { agent = userAgent }
    }
    return if (engine == null) HttpClient(configure) else HttpClient(engine, configure)
}
