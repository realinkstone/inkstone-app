package moe.boundless.data.sources.engine.host

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.data.sources.engine.HostChannels
import moe.boundless.data.sources.engine.HostErrorKind
import moe.boundless.data.sources.engine.HostReply
import moe.boundless.data.sources.engine.obj
import moe.boundless.data.sources.fakes.FakeSourceHttpClient
import moe.boundless.data.sources.http.SourceRequest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** `schedule`: the address check, what reaches the client, and how a reply or a failure comes back. */
@OptIn(ExperimentalCoroutinesApi::class)
class RequestHandlerTest {
    private val handler = RequestHandler()
    private val onlyHttp = "Only http and https addresses can be requested."

    @Test
    fun `the handler listens on the request channel`() {
        assertEquals(HostChannels.REQUEST, handler.channel)
    }

    @Test
    fun `a plain GET reaches the client and resolves status headers and data`() =
        runTest {
            val h =
                HandlerHarness(http = FakeSourceHttpClient { FakeSourceHttpClient.ok("hello", 201, mapOf("content-type" to "text/plain")) })

            val reply = h.handle(handler, scheduled("https://example.com/a?b=1"))

            val expected =
                obj(
                    "status" to JsonPrimitive(201),
                    "headers" to obj("content-type" to JsonPrimitive("text/plain")),
                    "data" to JsonPrimitive("hello"),
                )
            assertEquals(expected, reply.resolved())
            assertEquals(listOf(SourceRequest("GET", "https://example.com/a?b=1")), h.http.requests)
        }

    @Test
    fun `a method outside the allowed set is rejected before the client is touched`() =
        runTest {
            for (method in listOf("CONNECT", "TRACE", "PROPFIND", "get x")) {
                val h = HandlerHarness()

                val reply = h.handle(handler, scheduled("https://example.com/", method = method))

                assertEquals(HostErrorKind.Source, reply.rejected().kind)
                assertEquals(emptyList(), h.http.requests)
            }
        }

    @Test
    fun `every allowed method reaches the client in upper case`() =
        runTest {
            val h = HandlerHarness()

            for (method in listOf("get", "POST", "put", "PATCH", "delete", "HEAD", "options")) {
                h.handle(handler, scheduled("https://example.com/", method = method))
            }

            assertEquals(listOf("GET", "POST", "PUT", "PATCH", "DELETE", "HEAD", "OPTIONS"), h.http.requests.map { it.method })
        }

    @Test
    fun `an address with spaces in the query is accepted and sent as written`() =
        runTest {
            val h = HandlerHarness()

            h.handle(handler, scheduled("https://example.com/search?q=one piece#top"))

            assertEquals(listOf("https://example.com/search?q=one piece#top"), h.http.requests.map { it.url })
        }

    @Test
    fun `any status resolves including client and server errors`() =
        runTest {
            for (status in listOf(204, 301, 404, 500, 502)) {
                val h = HandlerHarness(http = FakeSourceHttpClient { FakeSourceHttpClient.ok("x", status) })

                val reply = h.handle(handler, scheduled("https://example.com/"))

                assertEquals(JsonPrimitive(status), (reply.resolved() as JsonObject)["status"])
            }
        }

    @Test
    fun `a POST with a JSON body reaches the client exactly as the source wrote it`() =
        runTest {
            val h = HandlerHarness(http = FakeSourceHttpClient { FakeSourceHttpClient.ok("""{"ok":true}""") })

            val reply =
                h.handle(
                    handler,
                    scheduled(
                        "https://example.com/login",
                        method = "POST",
                        headers = mapOf("Content-Type" to "application/json"),
                        body = JsonPrimitive("""{"user":"alice"}"""),
                    ),
                )

            val sent = h.http.requests.single()
            assertEquals("POST", sent.method)
            assertEquals(mapOf("Content-Type" to "application/json"), sent.headers)
            assertEquals("""{"user":"alice"}""", sent.body)
            assertEquals(JsonPrimitive("""{"ok":true}"""), (reply.resolved() as JsonObject)["data"])
        }

    @Test
    fun `the method is upper cased and a missing or empty one is GET`() =
        runTest {
            val h = HandlerHarness()

            h.handle(handler, scheduled("https://example.com/", method = "pOsT"))
            h.handle(handler, scheduled("https://example.com/"))
            h.handle(handler, scheduled("https://example.com/", method = ""))

            assertEquals(listOf("POST", "GET", "GET"), h.http.requests.map { it.method })
        }

    @Test
    fun `header values are made strings and a headers field that is not an object is none`() =
        runTest {
            val h = HandlerHarness()
            val forged =
                obj(
                    "number" to JsonPrimitive(5),
                    "flag" to JsonPrimitive(true),
                    "nothing" to JsonNull,
                    "text" to JsonPrimitive("t"),
                )

            h.handle(
                handler,
                obj(
                    "id" to JsonPrimitive(1),
                    "request" to obj("url" to JsonPrimitive("https://example.com/"), "headers" to forged),
                ),
            )
            h.handle(
                handler,
                obj(
                    "id" to JsonPrimitive(2),
                    "request" to obj("url" to JsonPrimitive("https://example.com/"), "headers" to JsonPrimitive("x")),
                ),
            )

            assertEquals(mapOf("number" to "5", "flag" to "true", "nothing" to "null", "text" to "t"), h.http.requests[0].headers)
            assertEquals(emptyMap(), h.http.requests[1].headers)
        }

