package moe.boundless.core.network

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.GZIPOutputStream
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The real OkHttp engine against a real local server, for what a mock engine cannot show about the wire. */
class OkHttpTransportWireTest {
    private lateinit var server: HttpServer
    private lateinit var scope: CoroutineScope
    private lateinit var transport: KtorHttpTransport
    private val hits = AtomicInteger()
    private val seenHeaders = mutableListOf<Map<String, List<String>>>()

    private val base: String get() = "http://127.0.0.1:${server.address.port}"

    @BeforeTest
    fun start() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/set") { exchange ->
            exchange.responseHeaders.add("Set-Cookie", "session=secret; Path=/")
            exchange.reply("set")
        }
        server.createContext("/echo") { exchange ->
            seenHeaders += exchange.requestHeaders.toMap().mapKeys { it.key.lowercase() }
            exchange.reply(exchange.requestHeaders.entries.joinToString("\n") { "${it.key.lowercase()}=${it.value.joinToString()}" })
        }
        server.createContext("/count") { exchange ->
            exchange.responseHeaders.add("Cache-Control", "max-age=3600")
            exchange.reply("hit ${hits.incrementAndGet()}")
        }
        server.createContext("/redirect") { exchange ->
            exchange.responseHeaders.add("Location", "/echo")
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }
        server.createContext("/gzip") { exchange ->
            val wantsGzip = exchange.requestHeaders["Accept-Encoding"].orEmpty().any { "gzip" in it }
            if (wantsGzip) {
                val packed = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write("hello gzip".toByteArray()) } }
                exchange.responseHeaders.add("Content-Encoding", "gzip")
                exchange.reply(packed.toByteArray())
            } else {
                exchange.reply("not gzipped")
            }
        }
        server.createContext("/temporary") { exchange ->
            exchange.requestBody.readBytes()
            exchange.responseHeaders.add("Location", "/echo")
            exchange.sendResponseHeaders(307, -1)
            exchange.close()
        }
        server.createContext("/query") { exchange -> exchange.reply(exchange.requestURI.rawQuery.orEmpty()) }
        server.createContext("/post") { exchange ->
            val body = exchange.requestBody.readBytes().decodeToString()
            exchange.reply("${exchange.requestMethod} ${exchange.requestHeaders["Content-Type"]?.firstOrNull()} $body")
        }
        server.start()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        transport = KtorHttpTransport(createClient = { createTransportClient() }, scope = scope)
    }

    @AfterTest
    fun stop() {
        server.stop(0)
        scope.cancel()
    }

    private fun HttpExchange.reply(text: String) = reply(text.toByteArray())

    private fun HttpExchange.reply(bytes: ByteArray) {
        sendResponseHeaders(200, bytes.size.toLong())
        responseBody.use { it.write(bytes) }
    }

    private fun get(
        path: String,
        headers: Map<String, String> = emptyMap(),
    ): TransportResponse =
        runBlocking {
            assertIs<Outcome.Success<TransportResponse>>(transport.execute(TransportRequest("GET", base + path, headers))).value
        }

    @Test
    fun `a cookie set by a reply is not sent on the next request`() {
        get("/set")

        get("/echo")

        assertTrue(seenHeaders.single().keys.none { it == "cookie" })
    }

    @Test
    fun `a repeated GET reaches the server again`() {
        get("/count")
        val second = get("/count")

        assertEquals("hit 2", second.body.decodeToString())
        assertEquals(2, hits.get())
    }

    @Test
    fun `the user agent and cookie the caller names reach the server unchanged`() {
        get("/echo", mapOf("User-Agent" to "Agent/1.0", "Cookie" to "a=1"))

        val headers = seenHeaders.single()
        assertEquals(listOf("Agent/1.0"), headers["user-agent"])
        assertEquals(listOf("a=1"), headers["cookie"])
    }

    @Test
    fun `a redirect is followed`() {
        val response = get("/redirect", mapOf("X-Keep" to "yes"))

        assertEquals(200, response.status)
        assertEquals(listOf("yes"), seenHeaders.single()["x-keep"])
    }

    @Test
    fun `a POST answered with a 307 is handed back and not followed`() {
        val response =
            runBlocking { transport.execute(TransportRequest("POST", "$base/temporary", body = "x")) }

        val answer = assertIs<Outcome.Success<TransportResponse>>(response).value
        assertEquals(307, answer.status)
        assertEquals("/echo", answer.headers["location"])
        assertEquals(0, seenHeaders.size)
    }

    @Test
    fun `a redirect to another site leaves every custom header behind`() {
        val other = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val arrived = mutableListOf<Map<String, List<String>>>()
        other.createContext("/landing") { exchange ->
            arrived += exchange.requestHeaders.toMap().mapKeys { it.key.lowercase() }
            exchange.reply("landed")
        }
        other.start()
        server.createContext("/away") { exchange ->
            exchange.responseHeaders.add("Location", "http://127.0.0.1:${other.address.port}/landing")
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }
        try {
            get("/away", mapOf("Cookie" to "session=secret", "Authorization" to "Bearer token", "X-Keep" to "yes"))
        } finally {
            other.stop(0)
        }

        val headers = arrived.single()
        assertTrue("cookie" !in headers)
        assertTrue("authorization" !in headers)
        assertTrue("x-keep" !in headers)
    }

    @Test
    fun `a query reaches the server as the source wrote it`() {
        val response = get("/query?token=ab+cd&u=%2B&s=one piece&b[]=1")

        assertEquals("token=ab+cd&u=%2B&s=one%20piece&b%5B%5D=1", response.body.decodeToString())
    }

    @Test
    fun `a gzip body is decoded`() {
        assertEquals("hello gzip", get("/gzip").body.decodeToString())
    }

    @Test
    fun `an Accept-Encoding the source names does not leave a body undecoded`() {
        val response = get("/gzip", mapOf("Accept-Encoding" to "br, zstd"))

        assertEquals("hello gzip", response.body.decodeToString())
    }

    @Test
    fun `a text body goes out as UTF-8 text`() {
        val response =
            runBlocking {
                transport.execute(TransportRequest("POST", "$base/post", mapOf("Content-Type" to "text/plain; charset=UTF-8"), "café"))
            }

        val body = assertIs<Outcome.Success<TransportResponse>>(response).value.body.decodeToString()
        assertEquals("POST text/plain; charset=UTF-8 café", body)
    }

    @Test
    fun `a server that cannot be reached is a network error`() {
        server.stop(0)

        val outcome = runBlocking { transport.execute(TransportRequest("GET", "$base/echo", timeoutMillis = 5_000)) }

        assertIs<AppError.Network>(assertIs<Outcome.Failure>(outcome).error)
    }
}
