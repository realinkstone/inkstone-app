package moe.boundless.data.sources.engine.host

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import moe.boundless.core.testing.FakeClock
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.sources.engine.HostContext
import moe.boundless.data.sources.engine.HostServices
import moe.boundless.data.sources.engine.KnownHeaders
import moe.boundless.data.sources.fakes.FakeBrowserVerifier
import moe.boundless.data.sources.fakes.FakeHostPolicy
import moe.boundless.data.sources.fakes.FakeImageDescrambler
import moe.boundless.data.sources.fakes.FakeSourceHttpClient
import moe.boundless.data.sources.fakes.FakeSourceStateStore
import moe.boundless.data.sources.fakes.FakeWebViewScripts
import moe.boundless.data.sources.http.DefaultRateLanes
import moe.boundless.data.sources.http.SourceResponse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/** A throttle reply to one source's request holds back the next source's request to the same site. */
@OptIn(ExperimentalCoroutinesApi::class)
class RequestHandlerOriginTest {
    private val clock = FakeClock()
    private val lanes = DefaultRateLanes(clock)
    private val handler = RequestHandler()

    private fun contextOf(
        sourceId: String,
        http: FakeSourceHttpClient,
    ) = HostContext(
        sourceId = sourceId,
        sourceName = sourceId,
        services =
            HostServices(
                http = http,
                rateLanes = lanes,
                stateStore = FakeSourceStateStore(),
                descrambler = FakeImageDescrambler(),
                scripts = FakeWebViewScripts(),
                verifier = FakeBrowserVerifier(),
                hostPolicy = FakeHostPolicy(),
                errorLog = InMemoryErrorLog(),
            ),
        knownHeaders = KnownHeaders(),
    )

    @Test
    fun `a throttled source pauses the origin and a second source waits for it`() =
        runTest {
            var calls = 0
            val hit =
                contextOf(
                    "hit",
                    FakeSourceHttpClient {
                        if (++calls ==
                            1
                        ) {
                            Outcome.Success(SourceResponse(429, mapOf("retry-after" to "10"), ""))
                        } else {
                            FakeSourceHttpClient.ok("ok")
                        }
                    },
                )
            val other = contextOf("other", FakeSourceHttpClient { FakeSourceHttpClient.ok("ok") })

            handler.handle(scheduled("https://example.com/a"), hit)
            assertNotNull(lanes.originPausedUntil("https://example.com"))
            val before = testScheduler.currentTime
            handler.handle(scheduled("https://example.com/b"), other)

            assertTrue(testScheduler.currentTime - before >= 10.seconds.inWholeMilliseconds)
            assertEquals(0, lanes.statusOf("other").strikes)
        }
}
