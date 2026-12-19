package moe.boundless.data.sources.runtime.tracing

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.Outcome
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.core.tracing.Tracer
import moe.boundless.data.sources.engine.SingleDispatcher
import moe.boundless.data.sources.engine.SourceEngineLoader
import moe.boundless.data.sources.fakes.FakeInstalledSourceStore
import moe.boundless.data.sources.fakes.FakeSourceSettingsRepository
import moe.boundless.data.sources.fakes.installedSource
import moe.boundless.data.sources.runtime.ControlledLoader
import moe.boundless.data.sources.runtime.SourceClient
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.data.sources.runtime.TracedSourceRuntime
import moe.boundless.data.sources.runtime.runtimeModule
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.data.sources.state.SourceSettingsRepository
import org.koin.core.Koin
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** The runtime module wraps the runtime in the tracer the app bound, and in the silent one when none is bound. */
@OptIn(ExperimentalCoroutinesApi::class)
class TracedRuntimeModuleTest {
    private suspend fun TestScope.withContainer(
        tracer: Tracer?,
        block: suspend (Koin, FakeInstalledSourceStore) -> Unit,
    ) {
        val store = FakeInstalledSourceStore()
        val app =
            koinApplication {
                modules(
                    module {
                        single<InstalledSourceRepository> { store }
                        single<SourceSettingsRepository> { FakeSourceSettingsRepository() }
                        single<SourceEngineLoader> { ControlledLoader() }
                        single<ErrorLog> { InMemoryErrorLog() }
                        single<DispatcherProvider> { SingleDispatcher(StandardTestDispatcher(testScheduler)) }
                        if (tracer != null) single<Tracer> { tracer }
                    },
                    runtimeModule,
                )
            }
        try {
            block(app.koin, store)
        } finally {
            app.close()
        }
    }

    @Test
    fun `loading a source through the module records a load span on the bound tracer`() =
        runTest {
            val tracer = RecordingTracer()
            withContainer(tracer) { koin, store ->
                store.upsert(installedSource("a"), "code")

                assertIs<Outcome.Success<SourceClient>>(koin.get<SourceRuntime>().clientFor("a"))

                assertEquals(listOf("begin source.load", "end source.load"), tracer.events)
            }
        }

    @Test
    fun `a call on a client from the module records its span after the load span`() =
        runTest {
            val tracer = RecordingTracer()
            withContainer(tracer) { koin, store ->
                store.upsert(installedSource("a"), "code")
                val client = assertIs<Outcome.Success<SourceClient>>(koin.get<SourceRuntime>().clientFor("a")).value

                client.details("m1")

                assertEquals(
                    listOf("begin source.load", "end source.load", "begin source.details", "end source.details"),
                    tracer.events,
                )
            }
        }

    @Test
    fun `the module builds a working runtime when no tracer is bound`() =
        runTest {
            withContainer(tracer = null) { koin, store ->
                store.upsert(installedSource("a"), "code")

                val runtime = koin.get<SourceRuntime>()

                assertIs<TracedSourceRuntime>(runtime)
                assertIs<Outcome.Success<SourceClient>>(runtime.clientFor("a"))
            }
        }
}
