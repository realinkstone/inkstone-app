package moe.boundless.data.sources.runtime

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterContent
import moe.boundless.data.sources.engine.SourceEngineSpec
import moe.boundless.data.sources.images.FakeImageAgentMemory
import moe.boundless.data.sources.state.InstalledSourceRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Invalidating a source: the engine closes, the next call loads fresh, and the background work follows the engine. */
@OptIn(ExperimentalCoroutinesApi::class)
class DefaultSourceRuntimeInvalidateTest {
    @Test
    fun `invalidating closes the engine and the next call loads the new code and settings`() =
        runTest {
            val h = RuntimeHarness(this)
            h.install("a", code = "old code")
            val old = h.runtime.clientFor("a").value()

            h.install("a", code = "new code")
            h.settings.set("a", "token", "t")
            h.runtime.invalidate("a")

            assertTrue(
                h.loader
                    .enginesOf("a")
                    .single()
                    .closed,
            )
            assertFalse(h.runtime.isLoaded("a"))
            val fresh = h.runtime.clientFor("a").value()
            assertNotSame(old, fresh)
            assertEquals(SourceEngineSpec("a", "a", "new code", mapOf("token" to "t")), h.loader.loaded.last())
        }

    @Test
    fun `a client from before an invalidation runs on the new engine with the new code and settings`() =
        runTest {
            val h = RuntimeHarness(this, ControlledLoader { _, _, _ -> resolved("[]") })
            h.install("a", code = "old code")
            val old = h.runtime.clientFor("a").value()

            h.install("a", code = "new code")
            h.settings.set("a", "token", "t")
            h.runtime.invalidate("a")

            assertEquals(emptyList(), old.chapters("m").value())
            assertEquals(SourceEngineSpec("a", "a", "new code", mapOf("token" to "t")), h.loader.loaded.last())
            assertTrue(
                h.loader
                    .enginesOf("a")
                    .first()
                    .closed,
            )
            assertEquals(
                1,
                h.loader
                    .enginesOf("a")
                    .last()
                    .calls.size,
            )
            assertSame(h.runtime.clientFor("a").value(), h.runtime.clientFor("a").value())
            assertEquals(2, h.loader.loadsOf("a"))
        }

    @Test
    fun `a client of a source that was removed fails with not found and loads nothing`() =
        runTest {
            val h = RuntimeHarness(this, ControlledLoader { _, _, _ -> resolved("[]") })
            h.install("a")
            val old = h.runtime.clientFor("a").value()

            h.store.delete("a")
            h.runtime.invalidate("a")

            assertTrue(old.chapters("m").error() is AppError.NotFound)
            assertEquals(1, h.loader.loadsOf("a"))
            assertFalse(h.runtime.isLoaded("a"))
        }

    @Test
    fun `a call that was waiting while the source updated answers from the new engine`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val h = RuntimeHarness(this, ControlledLoader { _, _, _ -> gate.await().let { resolved("[]") } })
            h.install("a", code = "old code")
            val old = h.runtime.clientFor("a").value()
            val running = async { old.chapters("m") }
            runCurrent()

            h.install("a", code = "new code")
            h.runtime.invalidate("a")
            gate.complete(Unit)

