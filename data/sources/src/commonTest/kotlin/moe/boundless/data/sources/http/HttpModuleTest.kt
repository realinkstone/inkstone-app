package moe.boundless.data.sources.http

import moe.boundless.core.common.ErrorLog
import moe.boundless.core.network.HttpTransport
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
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.time.Clock

class HttpModuleTest {
    private fun app() =
        koinApplication {
            modules(
                sourceHttpModule,
                module {
                    single<HttpTransport> { FakeHttpTransport() }
                    single<ChallengeSessionStore> { FakeChallengeSessionStore() }
                    single<ChallengeSolver> { ScriptedSolver() }
                    single { WebViewHostRegistry() }
                    single<ErrorLog> { InMemoryErrorLog() }
                    single<Clock> { FakeClock() }
                },
            )
        }

    @Test
    fun `the module binds the source http client`() {
        val app = app()

        assertIs<DefaultSourceHttpClient>(app.koin.get<SourceHttpClient>())
        app.close()
    }

    @Test
    fun `the engine and a screen get the same lanes instance`() {
        val app = app()

        assertSame(app.koin.get<RateLanes>(), app.koin.get<RateLaneStatuses>())
        app.close()
    }

    @Test
    fun `the lane a screen reads is the lane the engine paces on`() {
        val app = app()

        app.koin
            .get<RateLanes>()
            .forSource("paced")
            .backOff("10")

        assertSame(app.koin.get<RateLanes>().forSource("paced"), app.koin.get<RateLaneStatuses>().statusOf("paced"))
        app.close()
    }

    @Test
    fun `the client is a single instance`() {
        val app = app()

        assertSame(app.koin.get<SourceHttpClient>(), app.koin.get<SourceHttpClient>())
        app.close()
    }
}
