package moe.boundless.feature.search

import kotlinx.coroutines.ExperimentalCoroutinesApi
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.SearchHandoff
import moe.boundless.core.preferences.LibraryContentPreferences
import moe.boundless.core.preferences.SearchHistory
import moe.boundless.core.preferences.SearchPreferences
import moe.boundless.core.testing.FakeClock
import moe.boundless.core.tracing.NoTracer
import moe.boundless.core.tracing.Tracer
import moe.boundless.data.content.ContentAccess
import moe.boundless.data.content.CoverMarkFeed
import moe.boundless.data.library.IncognitoSession
import moe.boundless.data.library.LibraryPages
import moe.boundless.data.sources.http.RateLaneStatuses
import moe.boundless.data.sources.http.ResponseCacheInvalidator
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.data.testing.FakeContentAccess
import moe.boundless.data.testing.FakeIncognitoSession
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.FakeLibrary
import moe.boundless.data.testing.FakeLibraryContentPreferences
import moe.boundless.data.testing.FakeLibraryPreferences
import moe.boundless.data.testing.FakeRateLaneStatuses
import moe.boundless.data.testing.FakeResponseCacheInvalidator
import moe.boundless.data.testing.FakeSearchHistory
import moe.boundless.data.testing.FakeSearchPreferences
import moe.boundless.data.testing.FakeSourceRuntime
import moe.boundless.data.testing.TestDispatcherProvider
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertNotSame
import kotlin.time.Clock

/** The module resolves from a graph that holds the data layer, the preferences and the common bindings, which the roots give it. */
@OptIn(ExperimentalCoroutinesApi::class)
class SearchFeatureModuleTest {
    @Test
    fun `the holder resolves and is a new one every time`() =
        runSearchTest { dispatcher ->
            val dependencies =
                module {
                    single<DispatcherProvider> { TestDispatcherProvider(dispatcher) }
                    single<Clock> { FakeClock() }
                    single<Tracer> { NoTracer }
                    single { SearchHandoff() }
                    single<SourceRuntime> { FakeSourceRuntime() }
                    single<RateLaneStatuses> { FakeRateLaneStatuses() }
                    single<InstalledSourceRepository> { FakeInstalledSourceRepository() }
                    single<ContentAccess> { FakeContentAccess() }
                    single<LibraryContentPreferences> { FakeLibraryContentPreferences() }
                    single<SearchPreferences> { FakeSearchPreferences() }
                    single<SearchHistory> { FakeSearchHistory() }
                    single<LibraryPages> { FakeLibrary() }
                    single { CoverMarkFeed(FakeLibraryPreferences(), FakeLibraryContentPreferences(), FakeContentAccess(), FakeLibrary()) }
                    single<IncognitoSession> { FakeIncognitoSession() }
                    single<ResponseCacheInvalidator> { FakeResponseCacheInvalidator() }
                }
            val app = koinApplication { modules(dependencies, searchFeatureModule) }
            try {
                assertNotSame(app.koin.get<SearchViewModel>(), app.koin.get<SearchViewModel>())
            } finally {
                app.close()
            }
        }
}
