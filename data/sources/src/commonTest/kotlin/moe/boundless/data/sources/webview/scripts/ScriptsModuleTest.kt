package moe.boundless.data.sources.webview.scripts

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.testing.FakeClock
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.core.webview.ChallengeSolver
import moe.boundless.core.webview.ScriptResult
import moe.boundless.core.webview.WebViewHostRegistry
import moe.boundless.data.sources.fakes.FakeChallengeSolver
import moe.boundless.data.sources.webview.BrowserVerifier
import moe.boundless.data.sources.webview.WebViewScripts
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.time.Clock

/** The scripts module resolves both contracts out of what the other modules bind, and each is one instance. */
@OptIn(ExperimentalCoroutinesApi::class)
class ScriptsModuleTest {
    private val solver = FakeChallengeSolver()
    private val spy = SpyWebViewHost()

    private fun app() =
        koinApplication {
            modules(
                module {
                    single<DispatcherProvider> { ScriptsTestDispatchers(Dispatchers.Unconfined) }
                    single<ErrorLog> { InMemoryErrorLog() }
                    single<Clock> { FakeClock() }
                    single { WebViewHostRegistry().also { it.host = spy } }
                    single<ChallengeSolver> { solver }
                },
                webViewScriptsModule,
            )
        }

    @Test
    fun `the contracts resolve to the real classes`() {
        val app = app()

        assertIs<WebViewScriptRunner>(app.koin.get<WebViewScripts>())
        assertIs<BrowserVerificationCoordinator>(app.koin.get<BrowserVerifier>())
        app.close()
    }

    @Test
    fun `each of them is a single instance`() {
        val app = app()

        assertSame(app.koin.get<WebViewScripts>(), app.koin.get<WebViewScripts>())
        assertSame(app.koin.get<BrowserVerifier>(), app.koin.get<BrowserVerifier>())
        app.close()
    }

    @Test
    fun `the runner runs on the installed host and hands it the solver`() =
        runTest {
            val app = app()
            val call = app.koin.get<WebViewScripts>()

            val answered = async { call.run(webScript()) }
            runCurrent()

            assertSame(solver, spy.solvers.single())
            spy.inner.finishScript(0, ScriptResult.Value("1"))
            assertEquals(ScriptResult.Value("1"), answered.await())
            app.close()
        }
}
