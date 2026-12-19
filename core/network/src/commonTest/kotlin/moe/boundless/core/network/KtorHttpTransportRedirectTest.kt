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
import kotlin.test.assertEquals
import kotlin.test.assertIs

@OptIn(ExperimentalCoroutinesApi::class)
class KtorHttpTransportRedirectTest {
    private fun Outcome<TransportResponse>.response(): TransportResponse = assertIs<Outcome.Success<TransportResponse>>(this).value

    private fun Outcome<TransportResponse>.error(): AppError = assertIs<Outcome.Failure>(this).error

    @Test
    fun `a GET follows a redirect`() =
        runTest {
            val seen = mutableListOf<String>()
            val transport =
                transportOver(
                    mockEngine { request ->
                        seen += request.url.encodedPath
                        if (request.url.encodedPath == "/a") {
                            respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "/b"))
                        } else {
                            respond("arrived")
                        }
                    },
                )

            val response = transport.execute(TransportRequest("GET", "https://example.com/a")).response()

            assertEquals(listOf("/a", "/b"), seen)
            assertEquals("arrived", response.body.decodeToString())
        }

    @Test
    fun `a redirect on the same site keeps every header`() =
        runTest {
            val cookies = mutableListOf<String?>()
            val transport =
                transportOver(
                    mockEngine { request ->
                        cookies += request.headers[HttpHeaders.Cookie]
                        if (request.url.encodedPath == "/a") {
                            respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "https://example.com/b"))
                        } else {
                            respond("ok")
                        }
                    },
                )

            transport.execute(TransportRequest("GET", "https://example.com/a", headers = mapOf("Cookie" to "s=1")))

            assertEquals(listOf<String?>("s=1", "s=1"), cookies)
        }

    @Test
    fun `a redirect to another site drops every header but the safe standard ones`() =
        runTest {
            val seen = mutableListOf<Map<String, String?>>()
            val transport =
                transportOver(
                    mockEngine { request ->
                        seen +=
                            mapOf(
                                "cookie" to request.headers[HttpHeaders.Cookie],
                                "auth" to request.headers[HttpHeaders.Authorization],
                                "other" to request.headers["X-Other"],
                                "accept" to request.headers[HttpHeaders.Accept],
                                "agent" to request.headers[HttpHeaders.UserAgent],
                            )
                        if (request.url.host == "example.com") {
                            respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "https://other.example/b"))
                        } else {
                            respond("ok")
                        }
                    },
                )

            transport.execute(
                TransportRequest(
                    "GET",
                    "https://example.com/a",
                    headers =
                        mapOf(
                            "Cookie" to "s=1",
                            "Authorization" to "Bearer t",
                            "X-Other" to "kept",
                            "Accept" to "text/html",
                            "User-Agent" to "ua",
                        ),
                ),
            )

            assertEquals(
                mapOf("cookie" to "s=1", "auth" to "Bearer t", "other" to "kept", "accept" to "text/html", "agent" to "ua"),
                seen[0],
            )
            assertEquals(mapOf("cookie" to null, "auth" to null, "other" to null, "accept" to "text/html", "agent" to "ua"), seen[1])
        }

    @Test
    fun `a redirect to the same site keeps a custom header`() =
        runTest {
            val tokens = mutableListOf<String?>()
            val transport =
                transportOver(
                    mockEngine { request ->
                        tokens += request.headers["X-Auth-Token"]
                        if (request.url.encodedPath == "/a") {
                            respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "/b"))
                        } else {
                            respond("ok")
                        }
                    },
                )

            transport.execute(TransportRequest("GET", "https://example.com/a", headers = mapOf("X-Auth-Token" to "t")))

            assertEquals(listOf<String?>("t", "t"), tokens)
        }

    @Test
    fun `a POST answered with a 303 becomes a GET with no body`() =
        runTest {
            val seen = mutableListOf<Triple<String, Boolean, String?>>()
            val transport =
                transportOver(
                    mockEngine { request ->
                        seen += Triple(request.method.value, request.hasNoBody, request.headers[HttpHeaders.ContentType])
                        if (request.method.value == "POST") {
                            respond("", HttpStatusCode.SeeOther, headersOf(HttpHeaders.Location, "/done"))
                        } else {
                            respond("done")
                        }
                    },
                )

            val response =
                transport
                    .execute(
                        TransportRequest("POST", "https://example.com/form", mapOf("Content-Type" to "application/json"), "{}"),
                    ).response()

            assertEquals("done", response.body.decodeToString())
            assertEquals(Triple("GET", true, null), seen[1])
        }

    @Test
    fun `a POST answered with a 307 is handed back as it is`() =
        runTest {
            val transport =
                transportOver(mockEngine { respond("", HttpStatusCode.TemporaryRedirect, headersOf(HttpHeaders.Location, "/b")) })

            val response = transport.execute(TransportRequest("POST", "https://example.com/a", body = "x")).response()

            assertEquals(307, response.status)
            assertEquals("/b", response.headers["location"])
        }

    @Test
    fun `a redirect with no location is handed back as it is`() =
        runTest {
            val transport = transportOver(mockEngine { respond("", HttpStatusCode.Found) })

            assertEquals(302, transport.execute(TransportRequest("GET", "https://example.com/a")).response().status)
        }

    @Test
    fun `a redirect off http and https is handed back as it is`() =
        runTest {
            val transport =
                transportOver(mockEngine { respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "ftp://example.com/x")) })

            assertEquals(302, transport.execute(TransportRequest("GET", "https://example.com/a")).response().status)
        }

    @Test
    fun `five redirects are followed and the sixth fails`() =
        runTest {
            var calls = 0
            val transport =
                transportOver(
                    mockEngine {
                        calls++
                        respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "/again"))
                    },
                )

            val error = transport.execute(TransportRequest("GET", "https://example.com/a")).error()

            assertIs<AppError.Network>(error)
            assertEquals(6, calls)
        }

    @Test
    fun `five redirects then an answer is fine`() =
        runTest {
            var calls = 0
            val transport =
                transportOver(
                    mockEngine {
                        calls++
                        if (calls <= 5) respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "/again")) else respond("end")
                    },
                )

            val response = transport.execute(TransportRequest("GET", "https://example.com/a")).response()

            assertEquals("end", response.body.decodeToString())
        }
}
