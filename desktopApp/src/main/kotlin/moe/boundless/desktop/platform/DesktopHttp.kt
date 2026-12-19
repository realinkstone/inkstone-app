package moe.boundless.desktop.platform

import moe.boundless.core.images.ImageRequest
import moe.boundless.core.images.RequestHeaders
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.time.Duration

/** The JDK HTTP client and the request mapping the pictures and the downloads of the desktop app share. */
internal object DesktopHttp {
    private val CONNECT_TIMEOUT: Duration = Duration.ofSeconds(15)

    fun client(): HttpClient =
        HttpClient
            .newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(CONNECT_TIMEOUT)
            .build()

    /** The GET for [request] with the headers a client may send, or null when the address is not one. */
    fun requestOf(
        request: ImageRequest,
        timeout: Duration,
    ): HttpRequest? =
        try {
            val builder = HttpRequest.newBuilder(URI.create(request.url)).timeout(timeout).GET()
            for ((name, value) in RequestHeaders.forNetwork(request)) {
                // The JDK client refuses a few names (Host, Content-Length, Connection) and says so by throwing: they are left out.
                try {
                    builder.header(name, value)
                } catch (e: IllegalArgumentException) {
                    continue
                }
            }
            builder.build()
        } catch (e: IllegalArgumentException) {
            null
        }
}
