package moe.boundless.data.sources.engine.policy

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.sources.descramble.ImageDescrambler
import moe.boundless.data.sources.engine.HostAccess
import moe.boundless.data.sources.engine.HostPolicy
import moe.boundless.data.sources.engine.HostServices
import moe.boundless.data.sources.engine.engineModule
import moe.boundless.data.sources.fakes.FakeBrowserVerifier
import moe.boundless.data.sources.fakes.FakeImageDescrambler
import moe.boundless.data.sources.fakes.FakeInstalledSourceStore
import moe.boundless.data.sources.fakes.FakeRateLanes
import moe.boundless.data.sources.fakes.FakeSourceHttpClient
import moe.boundless.data.sources.fakes.FakeSourceStateStore
import moe.boundless.data.sources.fakes.FakeWebViewScripts
import moe.boundless.data.sources.fakes.installedSource
import moe.boundless.data.sources.http.RateLanes
import moe.boundless.data.sources.http.SourceHttpClient
import moe.boundless.data.sources.state.ImmediateDispatchers
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.data.sources.state.SourceStateStore
import moe.boundless.data.sources.webview.BrowserVerifier
import moe.boundless.data.sources.webview.WebViewScripts
import org.koin.core.Koin
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The module binds the real policy out of the installed source repository and the error log. */
class HostPolicyModuleTest {
    /** Runs [block] against a container made of the two bindings and the module, then closes it. */
    private suspend fun withContainer(
        store: InstalledSourceRepository,
        errorLog: ErrorLog = InMemoryErrorLog(),
        block: suspend (Koin) -> Unit,
    ) {
        val app =
            koinApplication {
                modules(
                    module {
                        single<InstalledSourceRepository> { store }
                        single<ErrorLog> { errorLog }
                        single<DispatcherProvider> { ImmediateDispatchers }
                    },
                    installedHostPolicyModule,
                )
            }
        try {
            block(app.koin)
        } finally {
            app.close()
        }
    }

    @Test
    fun `the module binds the real policy as a single instance`() =
        runTest {
            withContainer(FakeInstalledSourceStore()) { koin ->
                assertIs<InstalledSourceHostPolicy>(koin.get<HostPolicy>())
                assertSame(koin.get<HostPolicy>(), koin.get<HostPolicy>())
            }
        }

    @Test
    fun `the bound policy reads the installed sources fresh`() =
        runTest {
            val store = FakeInstalledSourceStore()
            store.upsert(installedSource(id = "ext", hosts = listOf("allowed.example")), "code")
            withContainer(store) { koin ->
                val policy = koin.get<HostPolicy>()
                assertEquals(HostAccess.HostNotAllowed, policy.check("ext", "other.example"))

                store.setAllowAllHosts("ext", true)

                assertEquals(HostAccess.Allowed, policy.check("ext", "other.example"))
                store.delete("ext")
                assertEquals(HostAccess.SourceNotInstalled, policy.check("ext", "other.example"))
            }
        }

    @Test
    fun `the bound policy logs to the bound error log`() =
        runTest {
            val errorLog = InMemoryErrorLog()
            val failing =
                ObservedRepository(FakeInstalledSourceStore()).apply {
                    failure = IllegalStateException("database is locked")
                    listFails = true
                }
            withContainer(failing, errorLog) { koin ->
                assertEquals(HostAccess.HostNotAllowed, koin.get<HostPolicy>().check("ext", "allowed.example"))
            }

            assertEquals(LogLevel.Warning, errorLog.entries.single().level)
            assertTrue("database is locked" in errorLog.entries.single().message)
        }

    @Test
    fun `the engine module hands the real policy to the host services`() =
        runTest {
            val app =
                koinApplication {
                    modules(
                        module {
                            single<InstalledSourceRepository> { FakeInstalledSourceStore() }
                            single<ErrorLog> { InMemoryErrorLog() }
                            single<DispatcherProvider> { ImmediateDispatchers }
                            single<SourceHttpClient> { FakeSourceHttpClient() }
                            single<RateLanes> { FakeRateLanes() }
                            single<SourceStateStore> { FakeSourceStateStore() }
                            single<ImageDescrambler> { FakeImageDescrambler() }
                            single<WebViewScripts> { FakeWebViewScripts() }
                            single<BrowserVerifier> { FakeBrowserVerifier() }
                        },
                        engineModule,
                        installedHostPolicyModule,
                    )
                }
            try {
                val policy = app.koin.get<HostPolicy>()

                assertIs<InstalledSourceHostPolicy>(policy)
                assertSame(policy, app.koin.get<HostServices>().hostPolicy)
            } finally {
                app.close()
            }
        }
}
