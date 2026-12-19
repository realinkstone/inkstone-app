package moe.boundless.desktop.video.cast

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CastTest {
    private val http = HttpClient.newHttpClient()
    private val servers = mutableListOf<HttpServer>()
    private val soapCalls = mutableListOf<String>()

    @AfterTest
    fun stop() = servers.forEach { it.stop(0) }

    private fun server(handle: (path: String, headers: Map<String, String>, body: String) -> Pair<Int, String>): String {
        val s = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        s.createContext("/") { ex ->
            val headers = ex.requestHeaders.entries.associate { it.key.lowercase() to it.value.first() }
            val (code, text) = handle(ex.requestURI.toString(), headers, ex.requestBody.readBytes().decodeToString())
            val bytes = text.toByteArray()
            ex.sendResponseHeaders(code, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        s.start()
        servers += s
        return "http://127.0.0.1:${s.address.port}"
    }

    private fun get(url: String) = http.send(HttpRequest.newBuilder(URI(url)).build(), HttpResponse.BodyHandlers.ofString())

    @Test
    fun `a stream that needs a referer reaches the tv through the relay, playlist and parts alike`() {
        val upstream =
            server { path, headers, _ ->
                if (headers["referer"] != "https://site.example/") return@server 403 to "no"
                when {
                    path.startsWith("/v/master.m3u8") -> {
                        200 to
                            "#EXTM3U\n#EXT-X-KEY:METHOD=AES-128,URI=\"key.bin\"\nseg1.ts\n/abs/seg2.ts\n"
                    }

                    path == "/v/seg1.ts" -> {
                        200 to "SEGMENT-ONE"
                    }

                    else -> {
                        404 to ""
                    }
                }
            }
        val relay = CastRelay(http)
        try {
            val address = relay.addressFor("$upstream/v/master.m3u8", mapOf("Referer" to "https://site.example/"), "127.0.0.1")
            assertTrue(address.contains("/r/"), address)
            val playlist = get(address)
            assertEquals(200, playlist.statusCode())
            val lines = playlist.body().lines().filter { it.isNotBlank() }
            assertTrue(lines.drop(2).all { it.contains("/r/") }, playlist.body())
            assertTrue(lines[1].contains("URI=\"http") && lines[1].contains("/r/"), lines[1])
            assertEquals("SEGMENT-ONE", get(lines[2]).body())
            // A made up key is refused.
            assertEquals(404, get(address.replace(Regex("/r/[0-9a-f]+"), "/r/nope")).statusCode())
        } finally {
            relay.close()
        }
    }

    @Test
    fun `a stream with no headers is handed to the tv as it is`() {
        val relay = CastRelay(http)
        assertEquals("https://cdn.example/a.mp4", relay.addressFor("https://cdn.example/a.mp4", emptyMap(), "127.0.0.1"))
    }

    @Test
    fun `the renderer is opened, played, sought and read over soap`() {
        val tv =
            server { path, headers, body ->
                val action = headers["soapaction"].orEmpty().substringAfter('#').trim('"')
                soapCalls += action
                assertEquals("/ctl", path)
                when (action) {
                    "GetTransportInfo" -> {
                        200 to
                            "<s:Envelope><s:Body><u:R><CurrentTransportState>PLAYING</CurrentTransportState></u:R></s:Body></s:Envelope>"
                    }

                    "GetPositionInfo" -> {
                        200 to
                            "<s:Envelope><s:Body><u:R><TrackDuration>0:24:00</TrackDuration><RelTime>00:01:05</RelTime></u:R></s:Body></s:Envelope>"
                    }

                    "SetAVTransportURI" -> {
                        if (body.contains("&lt;dc:title&gt;Ep 1 &amp;amp; more")) 200 to "<ok/>" else 400 to body
                    }

                    else -> {
                        200 to "<ok/>"
                    }
                }
            }
        val r = DlnaRenderer(Renderer("uuid:1", "Living room", URI("$tv/ctl")), http)
        r.open("http://192.168.1.2:9/r/k?u=x", "Ep 1 & more", "video/mp4")
        r.play()
        r.seek(65_000)
        val status = r.status()
        assertEquals(listOf("SetAVTransportURI", "Play", "Seek", "GetTransportInfo", "GetPositionInfo"), soapCalls)
        assertEquals(RendererStatus("PLAYING", 65_000, 1_440_000), status)
    }
}