    @Test
    fun `a body that is not text is sent as its JSON text and a null body is none`() =
        runTest {
            val h = HandlerHarness()

            h.handle(handler, scheduled("https://example.com/", body = obj("a" to JsonPrimitive(1))))
            h.handle(handler, scheduled("https://example.com/", body = JsonPrimitive(5)))
            h.handle(handler, scheduled("https://example.com/", body = JsonNull))
            h.handle(handler, scheduled("https://example.com/", body = JsonPrimitive("")))
            h.handle(handler, scheduled("https://example.com/"))

            assertEquals(listOf("""{"a":1}""", "5", null, "", null), h.http.requests.map { it.body })
        }

    @Test
    fun `a message with no request object rejects as needing a url`() =
        runTest {
            val h = HandlerHarness()

            val missing = h.handle(handler, obj("id" to JsonPrimitive(1)))
            val notAnObject = h.handle(handler, obj("id" to JsonPrimitive(1), "request" to JsonPrimitive("https://example.com/")))

            assertRejected(HostErrorKind.Source, "The request needs a url.", missing)
            assertRejected(HostErrorKind.Source, "The request needs a url.", notAnObject)
            assertEquals(emptyList(), h.http.requests)
        }

    @Test
    fun `a url that is not text rejects as needing a url`() =
        runTest {
            val h = HandlerHarness()

            val number = h.handle(handler, obj("id" to JsonPrimitive(1), "request" to obj("url" to JsonPrimitive(5))))
            val none = h.handle(handler, obj("id" to JsonPrimitive(1), "request" to obj("method" to JsonPrimitive("GET"))))

            assertRejected(HostErrorKind.Source, "The request needs a url.", number)
            assertRejected(HostErrorKind.Source, "The request needs a url.", none)
        }

    @Test
    fun `an address that is not http or https is blocked before the policy the lane and the client`() =
        runTest {
            val h = HandlerHarness()
            val addresses =
                listOf("file:///etc/passwd", "ftp://example.com/", "javascript:alert(1)", "//example.com/", "/relative", "", "about:blank")

            for (address in addresses) {
                assertRejected(HostErrorKind.Blocked, onlyHttp, h.handle(handler, scheduled(address)))
            }

            assertEquals(emptyList(), h.policy.asked)
            assertEquals(emptyList(), h.http.requests)
            assertEquals(0, h.lanes.forSource("ext").acquired)
        }

    @Test
    fun `a host off the allowlist is blocked with its name before the lane and the client`() =
        runTest {
            val h = HandlerHarness(policy = allowing("allowed.example"))

            val reply = h.handle(handler, scheduled("https://blocked.example/probe"))

            assertRejected(HostErrorKind.Blocked, "Host \"blocked.example\" is not on this source's allowed hosts list.", reply)
            assertEquals(emptyList(), h.http.requests)
            assertEquals(0, h.lanes.forSource("ext").acquired)
        }

    @Test
    fun `an allowed host is not rejected by the allowlist`() =
        runTest {
            val h = HandlerHarness(policy = allowing("allowed.example"))

            val reply = h.handle(handler, scheduled("https://allowed.example/probe"))

            assertEquals(JsonPrimitive(200), (reply.resolved() as JsonObject)["status"])
            assertEquals(listOf("https://allowed.example/probe"), h.http.requests.map { it.url })
        }

    @Test
    fun `the host asked about is the destination and never the text before an at sign`() =
        runTest {
            val h = HandlerHarness(policy = allowing("allowed.example"))

            val reply = h.handle(handler, scheduled("https://allowed.example@evil.example/"))

            assertRejected(HostErrorKind.Blocked, "Host \"evil.example\" is not on this source's allowed hosts list.", reply)
            assertEquals(listOf("ext" to "evil.example"), h.policy.asked)
            assertEquals(emptyList(), h.http.requests)
        }

    @Test
    fun `a removed source is not found and never reaches the lane or the client`() =
        runTest {
            val h = HandlerHarness(policy = removedSource())

            val reply = h.handle(handler, scheduled("https://example.com/"))

            assertRejected(HostErrorKind.NotFound, "Ext Source is no longer available.", reply)
            assertEquals(emptyList(), h.http.requests)
            assertEquals(0, h.lanes.forSource("ext").acquired)
        }

