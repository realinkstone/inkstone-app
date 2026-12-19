package moe.boundless.data.servers

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.network.TransportRequest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ServerTransportTest {
    private fun transport(engine: MockEngine) = ServerTransport(HttpClient(engine) { configureServerClient() })

    private fun request(
        url: String,
        cap: Long? = null,
    ) = TransportRequest("GET", url, mapOf("X-API-Key" to "K"), maxBodyBytes = cap)

    @Test
    fun `a redirect inside the origin is followed and keeps the login`() =
        runBlocking {
            val seen = mutableListOf<String?>()
            val engine =
                MockEngine { call ->
                    seen += call.headers["X-API-Key"]
                    if (call.url.encodedPath == "/a") {
                        respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "/b"))
                    } else {
                        respond("ok", HttpStatusCode.OK)
                    }
                }
            val answer = transport(engine).execute(request("http://h.local:25600/a"))
            assertEquals("ok", (answer as Outcome.Success).value.body.decodeToString())
            assertEquals(listOf<String?>("K", "K"), seen)
        }

    @Test
    fun `a redirect to https says to use the https address and sends nothing there`() =
        runBlocking {
            var calls = 0
            val engine =
                MockEngine {
                    calls += 1
                    respond("", HttpStatusCode.MovedPermanently, headersOf(HttpHeaders.Location, "https://h.example.com/a"))
                }
            val answer = transport(engine).execute(request("http://h.example.com/a"))
            val message = (answer as Outcome.Failure).error.message
            assertTrue("Use https://h.example.com as the address" in message)
            assertEquals(1, calls)
        }

    @Test
    fun `a redirect to another host is reported and not followed`() =
        runBlocking {
            val engine = MockEngine { respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "https://evil.example/")) }
            val answer = transport(engine).execute(request("https://h.example.com/a"))
            assertTrue("https://evil.example" in assertIs<Outcome.Failure>(answer).error.message)
        }

    @Test
    fun `a body past the cap fails and one under it is kept`() =
        runBlocking {
            val engine = MockEngine { respond(ByteArray(2_000), HttpStatusCode.OK) }
            val over = transport(engine).execute(request("http://h.local/x", cap = 1_000))
            assertEquals(AppError.Network(RESPONSE_TOO_LARGE), (over as Outcome.Failure).error)
            val under = transport(engine).execute(request("http://h.local/x", cap = 3_000))
            assertEquals(2_000, (under as Outcome.Success).value.body.size)
        }
}
