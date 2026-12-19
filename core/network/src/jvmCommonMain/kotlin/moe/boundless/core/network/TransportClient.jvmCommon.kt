package moe.boundless.core.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import okhttp3.CookieJar
import okhttp3.Dispatcher
import java.io.IOException

private const val ACCEPT_ENCODING = "Accept-Encoding"

/**
 * OkHttp for Android and the JVM. The cookie jar and the cache are switched off explicitly, so a `Set-Cookie` reply is
 * never replayed and a repeated GET always reaches the network. OkHttp adds its own `User-Agent` only to a request that
 * has none, and the source client always sets one.
 *
 * A source may name its own `Accept-Encoding`, and OkHttp decodes a body only when it asked for the encoding itself, so
 * the header is dropped here and OkHttp negotiates gzip and decodes it. The body always arrives as text bytes.
 */
internal actual fun createPlatformTransportClient(): HttpClient =
    HttpClient(OkHttp) {
        configureTransportClient()
        engine {
            config {
                // Requests past a host's limit wait here, in the order they came, and not as a timeout the engine already started.
                dispatcher(transportDispatcher())
                cookieJar(CookieJar.NO_COOKIES)
                cache(null)
                // Android lets plain http through so a home server at a LAN address works; sources still need https off the
                // reader's own network, as on iOS.
                addInterceptor { chain ->
                    val url = chain.request().url
                    if (!url.isHttps && !PlainHttp.allowed(url.host)) {
                        throw IOException("Plain http to ${url.host} is refused; only addresses on your own network may use it.")
                    }
                    chain.proceed(chain.request())
                }
                addInterceptor { chain ->
                    chain.proceed(
                        chain
                            .request()
                            .newBuilder()
                            .removeHeader(ACCEPT_ENCODING)
                            .build(),
                    )
                }
            }
        }
    }

internal fun transportDispatcher(): Dispatcher =
    Dispatcher().apply {
        maxRequests = TRANSPORT_MAX_REQUESTS
        maxRequestsPerHost = TRANSPORT_MAX_REQUESTS_PER_HOST
    }

/** OkHttp recovers from a dead kept connection by itself, so nothing is left to send again here. */
internal actual fun connectionWasLost(failure: Throwable): Boolean = false
