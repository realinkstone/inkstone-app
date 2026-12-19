package moe.boundless.data.sources.http

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.Outcome
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.network.TransportRequest
import moe.boundless.core.network.TransportResponse
import moe.boundless.core.testing.FakeClock
import moe.boundless.core.testing.FakeHttpTransport
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.core.webview.ChallengeSolver
import moe.boundless.core.webview.WebViewHostRegistry
import moe.boundless.data.sources.fakes.FakeChallengeSessionStore
import moe.boundless.data.sources.webview.ChallengeSessionStore
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock

class ResponseCacheInvalidatorTest {
    private class CountingTransport : HttpTransport {
        var calls = 0
            private set

        override suspend fun execute(request: TransportRequest): Outcome<TransportResponse> {
            calls += 1
            return FakeHttpTransport.ok("body")
        }

        override fun recycleConnections() = Unit
    }

    @Test
    fun `invalidating through the bound seam makes the next request go to the network`() =
        runTest {
            val transport = CountingTransport()
            val app =
                koinApplication {
                    modules(
                        sourceHttpModule,
                        module {
                            single<HttpTransport> { transport }
                            single<ChallengeSessionStore> { FakeChallengeSessionStore() }
                            single<ChallengeSolver> { ScriptedSolver() }
                            single { WebViewHostRegistry() }
                            single<ErrorLog> { InMemoryErrorLog() }
                            single<Clock> { FakeClock() }
                        },
                    )
                }
            val client = app.koin.get<SourceHttpClient>()
            val request = SourceRequest(method = "GET", url = "https://example.com/feed")

            client.send(request)
            client.send(request)
            assertEquals(1, transport.calls)
            app.koin.get<ResponseCacheInvalidator>().invalidateAll()
            client.send(request)

            assertEquals(2, transport.calls)
            app.close()
        }
}
