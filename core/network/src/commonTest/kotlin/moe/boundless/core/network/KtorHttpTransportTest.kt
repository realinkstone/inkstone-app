package moe.boundless.core.network

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class KtorHttpTransportTest {
    private fun Outcome<TransportResponse>.response(): TransportResponse = assertIs<Outcome.Success<TransportResponse>>(this).value

    private fun Outcome<TransportResponse>.error(): AppError = assertIs<Outcome.Failure>(this).error

    @Test
    fun `a 200 response hands back its status and body`() =
        runTest {
            val transport = transportOver(mockEngine { respond("hello") })

            val response = transport.execute(TransportRequest("GET", "https://example.com/a")).response()

            assertEquals(200, response.status)
            assertEquals("hello", response.body.decodeToString())
        }

    @Test
    fun `an error status is still a response`() =
        runTest {
            val transport = transportOver(mockEngine { respond("nope", HttpStatusCode.NotFound) })

            val response = transport.execute(TransportRequest("GET", "https://example.com/missing")).response()

            assertEquals(404, response.status)
            assertEquals("nope", response.body.decodeToString())
        }

    @Test
    fun `the body comes back as the exact bytes`() =
        runTest {
            val bytes = ByteArray(256) { it.toByte() }
            val transport = transportOver(mockEngine { respond(bytes) })

            val response = transport.execute(TransportRequest("GET", "https://example.com/img")).response()

            assertContentEquals(bytes, response.body)
        }

    @Test
    fun `header names come back in lower case`() =
        runTest {
            val transport =
                transportOver(
                    mockEngine {
                        respond(
                            "",
                            headers = headersOf("Content-Type" to listOf("text/html"), "X-Custom-Header" to listOf("1")),
                        )
                    },
                )

            val headers = transport.execute(TransportRequest("GET", "https://example.com/a")).response().headers

            assertEquals("text/html", headers["content-type"])
            assertEquals("1", headers["x-custom-header"])
            assertNull(headers["Content-Type"])
        }

    @Test
    fun `a header sent more than once is joined with a comma and a space`() =
        runTest {
            val transport =
                transportOver(
                    mockEngine { respond("", headers = headersOf(HttpHeaders.SetCookie, listOf("a=1", "b=2"))) },
                )

            val headers = transport.execute(TransportRequest("GET", "https://example.com/a")).response().headers

            assertEquals("a=1, b=2", headers["set-cookie"])
        }

    @Test
    fun `the method headers and body are sent as given`() =
        runTest {
            var seen: io.ktor.client.request.HttpRequestData? = null
            val transport =
                transportOver(
                    mockEngine { request ->
                        seen = request
                        respond("ok")
                    },
                )

            transport.execute(
                TransportRequest(
                    method = "POST",
                    url = "https://example.com/login",
                    headers = mapOf("X-Token" to "abc", "Content-Type" to "application/json"),
                    body = "{\"user\":\"a\"}",
                ),
            )

            val request = seen!!
            assertEquals("POST", request.method.value)
            assertEquals("https://example.com/login", request.url.toString())
            assertEquals("abc", request.headers["X-Token"])
            assertEquals("application/json", request.headers[HttpHeaders.ContentType] ?: request.body.contentType.toString())
            assertEquals("{\"user\":\"a\"}", request.bodyText)
        }

    @Test
    fun `put and delete send their own method`() =
        runTest {
            val methods = mutableListOf<String>()
            val transport =
                transportOver(
                    mockEngine { request ->
                        methods += request.method.value
                        respond("ok")
                    },
                )

            transport.execute(TransportRequest("PUT", "https://example.com/a", body = "x"))
            transport.execute(TransportRequest("DELETE", "https://example.com/a"))

            assertEquals(listOf("PUT", "DELETE"), methods)
        }

    @Test
    fun `a request with no body carries none`() =
        runTest {
            var hasNoBody = false
            val transport =
                transportOver(
                    mockEngine { request ->
                        hasNoBody = request.hasNoBody
                        respond("ok")
                    },
                )

            transport.execute(TransportRequest("GET", "https://example.com/a"))

            assertTrue(hasNoBody)
        }

    @Test
    fun `no user agent and no cookie is added`() =
        runTest {
            var seen: io.ktor.client.request.HttpRequestData? = null
            val transport =
                transportOver(
                    mockEngine { request ->
                        seen = request
                        respond("ok")
                    },
                )

            transport.execute(TransportRequest("GET", "https://example.com/a", headers = mapOf("X-One" to "1")))

            val headers = seen!!.headers
            assertNull(headers[HttpHeaders.UserAgent])
            assertNull(headers[HttpHeaders.Cookie])
            assertEquals("1", headers["X-One"])
        }

    @Test
    fun `the user agent and cookie the caller names are sent unchanged`() =
        runTest {
            var seen: io.ktor.client.request.HttpRequestData? = null
            val transport =
                transportOver(
                    mockEngine { request ->
                        seen = request
                        respond("ok")
                    },
                )

            transport.execute(
                TransportRequest("GET", "https://example.com/a", headers = mapOf("User-Agent" to "Agent/1.0", "Cookie" to "a=1")),
            )

            val headers = seen!!.headers
            assertEquals("Agent/1.0", headers[HttpHeaders.UserAgent])
            assertEquals("a=1", headers[HttpHeaders.Cookie])
        }

    @Test
    fun `a cookie set by a reply is not sent back`() =
        runTest {
            val cookies = mutableListOf<String?>()
            val transport =
                transportOver(
                    mockEngine { request ->
                        cookies += request.headers[HttpHeaders.Cookie]
                        respond("ok", headers = headersOf(HttpHeaders.SetCookie, "session=secret; Path=/"))
                    },
                )

            transport.execute(TransportRequest("GET", "https://example.com/a"))
            transport.execute(TransportRequest("GET", "https://example.com/b"))

            assertEquals(listOf<String?>(null, null), cookies)
        }

    @Test
    fun `a repeated GET always reaches the network`() =
        runTest {
            var calls = 0
            val transport =
                transportOver(
                    mockEngine {
                        calls++
                        respond("ok", headers = headersOf(HttpHeaders.CacheControl, "max-age=3600"))
                    },
                )

            transport.execute(TransportRequest("GET", "https://example.com/a"))
            transport.execute(TransportRequest("GET", "https://example.com/a"))

            assertEquals(2, calls)
        }

    @Test
    fun `a space in the query is sent encoded`() =
        runTest {
            var seen = ""
            val transport =
                transportOver(
                    mockEngine { request ->
                        seen = request.url.toString()
                        respond("ok")
                    },
                )

            transport.execute(TransportRequest("GET", "https://example.com/s?q=one piece&t=a+b"))

            assertEquals("https://example.com/s?q=one%20piece&t=a+b", seen)
        }

    @Test
    fun `PATCH and a POST with no body are sent`() =
        runTest {
            val seen = mutableListOf<Pair<String, String?>>()
            val transport =
                transportOver(
                    mockEngine { request ->
                        seen += request.method.value to request.bodyText
                        respond("ok")
                    },
                )

            transport.execute(TransportRequest("PATCH", "https://example.com/a", body = "x"))
            transport.execute(TransportRequest("POST", "https://example.com/a"))

            assertEquals(listOf<Pair<String, String?>>("PATCH" to "x", "POST" to null), seen)
        }
}
