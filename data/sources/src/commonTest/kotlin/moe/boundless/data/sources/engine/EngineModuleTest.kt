package moe.boundless.data.sources.engine

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.Outcome
import moe.boundless.core.js.JsRuntimeFactory
import moe.boundless.core.testing.FakeClock
import moe.boundless.core.testing.FakeJsRuntime
import moe.boundless.core.testing.FakeJsRuntimeFactory
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.sources.descramble.ImageDescrambler
import moe.boundless.data.sources.engine.declarative.DispatchingEngineLoader
import moe.boundless.data.sources.fakes.FakeBrowserVerifier
import moe.boundless.data.sources.fakes.FakeHostPolicy
import moe.boundless.data.sources.fakes.FakeImageDescrambler
import moe.boundless.data.sources.fakes.FakeRateLanes
import moe.boundless.data.sources.fakes.FakeSourceHttpClient
import moe.boundless.data.sources.fakes.FakeSourceStateStore
import moe.boundless.data.sources.fakes.FakeWebViewScripts
import moe.boundless.data.sources.http.RateLanes
import moe.boundless.data.sources.http.SourceHttpClient
import moe.boundless.data.sources.state.SourceStateStore
import moe.boundless.data.sources.webview.BrowserVerifier
import moe.boundless.data.sources.webview.WebViewScripts
import org.koin.core.Koin
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.time.Clock

/** The engine module wires a loader out of what the other modules bind. */
@OptIn(ExperimentalCoroutinesApi::class)
class EngineModuleTest {
    /**
     * Runs [block] against a container made of fakes and the engine module, then closes it. The module is one shared value,
     * so its single instances stay with it until the container that made them is closed.
     */
    private suspend fun TestScope.withContainer(
        errorLog: InMemoryErrorLog,
        block: suspend (Koin) -> Unit,
    ) {
        val app =
            koinApplication {
                modules(
                    module {
                        single<SourceHttpClient> { FakeSourceHttpClient() }
                        single<RateLanes> { FakeRateLanes() }
                        single<SourceStateStore> { FakeSourceStateStore() }
                        single<ImageDescrambler> { FakeImageDescrambler() }
                        single<WebViewScripts> { FakeWebViewScripts() }
                        single<BrowserVerifier> { FakeBrowserVerifier() }
                        single<HostPolicy> { FakeHostPolicy() }
                        single<ErrorLog> { errorLog }
                        single<JsRuntimeFactory> { FakeJsRuntimeFactory { FakeJsRuntime(ScriptedJs()::respond) } }
                        single<DispatcherProvider> { SingleDispatcher(StandardTestDispatcher(testScheduler)) }
                        single<Clock> { FakeClock() }
                    },
                    engineModule,
                )
            }
        try {
            block(app.koin)
        } finally {
            app.close()
        }
    }

    @Test
    fun `the module builds a loader that loads a source`() =
        runTest {
            withContainer(InMemoryErrorLog()) { koin ->
                val loader = koin.get<SourceEngineLoader>()

                assertIs<DispatchingEngineLoader>(loader)
                assertIs<Outcome.Success<SourceEngine>>(loader.load(sourceSpec()))
            }
        }

    @Test
    fun `the loader and the host services are single instances`() =
        runTest {
            withContainer(InMemoryErrorLog()) { koin ->
                assertSame(koin.get<SourceEngineLoader>(), koin.get<SourceEngineLoader>())
                assertSame(koin.get<HostServices>(), koin.get<HostServices>())
            }
        }

    @Test
    fun `the host services carry the bindings of the other modules`() =
        runTest {
            val errorLog = InMemoryErrorLog()
            withContainer(errorLog) { koin ->
                val services = koin.get<HostServices>()

                assertSame(errorLog, services.errorLog)
                assertSame(koin.get<SourceHttpClient>(), services.http)
                assertSame(koin.get<RateLanes>(), services.rateLanes)
                assertSame(koin.get<SourceStateStore>(), services.stateStore)
                assertSame(koin.get<HostPolicy>(), services.hostPolicy)
            }
        }
}
