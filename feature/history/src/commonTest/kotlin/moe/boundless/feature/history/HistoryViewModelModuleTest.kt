package moe.boundless.feature.history

import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.preferences.HistoryPreferences
import moe.boundless.core.preferences.LibraryContentPreferences
import moe.boundless.core.testing.FakeClock
import moe.boundless.core.tracing.NoTracer
import moe.boundless.core.tracing.Tracer
import moe.boundless.data.content.ContentAccess
import moe.boundless.data.library.LibraryRepository
import moe.boundless.data.library.ReadMarks
import moe.boundless.data.library.ReadingHistory
import moe.boundless.data.library.TitleMarks
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.data.testing.FakeContentAccess
import moe.boundless.data.testing.FakeHistoryPreferences
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.FakeLibrary
import moe.boundless.data.testing.FakeLibraryContentPreferences
import moe.boundless.data.testing.FakeReadMarks
import moe.boundless.data.testing.FakeReadingHistory
import moe.boundless.data.testing.FakeSourceRuntime
import moe.boundless.data.testing.FakeTitleMarks
import moe.boundless.data.testing.TestDispatcherProvider
import moe.boundless.feature.history.grouping.runHistoryTest
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertNotSame
import kotlin.time.Clock

/** The module resolves from a graph that holds the data layer, the preferences and the common bindings, which the roots give it. */
class HistoryViewModelModuleTest {
    @Test
    fun `the holder resolves and is a new one every time`() =
        runHistoryTest { dispatcher ->
            val library = FakeLibrary()
            val dependencies =
                module {
                    single<DispatcherProvider> { TestDispatcherProvider(dispatcher) }
                    single<Clock> { FakeClock() }
                    single<Tracer> { NoTracer }
                    single<ReadingHistory> { FakeReadingHistory() }
                    single<ReadMarks> { FakeReadMarks() }
                    single<LibraryRepository> { library }
                    single<TitleMarks> { FakeTitleMarks() }
                    single<HistoryPreferences> { FakeHistoryPreferences() }
                    single<LibraryContentPreferences> { FakeLibraryContentPreferences() }
                    single<ContentAccess> { FakeContentAccess() }
                    single<InstalledSourceRepository> { FakeInstalledSourceRepository() }
                    single<SourceRuntime> { FakeSourceRuntime() }
                }
            val app = koinApplication { modules(dependencies, historyFeatureModule) }
            try {
                assertNotSame(app.koin.get<HistoryViewModel>(), app.koin.get<HistoryViewModel>())
            } finally {
                app.close()
            }
        }
}