            assertEquals(emptyList(), running.await().value())
            assertEquals(emptyList(), old.chapters("m").value())
            assertEquals(listOf("old code", "new code"), h.loader.loaded.map { it.sourceCode })
        }

    @Test
    fun `a source that was removed leaves no image agent behind and an update or a setting keeps it`() =
        runTest {
            val agents = FakeImageAgentMemory()
            val h = RuntimeHarness(this, imageAgents = agents)
            h.install("a")
            agents.agents["a" to "https://uploads.example"] = "Plain/1.0"

            h.install("a", code = "new code")
            h.runtime.invalidate("a")
            h.settings.set("a", "token", "t")
            h.runtime.invalidate("a")

            assertEquals("Plain/1.0", agents.agents["a" to "https://uploads.example"])
            assertEquals(emptyList(), agents.forgotten)

            h.store.delete("a")
            h.runtime.invalidate("a")

            assertEquals(listOf("a"), agents.forgotten)
            assertEquals(emptyMap(), agents.agents)
        }

    @Test
    fun `invalidating a source that was never loaded does nothing`() =
        runTest {
            val h = RuntimeHarness(this)
            h.install("a")

            h.runtime.invalidate("a")
            h.runtime.invalidate("unknown")

            assertTrue(h.loader.loaded.isEmpty())
            h.runtime.clientFor("a").value()
            assertEquals(1, h.loader.loadsOf("a"))
        }

    @Test
    fun `invalidating one source leaves the others loaded`() =
        runTest {
            val h = RuntimeHarness(this)
            h.installAll("a", "b")
            h.runtime.clientFor("a").value()
            h.runtime.clientFor("b").value()

            h.runtime.invalidate("a")

            assertTrue(h.runtime.isLoaded("b"))
            assertFalse(
                h.loader
                    .enginesOf("b")
                    .single()
                    .closed,
            )
        }

    @Test
    fun `invalidating during a load closes that engine and the waiting caller gets a fresh one`() =
        runTest {
            val h = RuntimeHarness(this)
            h.install("a", code = "old code")
            h.loader.hold("a")
            val caller = async { h.runtime.clientFor("a") }
            runCurrent()

            h.install("a", code = "new code")
            h.runtime.invalidate("a")
            h.loader.release("a")
            val client = caller.await().value()

            val engines = h.loader.enginesOf("a")
            assertEquals(2, engines.size)
            assertTrue(engines[0].closed)
            assertFalse(engines[1].closed)
            assertEquals(listOf("old code", "new code"), h.loader.loaded.map { it.sourceCode })
            assertSame(client, h.runtime.clientFor("a").value())
        }

    @Test
    fun `invalidating during a load that then fails leaves nothing behind`() =
        runTest {
            val h = RuntimeHarness(this)
            h.install("a")
            h.loader.hold("a")
            h.loader.fail("a", Outcome.Failure(AppError.Source("Alpha failed to load: x")))
            val caller = async { h.runtime.clientFor("a") }
            runCurrent()

            h.runtime.invalidate("a")
            h.loader.release("a")

            assertTrue(caller.await() is Outcome.Failure)
            assertFalse(h.runtime.isLoaded("a"))
        }

    @Test
    fun `the refresh of a stale chapter dies with the engine on invalidation`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val h = RuntimeHarness(this, ControlledLoader { _, _, _ -> gate.await().let { resolved(NEW_PAGES) } })
            h.install("a")
            h.cache.stale = true
            h.cache.seed("a", "m", "c", OLD_CONTENT)
            val client = h.runtime.clientFor("a").value()
            client.chapterPages("m", "c").value()
            runCurrent()
            assertEquals(
                1,
                h.loader
                    .enginesOf("a")
                    .single()
                    .calls.size,
            )

            h.runtime.invalidate("a")
            gate.complete(Unit)
            runCurrent()

            assertTrue(h.cache.writes.isEmpty())
            assertTrue(h.log.entries.isEmpty())
        }

    @Test
    fun `a call still running on the old engine writes nothing back after an invalidation`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val h = RuntimeHarness(this, ControlledLoader { _, _, _ -> gate.await().let { resolved("[]") } })
            h.install("a")
            val client = h.runtime.clientFor("a").value()
            val running = async { client.chapters("m") }
            runCurrent()

            h.runtime.invalidate("a")
            gate.complete(Unit)
            running.await()
            runCurrent()

            assertEquals(listOf("a"), h.cache.contentCleared)
            assertTrue(h.cache.chapterWrites.isEmpty())
        }

    @Test
    fun `an engine that gave up on its runtime is replaced by the next call`() =
        runTest {
            val h = RuntimeHarness(this)
            h.install("a")
            val old = h.runtime.clientFor("a").value()
            h.loader
                .enginesOf("a")
                .single()
                .dead = true

            val fresh = h.runtime.clientFor("a").value()

            assertNotSame(old, fresh)
            assertEquals(2, h.loader.loadsOf("a"))
            assertTrue(
                h.loader
                    .enginesOf("a")
                    .first()
                    .closed,
            )
        }

    @Test
    fun `the background work of one source is not stopped by another being invalidated`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val h = RuntimeHarness(this, ControlledLoader { _, _, _ -> gate.await().let { resolved(NEW_PAGES) } })
            h.installAll("a", "b")
            h.cache.stale = true
            h.cache.seed("a", "m", "c", OLD_CONTENT)
            h.cache.seed("b", "m", "c", OLD_CONTENT)
            h.runtime
                .clientFor("a")
                .value()
                .chapterPages("m", "c")
            h.runtime
                .clientFor("b")
                .value()
                .chapterPages("m", "c")
            runCurrent()

            h.runtime.invalidate("a")
            gate.complete(Unit)
            runCurrent()

            assertEquals(listOf("b"), h.cache.writes.map { it.first.first })
        }

    @Test
    fun `an update forgets the pages kept for the source and keeps its titles`() =
        runTest {
            val h = RuntimeHarness(this)
            h.install("a", code = "old code")
            h.runtime.clientFor("a").value()

            h.install("a", code = "new code")
            h.runtime.invalidate("a")

            assertEquals(listOf("a"), h.cache.contentCleared)
            assertEquals(
                emptyList(),
                h.cache.snapshotsCleared,
                "the lists of its titles open them with no connection until it answers again",
            )
        }

    @Test
    fun `a changed setting keeps the kept titles too`() =
        runTest {
            val h = RuntimeHarness(this)
            h.install("a")
            h.runtime.clientFor("a").value()

            h.settings.set("a", "token", "t")
            h.runtime.invalidate("a")

            assertEquals(emptyList(), h.cache.snapshotsCleared)
        }

    @Test
    fun `a removed source takes its kept titles with it`() =
        runTest {
            val h = RuntimeHarness(this)
            h.install("a")
            h.runtime.clientFor("a").value()

            h.store.delete("a")
            h.runtime.invalidate("a")

            assertEquals(listOf("a"), h.cache.contentCleared)
            assertEquals(listOf("a"), h.cache.snapshotsCleared)
        }

    private companion object {
        const val NEW_PAGES = """{"pages":["https://cdn.example/new.jpg"]}"""

        // A novel: its stale copy is served at once and refreshed behind the reader, which is what these tests watch end.
        val OLD_CONTENT = ChapterContent(emptyList(), null, "Old text.")
    }
}
