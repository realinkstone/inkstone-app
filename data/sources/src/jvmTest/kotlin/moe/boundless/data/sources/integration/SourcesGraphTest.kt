package moe.boundless.data.sources.integration

import moe.boundless.core.js.JsRuntimeFactory
import moe.boundless.core.network.HttpFetcher
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.security.SecretStore
import moe.boundless.core.webview.ChallengeSolver
import moe.boundless.core.webview.WebViewHostRegistry
import moe.boundless.data.sources.SavedRepoRepository
import moe.boundless.data.sources.SourceCatalogRepository
import moe.boundless.data.sources.descramble.ImageDescrambler
import moe.boundless.data.sources.engine.HostPolicy
import moe.boundless.data.sources.engine.SourceEngineLoader
import moe.boundless.data.sources.engine.SourceEngineSpec
import moe.boundless.data.sources.engine.policy.InstalledSourceHostPolicy
import moe.boundless.data.sources.engine.realTime
import moe.boundless.data.sources.http.DefaultRateLanes
import moe.boundless.data.sources.http.RateLaneStatuses
import moe.boundless.data.sources.http.RateLanes
import moe.boundless.data.sources.http.SourceHttpClient
import moe.boundless.data.sources.install.DefaultSourceInstaller
import moe.boundless.data.sources.install.RestrictedContentGate
import moe.boundless.data.sources.install.SourceInstaller
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.data.sources.runtime.TracedSourceRuntime
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.data.sources.state.InstalledSourceStore
import moe.boundless.data.sources.state.SourceSettingsRepository
import moe.boundless.data.sources.state.SourceStateStore
import moe.boundless.data.sources.webview.BrowserVerifier
import moe.boundless.data.sources.webview.ChallengeSessionStore
import moe.boundless.data.sources.webview.SourceSessions
import moe.boundless.data.sources.webview.WebViewScripts
import moe.boundless.data.sources.webview.challenge.DefaultSourceSessions
import moe.boundless.data.sources.webview.challenge.RetryOfferPolicy
import org.koin.core.Koin
import org.koin.dsl.koinApplication
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame

/**
 * The whole graph of a composition root, with the app's own network modules and no replacement at all: every contract the
 * source engine needs resolves out of the modules the roots list, so a missing or mistyped binding fails here and not at
 * the first screen.
 */
class SourcesGraphTest {
    private fun withGraph(block: suspend (Koin) -> Unit) =
        realTime {
            val app = koinApplication { modules(sourcesCompositionRoot(realNetworkModules())) }
            try {
                block(app.koin)
            } finally {
                app.close()
            }
        }

    @Test
    fun `the runtime the installer the sessions the lane statuses and the host policy resolve`() =
        withGraph { koin ->
            assertIs<TracedSourceRuntime>(koin.get<SourceRuntime>())
            assertIs<DefaultSourceInstaller>(koin.get<SourceInstaller>())
            assertIs<DefaultSourceSessions>(koin.get<SourceSessions>())
            assertIs<DefaultRateLanes>(koin.get<RateLaneStatuses>())
            assertIs<InstalledSourceHostPolicy>(koin.get<HostPolicy>())
        }

    @Test
    fun `every contract a screen or the engine reads resolves`() =
        withGraph { koin ->
            koin.get<SourceCatalogRepository>()
            koin.get<SavedRepoRepository>()
            koin.get<InstalledSourceRepository>()
            koin.get<SourceSettingsRepository>()
            koin.get<SourceStateStore>()
            koin.get<RestrictedContentGate>()
            koin.get<RetryOfferPolicy>()
            koin.get<SourceHttpClient>()
            koin.get<ChallengeSessionStore>()
            koin.get<ChallengeSolver>()
            koin.get<WebViewScripts>()
            koin.get<BrowserVerifier>()
            koin.get<ImageDescrambler>()
            koin.get<SourceEngineLoader>()
            koin.get<WebViewHostRegistry>()
            koin.get<SecretStore>()
            koin.get<JsRuntimeFactory>()
            koin.get<HttpTransport>()
            koin.get<HttpFetcher>()
        }

    @Test
    fun `the lane statuses a screen reads are the lanes the engine paces on`() =
        withGraph { koin ->
            assertSame(koin.get<RateLanes>(), koin.get<RateLaneStatuses>())
            assertIs<DefaultRateLanes>(koin.get<RateLanes>())
        }

    @Test
    fun `the read and write sides of the installed sources are one store`() =
        withGraph { koin ->
            assertSame(koin.get<InstalledSourceStore>(), koin.get<InstalledSourceRepository>())
        }

    @Test
    fun `each shared piece is one instance across the graph`() =
        withGraph { koin ->
            assertSame(koin.get<SourceRuntime>(), koin.get<SourceRuntime>())
            assertSame(koin.get<SourceInstaller>(), koin.get<SourceInstaller>())
            assertSame(koin.get<SourceSessions>(), koin.get<SourceSessions>())
            assertSame(koin.get<HostPolicy>(), koin.get<HostPolicy>())
            assertSame(koin.get<SourceHttpClient>(), koin.get<SourceHttpClient>())
            assertSame(koin.get<ChallengeSolver>(), koin.get<ChallengeSolver>())
            assertSame(koin.get<WebViewHostRegistry>(), koin.get<WebViewHostRegistry>())
        }

    @Test
    fun `the engine loader runs a source on the runtime factory the platform module binds`() =
        withGraph { koin ->
            val code =
                """
                module.exports.Source = class {
                  async getSearchResults(request, metadata) { return { results: [] }; }
                  async getMangaDetails(mangaId) { return { mangaInfo: {} }; }
                  async getChapters(mangaId) { return []; }
                  async getChapterDetails(mangaId, chapterId) { return { pages: [] }; }
                };
                """.trimIndent()

            val engine = koin.get<SourceEngineLoader>().load(SourceEngineSpec("graph", "Graph", code, emptyMap())).ok()

            assertEquals("graph", engine.sourceId)
            engine.close()
        }
}
