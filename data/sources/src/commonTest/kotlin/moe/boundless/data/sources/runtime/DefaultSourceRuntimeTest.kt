package moe.boundless.data.sources.runtime

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterContent
import moe.boundless.data.sources.engine.SourceEngineSpec
import moe.boundless.data.sources.state.InstalledSourceRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/** Loading and sharing: the part of the runtime that is not about invalidation or the cap. */
@OptIn(ExperimentalCoroutinesApi::class)
class DefaultSourceRuntimeTest {
    @Test
    fun `nothing is loaded until a source is asked for`() =
        runTest {
            val h = RuntimeHarness(this)
            h.installAll("a", "b")
            runCurrent()

            assertTrue(h.loader.loaded.isEmpty())
            assertFalse(h.runtime.isLoaded("a"))
            assertFalse(h.runtime.isLoaded("b"))
        }

    @Test
    fun `a source loads with its code its name and the settings the reader typed`() =
        runTest {
            val h = RuntimeHarness(this)
            h.install("a", name = "Alpha", code = "module.exports.Source = class {};")
            h.settings.set("a", "serverUrl", "https://komga.example")

            h.runtime.clientFor("a").value()

            assertEquals(
                listOf(SourceEngineSpec("a", "Alpha", "module.exports.Source = class {};", mapOf("serverUrl" to "https://komga.example"))),
                h.loader.loaded,
            )
        }

    @Test
    fun `a source that is not installed is not found and nothing is loaded`() =
        runTest {
            val h = RuntimeHarness(this)

            assertEquals(AppError.NotFound("missing is not installed."), h.runtime.clientFor("missing").error())
            assertTrue(h.loader.loaded.isEmpty())
            assertFalse(h.runtime.isLoaded("missing"))
        }

    @Test
    fun `a source whose code is missing is not found`() =
        runTest {
            val h =
                RuntimeHarness(
                    this,
                    repository = { store ->
                        object : InstalledSourceRepository by store {
                            override suspend fun sourceCode(id: String): String? = null
                        }
                    },
                )
            h.install("a")

            assertEquals(AppError.NotFound("a is not installed."), h.runtime.clientFor("a").error())
            assertTrue(h.loader.loaded.isEmpty())
        }

    @Test
    fun `a second call gets the same client without loading again`() =
        runTest {
            val h = RuntimeHarness(this)
            h.install("a")

            val first = h.runtime.clientFor("a").value()
            val second = h.runtime.clientFor("a").value()

            assertSame(first, second)
            assertEquals(1, h.loader.loadsOf("a"))
        }

    @Test
    fun `each source has its own client`() =
        runTest {
            val h = RuntimeHarness(this)
            h.installAll("a", "b")

            val a = h.runtime.clientFor("a").value()
            val b = h.runtime.clientFor("b").value()

            assertNotSame(a, b)
            assertEquals("a", a.sourceId)
            assertEquals("b", b.sourceId)
        }

    @Test
    fun `callers that arrive during a load share it`() =
        runTest {
            val h = RuntimeHarness(this)
            h.install("a")
            h.loader.hold("a")

            val callers = List(3) { async { h.runtime.clientFor("a") } }
            runCurrent()
            assertEquals(1, h.loader.loadsOf("a"))
            h.loader.release("a")
            val clients = callers.awaitAll().map { it.value() }

            assertEquals(1, h.loader.loadsOf("a"))
            assertEquals(1, clients.distinct().size)
        }

    @Test
    fun `a failed load reaches every waiting caller and leaves no engine`() =
        runTest {
            val h = RuntimeHarness(this)
            h.install("a")
            h.loader.hold("a")
            val failure = Outcome.Failure(AppError.Source("Alpha failed to load: syntax error"))
            h.loader.fail("a", failure)

            val callers = List(2) { async { h.runtime.clientFor("a") } }
            runCurrent()
            h.loader.release("a")

            assertEquals(listOf(failure, failure), callers.awaitAll())
            assertEquals(1, h.loader.loadsOf("a"))
            assertFalse(h.runtime.isLoaded("a"))

            h.loader.fail("a", null)
            advanceTimeBy(31.seconds)
            h.runtime.clientFor("a").value()
            assertEquals(2, h.loader.loadsOf("a"))
            assertTrue(h.runtime.isLoaded("a"))
        }

    @Test
    fun `a loader that throws becomes a source failure and leaves no engine`() =
        runTest {
            val h = RuntimeHarness(this)
            h.install("a")
            h.loader.throwOnLoad(IllegalStateException("boom"))

            assertEquals(AppError.Source("a failed to load: boom"), h.runtime.clientFor("a").error())
            assertFalse(h.runtime.isLoaded("a"))

            h.loader.throwOnLoad(null)
            advanceTimeBy(31.seconds)
            h.runtime.clientFor("a").value()
            assertTrue(h.runtime.isLoaded("a"))
        }

    @Test
    fun `a source counts as loaded from the moment its load starts`() =
        runTest {
            val h = RuntimeHarness(this)
            h.install("a")
            h.loader.hold("a")
            assertFalse(h.runtime.isLoaded("a"))

            val caller = async { h.runtime.clientFor("a") }
            runCurrent()
            assertTrue(h.runtime.isLoaded("a"))

            h.loader.release("a")
            caller.await().value()
            assertTrue(h.runtime.isLoaded("a"))
        }

    @Test
    fun `a caller that stops waiting does not stop the load for the others`() =
        runTest {
            val h = RuntimeHarness(this)
            h.install("a")
            h.loader.hold("a")

            val leaver = async { h.runtime.clientFor("a") }
            val stayer = async { h.runtime.clientFor("a") }
            runCurrent()
            leaver.cancel()
            h.loader.release("a")

            stayer.await().value()
            assertEquals(1, h.loader.loadsOf("a"))
            assertFalse(
                h.loader
                    .enginesOf("a")
                    .single()
                    .closed,
            )
        }
}