    @Test
    fun `a refused request records no known headers`() =
        runTest {
            val h = HandlerHarness(policy = allowing("allowed.example"))

            h.handle(handler, scheduled("https://blocked.example/", headers = mapOf("Authorization" to "Basic abc")))
            h.handle(handler, scheduled("file:///x", headers = mapOf("Authorization" to "Basic abc")))

            assertNull(h.knownHeaders.forOrigin("https://blocked.example"))
        }

    @Test
    fun `the headers a request sent are known for its origin before the send and whatever the status`() =
        runTest {
            lateinit var seenDuringSend: Map<String, String>
            lateinit var h: HandlerHarness
            h =
                HandlerHarness(
                    http =
                        FakeSourceHttpClient {
                            seenDuringSend = h.knownHeaders.forOrigin("https://media.example").orEmpty()
                            FakeSourceHttpClient.ok("no", 500)
                        },
                )

            h.handle(
                handler,
                scheduled("https://MEDIA.example/api", headers = mapOf("Authorization" to "Basic abc", "Accept" to "application/json")),
            )

            assertEquals(mapOf("Authorization" to "Basic abc"), seenDuringSend)
            assertEquals(mapOf("Authorization" to "Basic abc"), h.knownHeaders.forOrigin("https://media.example"))
        }

    @Test
    fun `a request with only shape headers keeps the earlier set and a later set replaces it`() =
        runTest {
            val h = HandlerHarness()

            h.handle(handler, scheduled("https://media.example/a", headers = mapOf("Authorization" to "one")))
            h.handle(handler, scheduled("https://media.example/b", headers = mapOf("Accept" to "application/json", "Content-Type" to "x")))
            assertEquals(mapOf("Authorization" to "one"), h.knownHeaders.forOrigin("https://media.example"))

            h.handle(handler, scheduled("https://media.example/c", headers = mapOf("X-Token" to "two")))
            assertEquals(mapOf("X-Token" to "two"), h.knownHeaders.forOrigin("https://media.example"))
        }

    @Test
    fun `a failure to reach the site rejects as source with the message`() =
        runTest {
            val h =
                HandlerHarness(http = FakeSourceHttpClient { FakeSourceHttpClient.unreachable("Could not reach example.com: timed out") })

            val reply = h.handle(handler, scheduled("https://example.com/"))

            assertRejected(HostErrorKind.Source, "Could not reach example.com: timed out", reply)
        }

    @Test
    fun `a failure that is not a challenge rejects as source whatever its type`() =
        runTest {
            for (error in listOf(AppError.Parse("p"), AppError.Blocked("b"), AppError.NotFound("n"), AppError.Storage("s"))) {
                val h = HandlerHarness(http = FakeSourceHttpClient { Outcome.Failure(error) })

                assertRejected(HostErrorKind.Source, error.message, h.handle(handler, scheduled("https://example.com/")))
            }
        }

    @Test
    fun `a security check rejects as challenge with the origin of the address the policy allowed`() =
        runTest {
            val h =
                HandlerHarness(
                    http = FakeSourceHttpClient { Outcome.Failure(AppError.Challenge("https://other.example", "Could not load.")) },
                )

            val reply = h.handle(handler, scheduled("HTTPS://Allowed.Example:8443/Path?q=1"))

            assertRejected(HostErrorKind.Challenge, "Could not load.", reply, origin = "https://allowed.example:8443")
        }

    @Test
    fun `a request takes its slot on the lane of its source and marks it recovered`() =
        runTest {
            val h = HandlerHarness()

            h.handle(handler, scheduled("https://example.com/"))

            val lane = h.lanes.forSource("ext")
            assertEquals(1, lane.acquired)
            assertEquals(1, lane.recoveries)
            assertEquals(0, h.lanes.forSource("other").acquired)
        }

    @Test
    fun `a failed send does not mark the lane recovered`() =
        runTest {
            val h = HandlerHarness(http = FakeSourceHttpClient { FakeSourceHttpClient.unreachable() })

            h.handle(handler, scheduled("https://example.com/"))

            assertEquals(1, h.lanes.forSource("ext").acquired)
            assertEquals(0, h.lanes.forSource("ext").recoveries)
        }

    @Test
    fun `a client that throws is answered with a rejection and a warning`() =
        runTest {
            val h = HandlerHarness(http = FakeSourceHttpClient { error("connection lost") })

            val reply = h.handle(handler, scheduled("https://example.com/"))

            assertRejected(HostErrorKind.Source, "The app could not complete the request.", reply)
            val entry = h.log.entries.single()
            assertEquals(LogLevel.Warning, entry.level)
            assertTrue("connection lost" in entry.message && "request" in entry.message)
        }

    @Test
    fun `cancelling the handler is not swallowed`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val h =
                HandlerHarness(
                    http =
                        FakeSourceHttpClient {
                            gate.await()
                            FakeSourceHttpClient.ok("")
                        },
                )
            var reply: HostReply? = null
            val job = launch { reply = h.handle(handler, scheduled("https://example.com/")) }
            runCurrent()

            job.cancel()
            runCurrent()

            assertTrue(job.isCancelled)
            assertNull(reply)
        }
}
