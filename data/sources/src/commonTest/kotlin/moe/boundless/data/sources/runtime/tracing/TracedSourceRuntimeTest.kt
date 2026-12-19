package moe.boundless.data.sources.runtime.tracing

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.data.sources.fakes.FakeSourceRuntime
import moe.boundless.data.sources.runtime.SourceClient
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.data.sources.runtime.TracedSourceClient
import moe.boundless.data.sources.runtime.TracedSourceRuntime
import moe.boundless.data.sources.runtime.sourceManga
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The runtime decorator: a load span around `clientFor`, traced clients, and everything else passed straight through. */
class TracedSourceRuntimeTest {
    private val tracer = RecordingTracer()
    private val inner = FakeSourceRuntime()
    private val scripted = ScriptedSourceClient(tracer.events, sourceId = "alpha")
    private val runtime: SourceRuntime = TracedSourceRuntime(inner, tracer)

    @Test
    fun `asking for a client records a source load span`() =
        runTest {
            inner.clients["alpha"] = scripted

            runtime.clientFor("alpha")

            assertEquals(listOf("begin source.load", "end source.load"), tracer.events)
        }

    @Test
    fun `the client it returns traces its calls`() =
        runTest {
            inner.clients["alpha"] = scripted
            val client = assertIs<Outcome.Success<SourceClient>>(runtime.clientFor("alpha")).value
            tracer.events.clear()

            val result = client.search(SourceSearchQuery(title = "q"))

            assertIs<TracedSourceClient>(client)
            assertEquals(scripted.searchResult, result)
            assertEquals(listOf("begin source.search", "work search", "end source.search"), tracer.events)
        }

    @Test
    fun `the client it returns is the inner client for its id and feeds`() =
        runTest {
            inner.clients["alpha"] = scripted

            val client = assertIs<Outcome.Success<SourceClient>>(runtime.clientFor("alpha")).value

            assertEquals("alpha", client.sourceId)
            assertEquals(scripted.feeds, client.feeds)
        }

    @Test
    fun `an unknown source records a load span and is not found`() =
        runTest {
            val result = runtime.clientFor("ghost")

            assertEquals(Outcome.Failure(AppError.NotFound("ghost is not installed.")), result)
            assertEquals(listOf("begin source.load", "end source.load"), tracer.events)
        }

    @Test
    fun `a load that fails hands back the same failure`() =
        runTest {
            val failing =
                object : SourceRuntime {
                    override suspend fun clientFor(sourceId: String): Outcome<SourceClient> =
                        Outcome.Failure(AppError.Source("load failed"))

                    override fun isLoaded(sourceId: String) = false

                    override suspend fun invalidate(sourceId: String) = Unit
                }

            val result = TracedSourceRuntime(failing, tracer).clientFor("alpha")

            assertEquals(Outcome.Failure(AppError.Source("load failed")), result)
            assertEquals(listOf("begin source.load", "end source.load"), tracer.events)
        }

    @Test
    fun `a load that is cancelled ends its span`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val slow =
                object : SourceRuntime {
                    override suspend fun clientFor(sourceId: String): Outcome<SourceClient> {
                        gate.await()
                        return Outcome.Success(scripted)
                    }

                    override fun isLoaded(sourceId: String) = false

                    override suspend fun invalidate(sourceId: String) = Unit
                }
            val job = launch { TracedSourceRuntime(slow, tracer).clientFor("alpha") }
            yield()
            assertEquals(listOf("begin source.load"), tracer.events)

            job.cancelAndJoin()

            assertEquals(listOf("begin source.load", "end source.load"), tracer.events)
        }

    @Test
    fun `a load that throws ends its span and the error goes on`() =
        runTest {
            val broken =
                object : SourceRuntime {
                    override suspend fun clientFor(sourceId: String): Outcome<SourceClient> = error("no engine")

                    override fun isLoaded(sourceId: String) = false

                    override suspend fun invalidate(sourceId: String) = Unit
                }

            assertFailsWith<IllegalStateException> { TracedSourceRuntime(broken, tracer).clientFor("alpha") }

            assertEquals(listOf("begin source.load", "end source.load"), tracer.events)
        }

    @Test
    fun `is loaded asks the inner runtime and records no span`() {
        inner.clients["alpha"] = scripted

        assertTrue(runtime.isLoaded("alpha"))
        assertFalse(runtime.isLoaded("ghost"))
        assertEquals(emptyList(), tracer.events)
    }

    @Test
    fun `invalidate goes to the inner runtime and records no span`() =
        runTest {
            runtime.invalidate("alpha")
            runtime.invalidate("beta")

            assertEquals(listOf("alpha", "beta"), inner.invalidated)
            assertEquals(emptyList(), tracer.events)
        }

    @Test
    fun `similar titles through the runtime client record no span`() =
        runTest {
            inner.clients["alpha"] = scripted
            val client = assertIs<Outcome.Success<SourceClient>>(runtime.clientFor("alpha")).value
            tracer.events.clear()

            client.similarTo(sourceManga("m1", "action"))

            assertEquals(listOf("work similarTo"), tracer.events)
        }
}
