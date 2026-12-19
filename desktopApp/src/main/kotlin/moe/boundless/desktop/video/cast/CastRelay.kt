package moe.boundless.desktop.video.cast

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.security.SecureRandom
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * A small web server on this computer that a TV fetches a stream through, for streams that need the source's headers (a Referer,
 * a cookie): the TV cannot send them itself. A playlist is rewritten so every part it names goes through here too. Only addresses
 * this app handed out are served, each under a random key.
 */
internal class CastRelay(
    private val http: HttpClient,
) {
    private val headersByKey = ConcurrentHashMap<String, Map<String, String>>()
    private var server: HttpServer? = null
    private var base: String? = null

    /** The address the TV should open for [url]: [url] itself when it needs no headers, else one through this relay. */
    @Synchronized
    fun addressFor(
        url: String,
        headers: Map<String, String>,
        tvHost: String,
    ): String {
        if (headers.isEmpty()) return url
        val key = newKey()
        headersByKey[key] = headers
        return "${start(tvHost)}/r/$key?u=${URLEncoder.encode(url, Charsets.UTF_8)}"
    }

    @Synchronized
    fun close() {
        server?.stop(0)
        server = null
        base = null
        headersByKey.clear()
    }

    private fun start(tvHost: String): String {
        base?.let { return it }
        val local = localAddressToward(tvHost)
        val made = HttpServer.create(InetSocketAddress(local, 0), 16)
        made.executor = Executors.newCachedThreadPool { r -> Thread(r, "cast-relay").apply { isDaemon = true } }
        made.createContext("/r/") { exchange ->
            runCatching { serve(exchange) }.onFailure { runCatching { exchange.sendResponseHeaders(502, -1) } }
            exchange.close()
        }
        made.start()
        server = made
        return "http://${local.hostAddress}:${made.address.port}".also { base = it }
    }

    private fun serve(exchange: HttpExchange) {
        val key = exchange.requestURI.path.removePrefix("/r/")
        val headers = headersByKey[key]
        val target =
            exchange.requestURI.rawQuery
                ?.substringAfter("u=", "")
                ?.let { URLDecoder.decode(it, Charsets.UTF_8) }
        if (headers == null || target.isNullOrEmpty() || !target.startsWith("http")) {
            exchange.sendResponseHeaders(404, -1)
            return
        }
        val request = HttpRequest.newBuilder(URI(target)).timeout(Duration.ofSeconds(30)).GET()
        headers.forEach { (name, value) -> runCatching { request.header(name, value) } }
        exchange.requestHeaders.getFirst("Range")?.let { request.header("Range", it) }
        val response = http.send(request.build(), HttpResponse.BodyHandlers.ofInputStream())
        val type = response.headers().firstValue("Content-Type").orElse("")
        val playlist = type.contains("mpegurl", ignoreCase = true) || target.substringBefore('?').endsWith(".m3u8", ignoreCase = true)
        if (playlist) {
            val text = response.body().use { it.readBytes().toString(Charsets.UTF_8) }
            val out = rewrite(text, URI(target), key).toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/vnd.apple.mpegurl")
            exchange.sendResponseHeaders(response.statusCode(), out.size.toLong())
            exchange.responseBody.use { it.write(out) }
            return
        }
        listOf("Content-Type", "Content-Range", "Accept-Ranges").forEach { name ->
            response.headers().firstValue(name).ifPresent { exchange.responseHeaders.add(name, it) }
        }
        val length = response.headers().firstValueAsLong("Content-Length").orElse(0L)
        exchange.sendResponseHeaders(response.statusCode(), if (length > 0) length else 0)
        response.body().use { input -> exchange.responseBody.use { input.transferTo(it) } }
    }

    /** Sends every address in a playlist (segments, variants, keys, subtitles) through the relay under the same key. */
    private fun rewrite(
        text: String,
        from: URI,
        key: String,
    ): String {
        val base = base ?: return text

        fun through(raw: String): String = "$base/r/$key?u=${URLEncoder.encode(from.resolve(raw.trim()).toString(), Charsets.UTF_8)}"
        return text.lineSequence().joinToString("\n") { line ->
            when {
                line.isBlank() -> line
                line.startsWith("#") -> URI_ATTRIBUTE.replace(line) { m -> "URI=\"${through(m.groupValues[1])}\"" }
                else -> through(line)
            }
        }
    }

    private companion object {
        val URI_ATTRIBUTE = Regex("URI=\"([^\"]+)\"")
        val random = SecureRandom()

        fun newKey(): String = ByteArray(16).also(random::nextBytes).joinToString("") { "%02x".format(it) }

        /** The address of this computer on the network the TV is on: the one a packet to it would leave from. */
        fun localAddressToward(tvHost: String): InetAddress =
            DatagramSocket().use { socket ->
                socket.connect(InetAddress.getByName(tvHost), 1900)
                socket.localAddress
            }
    }
}
