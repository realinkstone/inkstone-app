package moe.boundless.data.sources.engine.host

import moe.boundless.core.common.Outcome
import moe.boundless.data.sources.engine.realTime
import moe.boundless.data.sources.fakes.FakeSourceHttpClient
import moe.boundless.data.sources.http.SourceResponse
import kotlin.test.Test
import kotlin.test.assertEquals

/** `rateLimit` and the throttle loop through a real script: the cases of `source_rate_limiter_test.dart` that the handlers own. */
class HandlersEndToEndPacingTest {
    private suspend fun statuses(h: HandlerEngineHarness): String =
        h
            .loadOk()
            .call("paced", emptyList())
            .field("statuses")
            .toString()

    @Test
    fun `the limit a source declares reaches the lane of the source and every request takes a slot`() =
        realTime {
            val h = HandlerEngineHarness(http = FakeSourceHttpClient { FakeSourceHttpClient.ok("ok") })

            assertEquals("[200,200,200,200]", statuses(h))

            val lane = h.lanes.forSource("test-source")
            assertEquals(listOf<Pair<Double?, Double?>>(20.0 to null), lane.configured)
            assertEquals(4, lane.acquired)
            assertEquals(4, lane.recoveries)
        }

    @Test
    fun `a source that declares no limit configures nothing`() =
        realTime {
            val h = HandlerEngineHarness()

            h.loadOk().call("askStatus", listOf(text("https://example.com/")))

            assertEquals(emptyList(), h.lanes.forSource("test-source").configured)
        }

    @Test
    fun `a 429 is waited out and retried instead of reaching the source`() =
        realTime {
            val tries = mutableMapOf<String, Int>()
            val http =
                FakeSourceHttpClient { request ->
                    val n = (tries[request.url] ?: 0) + 1
                    tries[request.url] = n
                    if (request.url.endsWith("/p3") && n < 3) {
                        Outcome.Success(SourceResponse(429, mapOf("retry-after" to "0"), "slow down"))
                    } else {
                        FakeSourceHttpClient.ok("ok")
                    }
                }
            val h = HandlerEngineHarness(http = http)

            assertEquals("[200,200,200,200]", statuses(h))

            assertEquals(3, tries["https://example.com/p3"])
            assertEquals(listOf<String?>("0", "0"), h.lanes.forSource("test-source").backOffs)
        }

    @Test
    fun `a site that keeps refusing hands the 429 back after the retries`() =
        realTime {
            var calls = 0
            val http =
                FakeSourceHttpClient { request ->
                    if (request.url.endsWith("/p1")) {
                        calls++
                        Outcome.Success(SourceResponse(429, mapOf("retry-after" to "0"), "no"))
                    } else {
                        FakeSourceHttpClient.ok("ok")
                    }
                }
            val h = HandlerEngineHarness(http = http)

            assertEquals("[429,200,200,200]", statuses(h))

            assertEquals(4, calls)
            assertEquals(
                4,
                h.lanes
                    .forSource("test-source")
                    .backOffs.size,
            )
        }
}
