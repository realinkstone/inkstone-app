package moe.boundless.data.sources.http

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.testing.FakeHttpTransport
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SourceHttpClientRequestTest {
    @Test
    fun `post sends the real method and body`() =
        runTest {
            val harness = HttpHarness()

            harness.post("https://example.com/login", "{\"user\":\"a\"}", mapOf("Content-Type" to "application/json"))

            val sent = harness.transport.requests.single()
            assertEquals("POST", sent.method)
            assertEquals("{\"user\":\"a\"}", sent.body)
            assertEquals("application/json", sent.headers["Content-Type"])
        }

    @Test
    fun `a source's request may be sent again when its connection was lost`() =
        runTest {
            val harness = HttpHarness()

            harness.get("https://example.com/a")
            harness.post("https://example.com/search", "q=one", mapOf("Content-Type" to "application/x-www-form-urlencoded"))

            assertEquals(listOf(true, true), harness.transport.requests.map { it.repeatable })
        }

    @Test
    fun `put and delete send their own method`() =
        runTest {
            val harness = HttpHarness()

            harness.client.send(SourceRequest("PUT", "https://example.com/a", body = "x"))
            harness.client.send(SourceRequest("DELETE", "https://example.com/a"))

            assertEquals(listOf("PUT", "DELETE"), harness.transport.requests.map { it.method })
        }

    @Test
    fun `lower case method names are normalized`() =
        runTest {
            val harness = HttpHarness()

            harness.client.send(SourceRequest("post", "https://example.com/a"))

            assertEquals(
                "POST",
                harness.transport.requests
                    .single()
                    .method,
            )
        }

    @Test
    fun `the url and body reach the transport as given`() =
        runTest {
            val harness = HttpHarness()

            harness.get("https://example.com/search?q=one piece&page=2")

            val sent = harness.transport.requests.single()
            assertEquals("https://example.com/search?q=one piece&page=2", sent.url)
            assertNull(sent.body)
        }

    @Test
    fun `every request has a 45 second timeout`() =
        runTest {
            val harness = HttpHarness()

            harness.get("https://example.com/a")

            assertEquals(
                45_000L,
                harness.transport.requests
                    .single()
                    .timeoutMillis,
            )
        }

    @Test
    fun `a response keeps its status and its lower case headers`() =
        runTest {
            val harness = HttpHarness { FakeHttpTransport.ok("hi", status = 201, headers = mapOf("X-Custom" to "1")) }

            val response = harness.get("https://example.com/a").success()

            assertEquals(201, response.status)
            assertEquals(mapOf("x-custom" to "1"), response.headers)
        }

    @Test
    fun `a text body is read as UTF-8`() =
        runTest {
            val harness = HttpHarness { FakeHttpTransport.ok("café ✓", headers = mapOf("content-type" to "text/html")) }

            assertEquals("café ✓", harness.get("https://example.com/a").success().body)
        }

    @Test
    fun `an image body keeps every byte as one character`() =
        runTest {
            val bytes = ByteArray(256) { it.toByte() }
            val harness = HttpHarness { FakeHttpTransport.bytes(bytes, headers = mapOf("content-type" to "image/jpeg")) }

            val body = harness.get("https://example.com/img.jpg").success().body

            assertEquals(List(256) { it }, body.map { it.code })
        }

    @Test
    fun `a status that is not a success is still a success of the call`() =
        runTest {
            val harness = HttpHarness { FakeHttpTransport.ok("gone", status = 410) }

            val response = harness.get("https://example.com/a").success()

            assertEquals(410, response.status)
        }

    @Test
    fun `no response at all is a network error naming the host`() =
        runTest {
            val harness = HttpHarness { FakeHttpTransport.unreachable("timed out") }

            val error = harness.get("https://Example.com:8443/a").failure()

            assertEquals(AppError.Network("Could not reach example.com: timed out"), error)
        }

    @Test
    fun `a failure is not cached`() =
        runTest {
            var calls = 0
            val harness =
                HttpHarness {
                    calls++
                    FakeHttpTransport.unreachable()
                }

            harness.get("https://example.com/a")
            harness.get("https://example.com/a")

            assertEquals(2, calls)
        }

    @Test
    fun `an address that is not http or https never reaches the transport`() =
        runTest {
            val harness = HttpHarness()

            for (url in listOf("file:///etc/passwd", "ftp://example.com/a", "javascript:alert(1)", "not a url", "")) {
                val error = harness.get(url).failure()
                assertEquals(AppError.Blocked("Only http and https addresses can be requested."), error, url)
            }

            assertEquals(0, harness.transport.requests.size)
        }

    @Test
    fun `a host with credentials in front is judged by the real host`() =
        runTest {
            val harness = HttpHarness { FakeHttpTransport.unreachable("down") }

            val error = harness.get("https://allowed.example@evil.example/a").failure()

            assertEquals(AppError.Network("Could not reach evil.example: down"), error)
        }

    @Test
    fun `the client records no log line for an ordinary request`() =
        runTest {
            val harness = HttpHarness()

            harness.get("https://example.com/a")

            assertEquals(0, harness.log.entries.size)
        }
}
