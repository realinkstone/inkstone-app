package moe.boundless.data.sources.webview.challenge

import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.database.createInMemoryDriver
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.security.SecretStore
import moe.boundless.core.testing.FakeClock
import moe.boundless.core.testing.FakeHttpTransport
import moe.boundless.core.testing.FakeSecretStore
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.core.webview.ChallengeSolver
import moe.boundless.core.webview.WebViewHostRegistry
import moe.boundless.data.sources.fakes.FakeSourceHttpClient
import moe.boundless.data.sources.http.DefaultSourceHttpClient
import moe.boundless.data.sources.http.SourceHttpClient
import moe.boundless.data.sources.http.sourceHttpModule
import moe.boundless.data.sources.webview.ChallengeSessionStore
import moe.boundless.data.sources.webview.SourceSessions
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.time.Clock

/** The challenge module resolves every contract it provides out of what the other modules bind. */
class ChallengeModuleTest {
    private val sharedBindings =
        module {
            single { BoundlessDatabase(createInMemoryDriver()) }
            single<SecretStore> { FakeSecretStore() }
            single<DispatcherProvider> { UnconfinedDispatchers }
            single<ErrorLog> { InMemoryErrorLog() }
            single<Clock> { FakeClock() }
            single { WebViewHostRegistry() }
        }

    @Test
    fun `the store the solver and the sessions resolve to the real classes`() {
        val app =
            koinApplication {
                modules(sharedBindings, module { single<SourceHttpClient> { FakeSourceHttpClient() } }, webViewChallengeModule)
            }

        assertIs<SqlChallengeSessionStore>(app.koin.get<ChallengeSessionStore>())
        assertIs<ChallengeCoordinator>(app.koin.get<ChallengeSolver>())
        assertIs<DefaultSourceSessions>(app.koin.get<SourceSessions>())
        app.close()
    }

    @Test
    fun `each of them is a single instance`() {
        val app =
            koinApplication {
                modules(sharedBindings, module { single<SourceHttpClient> { FakeSourceHttpClient() } }, webViewChallengeModule)
            }

        assertSame(app.koin.get<ChallengeSessionStore>(), app.koin.get<ChallengeSessionStore>())
        assertSame(app.koin.get<ChallengeSolver>(), app.koin.get<ChallengeSolver>())
        assertSame(app.koin.get<SourceSessions>(), app.koin.get<SourceSessions>())
        assertSame(app.koin.get<RetryOfferPolicy>(), app.koin.get<RetryOfferPolicy>())
        app.close()
    }

    @Test
    fun `the http client gets the solver and the store from this module`() {
        val app =
            koinApplication {
                modules(
                    sharedBindings,
                    module { single<HttpTransport> { FakeHttpTransport() } },
                    sourceHttpModule,
                    webViewChallengeModule,
                )
            }

        assertIs<DefaultSourceHttpClient>(app.koin.get<SourceHttpClient>())
        assertIs<DefaultSourceSessions>(app.koin.get<SourceSessions>())
        app.close()
    }
}
