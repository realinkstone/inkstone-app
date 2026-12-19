package moe.boundless.data.sources.http

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import moe.boundless.core.testing.FakeHttpTransport
import moe.boundless.core.webview.ChallengeResult
import moe.boundless.data.sources.SourceLimits
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What a request's trace says about where its time went, on real threads and real time. */
class SourceHttpTraceTest {
    @Test
    fun `a request counts its time in the transport`() =
        runBlocking {
            val h =
                HttpHarness {
                    delay(120)
                    FakeHttpTransport.ok("hello")
                }
            val request = SourceRequest("GET", "https://example.com/a")
            request.trace = RequestTrace()

            h.client.send(request)

            val trace = checkNotNull(request.trace)
            assertTrue(trace.networkMillis in 100..1_000, "network ${trace.networkMillis}")
            assertEquals(0L, trace.checkMillis)
        }

    @Test
    fun `a request that waits for one of the site's slots counts the wait`() =
        runBlocking {
            val h =
                HttpHarness {
                    delay(150)
                    FakeHttpTransport.ok("hello")
                }
            val traces = List(SourceLimits.MAX_CONCURRENT_PER_ORIGIN + 2) { RequestTrace() }

            traces
                .mapIndexed { index, trace ->
                    async {
                        val request = SourceRequest("GET", "https://example.com/p$index")
                        request.trace = trace
                        h.client.send(request)
                    }
                }.awaitAll()

            val waited = traces.count { it.gateMillis >= 100 }
            assertEquals(2, waited, "the two requests past the cap wait for a slot: ${traces.map { it.gateMillis }}")
            assertTrue(traces.all { it.networkMillis >= 100 })
        }

    @Test
    fun `a request counts the time a security check took`() =
        runBlocking {
            var asked = 0
            val h =
                HttpHarness {
                    asked += 1
                    if (asked ==
                        1
                    ) {
                        FakeHttpTransport.ok("<title>Just a moment...</title>", 403)
                    } else {
                        FakeHttpTransport.ok("<html>real page</html>")
                    }
                }
            val request = SourceRequest("GET", "https://example.com/a")
            request.trace = RequestTrace()
            h.solver.respond = {
                Thread.sleep(150)
                ChallengeResult(solved = true, html = "<html>real page, long enough to be one</html>")
            }

            h.client.send(request)

            val trace = checkNotNull(request.trace)
            assertTrue(trace.checkMillis in 120..2_000, "check ${trace.checkMillis}")
        }

    @Test
    fun `a request nobody traces runs as before`() =
        runBlocking {
            val h = HttpHarness { FakeHttpTransport.ok("hello") }

            val outcome = h.client.send(SourceRequest("GET", "https://example.com/a"))

            assertTrue(outcome is moe.boundless.core.common.Outcome.Success)
        }
}
