package moe.boundless.data.sources.engine.host

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.common.Outcome
import moe.boundless.data.sources.engine.HostErrorKind
import moe.boundless.data.sources.engine.HostReply
import moe.boundless.data.sources.fakes.FakeSourceHttpClient
import moe.boundless.data.sources.http.SourceRequest
import moe.boundless.data.sources.http.SourceResponse
import kotlin.test.Test
import kotlin.test.assertEquals

/** The throttle loop of `schedule`: a 429 is waited out and retried before the source sees it. */
class RequestHandlerPacingTest {
    private val handler = RequestHandler()

    private fun throttled(retryAfter: String? = "0") =
        Outcome.Success(
            SourceResponse(
                429,
                retryAfter
                    ?.let {
                        mapOf("retry-after" to it)
                    }.orEmpty(),
                "slow down",
            ),
        )

    private fun statusOf(reply: HostReply) = (reply.resolved() as JsonObject)["status"]

    @Test
    fun `a 429 is backed off and retried until it clears`() =
        runTest {
            var calls = 0
            val h = HandlerHarness(http = FakeSourceHttpClient { if (++calls < 3) throttled() else FakeSourceHttpClient.ok("ok") })

            val reply = h.handle(handler, scheduled("https://example.com/p3"))

            val lane = h.lanes.forSource("ext")
            assertEquals(JsonPrimitive(200), statusOf(reply))
            assertEquals(3, h.http.requests.size)
            assertEquals(listOf<String?>("0", "0"), lane.backOffs)
            assertEquals(3, lane.acquired)
            assertEquals(1, lane.recoveries)
        }

    @Test
    fun `a site that keeps refusing hands the 429 back after three retries`() =
        runTest {
            val h = HandlerHarness(http = FakeSourceHttpClient { throttled() })

            val reply = h.handle(handler, scheduled("https://example.com/p1"))

            val lane = h.lanes.forSource("ext")
            assertEquals(JsonPrimitive(429), statusOf(reply))
            assertEquals(4, h.http.requests.size)
            assertEquals(4, lane.backOffs.size)
            assertEquals(4, lane.acquired)
            assertEquals(0, lane.recoveries)
        }

    @Test
    fun `every retry sends the same request`() =
        runTest {
            val h = HandlerHarness(http = FakeSourceHttpClient { throttled() })

            h.handle(handler, scheduled("https://example.com/p1", method = "POST", body = JsonPrimitive("b")))

            val expected = SourceRequest("POST", "https://example.com/p1", body = "b")
            assertEquals(List(4) { expected }, h.http.requests)
        }

    @Test
    fun `a 503 with Retry After is a throttle and a 503 without it is not`() =
        runTest {
            val withHeader =
                HandlerHarness(http = FakeSourceHttpClient { Outcome.Success(SourceResponse(503, mapOf("retry-after" to "5"), "")) })
            val without = HandlerHarness(http = FakeSourceHttpClient { FakeSourceHttpClient.ok("", 503) })

            withHeader.handle(handler, scheduled("https://example.com/"))
            without.handle(handler, scheduled("https://example.com/"))

            assertEquals(4, withHeader.http.requests.size)
            assertEquals(listOf<String?>("5", "5", "5", "5"), withHeader.lanes.forSource("ext").backOffs)
            assertEquals(1, without.http.requests.size)
            assertEquals(1, without.lanes.forSource("ext").recoveries)
        }

    @Test
    fun `a throttle reply without Retry After backs off with no text`() =
        runTest {
            var calls = 0
            val h =
                HandlerHarness(
                    http =
                        FakeSourceHttpClient {
                            if (++calls <
                                2
                            ) {
                                throttled(retryAfter = null)
                            } else {
                                FakeSourceHttpClient.ok("")
                            }
                        },
                )

            h.handle(handler, scheduled("https://example.com/"))

            assertEquals(listOf<String?>(null), h.lanes.forSource("ext").backOffs)
        }

    @Test
    fun `each throttle reply passes its own Retry After to the lane`() =
        runTest {
            val advice = listOf("7", "Wed, 21 Oct 2026 07:28:00 GMT")
            var calls = 0
            val h =
                HandlerHarness(
                    http =
                        FakeSourceHttpClient {
                            advice.getOrNull(calls++)?.let { throttled(it) }
                                ?: FakeSourceHttpClient.ok("")
                        },
                )

            h.handle(handler, scheduled("https://example.com/"))

            assertEquals(listOf<String?>("7", "Wed, 21 Oct 2026 07:28:00 GMT"), h.lanes.forSource("ext").backOffs)
        }

    @Test
    fun `a failure between retries is handed over at once`() =
        runTest {
            var calls = 0
            val h =
                HandlerHarness(
                    http =
                        FakeSourceHttpClient {
                            if (++calls <
                                2
                            ) {
                                throttled()
                            } else {
                                FakeSourceHttpClient.unreachable("gone")
                            }
                        },
                )

            val reply = h.handle(handler, scheduled("https://example.com/"))

            assertRejected(HostErrorKind.Source, "gone", reply)
            assertEquals(2, h.http.requests.size)
            assertEquals(0, h.lanes.forSource("ext").recoveries)
        }

    @Test
    fun `the lane of one source is not touched by another`() =
        runTest {
            val h = HandlerHarness(http = FakeSourceHttpClient { throttled() })
            val other = HandlerHarness(lanes = h.lanes, sourceId = "other")

            h.handle(handler, scheduled("https://example.com/"))
            other.handle(handler, scheduled("https://example.com/"))

            assertEquals(
                4,
                h.lanes
                    .forSource("ext")
                    .backOffs.size,
            )
            assertEquals(
                0,
                h.lanes
                    .forSource("other")
                    .backOffs.size,
            )
            assertEquals(1, h.lanes.forSource("other").recoveries)
        }

    @Test
    fun `what each send spent is added to the engine's ledger`() =
        runTest {
            var calls = 0
            val h =
                HandlerHarness(
                    http =
                        FakeSourceHttpClient { request ->
                            request.trace?.let {
                                it.networkMillis = 120
                                it.gateMillis = 30
                                it.checkMillis = 7
                            }
                            if (++calls == 1) throttled() else FakeSourceHttpClient.ok("ok")
                        },
                )

            h.handle(handler, scheduled("https://example.com/ledger"))

            val spent = h.context.ledger.read()
            assertEquals(2, spent.requests)
            assertEquals(1, spent.throttled)
            assertEquals(240, spent.networkMillis)
            assertEquals(60, spent.gateMillis)
            assertEquals(14, spent.checkMillis)
        }
}
