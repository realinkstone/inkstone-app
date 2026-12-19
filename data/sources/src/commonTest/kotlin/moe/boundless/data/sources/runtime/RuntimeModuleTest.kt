package moe.boundless.data.sources.runtime

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.sources.engine.SingleDispatcher
import moe.boundless.data.sources.engine.SourceEngineLoader
import moe.boundless.data.sources.fakes.FakeInstalledSourceStore
import moe.boundless.data.sources.fakes.FakeSourceSettingsRepository
import moe.boundless.data.sources.fakes.installedSource
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.data.sources.state.SourceSettingsRepository
import org.koin.core.Koin
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame

/** The runtime module builds the runtime from what the state and engine modules bind. */
@OptIn(ExperimentalCoroutinesApi::class)
class RuntimeModuleTest {
    private suspend fun TestScope.withContainer(block: suspend (Koin, ControlledLoader, FakeInstalledSourceStore) -> Unit) {
        val loader = ControlledLoader()
        val store = FakeInstalledSourceStore()
        val app =
            koinApplication {
                modules(
                    module {
                        single<InstalledSourceRepository> { store }
                        single<SourceSettingsRepository> { FakeSourceSettingsRepository() }
                        single<SourceEngineLoader> { loader }
                        single<ErrorLog> { InMemoryErrorLog() }
                        single<DispatcherProvider> { SingleDispatcher(StandardTestDispatcher(testScheduler)) }
                    },
                    runtimeModule,
                )
            }
        try {
            block(app.koin, loader, store)
        } finally {
            app.close()
        }
    }

    @Test
    fun `the module builds a runtime that loads an installed source`() =
        runTest {
            withContainer { koin, loader, store ->
                store.upsert(installedSource("a"), "code")

                val runtime = koin.get<SourceRuntime>()

                assertIs<TracedSourceRuntime>(runtime)
                assertIs<Outcome.Success<SourceClient>>(runtime.clientFor("a"))
                assertEquals(listOf("a"), loader.loaded.map { it.sourceId })
            }
        }

    @Test
    fun `the runtime is one instance for the whole app`() =
        runTest {
            withContainer { koin, _, _ ->
                assertSame(koin.get<SourceRuntime>(), koin.get<SourceRuntime>())
            }
        }

    @Test
    fun `no chapter cache is kept until the downloads slice binds one`() =
        runTest {
            withContainer { koin, _, _ ->
                assertSame(NoChapterContentCache, koin.get<ChapterContentCache>())
            }
        }

    @Test
    fun `a source that is not installed is not found through the module`() =
        runTest {
            withContainer { koin, _, _ ->
                assertEquals(
                    Outcome.Failure(AppError.NotFound("ghost is not installed.")),
                    koin.get<SourceRuntime>().clientFor("ghost"),
                )
            }
        }

    @Test
    fun `the no op cache reads nothing and forgets what it is given`() =
        runTest {
            val content = ChapterContent(listOf("https://cdn.example/1.jpg"), null, null)

            NoChapterContentCache.write("a", "m", "c", content)

            assertNull(NoChapterContentCache.read("a", "m", "c"))
        }
}
