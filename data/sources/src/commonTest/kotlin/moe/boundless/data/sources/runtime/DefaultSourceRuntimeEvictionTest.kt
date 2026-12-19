package moe.boundless.data.sources.runtime

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterContent
import moe.boundless.data.sources.SourceLimits
import moe.boundless.data.sources.engine.SourceEngine
import moe.boundless.data.sources.engine.SourceEngineLoader
import moe.boundless.data.sources.engine.SourceEngineSpec
import moe.boundless.data.sources.fakes.FakeSourceEngine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertTrue

/** At most six engines are loaded: the least recently used idle one makes room for a new source. */
@OptIn(ExperimentalCoroutinesApi::class)
class DefaultSourceRuntimeEvictionTest {
    private val ids = (1..8).map { "s$it" }

    private suspend fun RuntimeHarness.loadFirst(count: Int) {
        for (id in ids.take(count)) {
            install(id)
            runtime.clientFor(id).value()
        }
    }

    @Test
    fun `the cap is six`() {
        assertEquals(6, SourceLimits.MAX_LOADED_ENGINES)
    }

    @Test
    fun `a seventh source closes the least recently used one`() =
        runTest {
            val h = RuntimeHarness(this)
            h.loadFirst(6)
            h.install("s7")

            h.runtime.clientFor("s7").value()
            runCurrent()

            assertTrue(
                h.loader
                    .enginesOf("s1")
                    .single()
                    .closed,
            )
            assertFalse(h.runtime.isLoaded("s1"))
            assertEquals(listOf("s2", "s3", "s4", "s5", "s6", "s7"), h.loader.open)
            assertTrue(listOf("s2", "s3", "s4", "s5", "s6", "s7").all { h.runtime.isLoaded(it) })
        }

    @Test
    fun `six sources close nothing`() =
        runTest {
            val h = RuntimeHarness(this)

            h.loadFirst(6)

            assertEquals(ids.take(6), h.loader.open)
        }

    @Test
    fun `asking for a source again makes it recent`() =
        runTest {
            val h = RuntimeHarness(this)
            h.loadFirst(6)
            h.runtime.clientFor("s1").value()
            h.install("s7")

            h.runtime.clientFor("s7").value()
            runCurrent()

            assertTrue(h.runtime.isLoaded("s1"))
            assertFalse(h.runtime.isLoaded("s2"))
            assertTrue(
                h.loader
                    .enginesOf("s2")
                    .single()
                    .closed,
            )
        }

    @Test
    fun `a call makes its source recent`() =
        runTest {
            val h = RuntimeHarness(this)
            h.install("s1")
            val oldest = h.runtime.clientFor("s1").value()
            for (id in ids.drop(1).take(5)) {
                h.install(id)
                h.runtime.clientFor(id).value()
            }

            oldest.chapters("m")
            h.install("s7")
            h.runtime.clientFor("s7").value()

            assertTrue(h.runtime.isLoaded("s1"))
            assertFalse(h.runtime.isLoaded("s2"))
        }

    @Test
    fun `an engine with a call running is not closed even when it is the oldest`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val loader =
                ControlledLoader { sourceId, _, _ ->
                    if (sourceId == "s1") gate.await()
                    resolved("[]")
                }
            val h = RuntimeHarness(this, loader)
            h.loadFirst(6)
            val busy = h.runtime.clientFor("s1").value()
            val call = async { busy.chapters("m") }
            runCurrent()
            h.install("s7")
            for (id in ids.drop(1).take(5)) h.runtime.clientFor(id).value()

            h.runtime.clientFor("s7").value()

            assertTrue(h.runtime.isLoaded("s1"))
            assertFalse(h.runtime.isLoaded("s2"))
            gate.complete(Unit)
            assertEquals(emptyList(), call.await().value())
        }

    @Test
    fun `when every engine is busy none is closed and the cap is passed`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val loader =
                ControlledLoader { _, _, _ ->
                    gate.await()
                    resolved("[]")
                }
            val h = RuntimeHarness(this, loader)
            h.loadFirst(6)
            val calls =
                ids.take(6).map { id ->
                    async {
                        h.runtime
                            .clientFor(id)
                            .value()
                            .chapters("m")
                    }
                }
            runCurrent()
            h.install("s7")

            h.runtime.clientFor("s7").value()

            assertEquals(ids.take(7), h.loader.open)
            gate.complete(Unit)
            calls.forEach { it.await().value() }
        }

    @Test
    fun `engines that finished their calls are closed when the next source needs room`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val loader =
                ControlledLoader { _, _, _ ->
                    gate.await()
                    resolved("[]")
                }
            val h = RuntimeHarness(this, loader)
            h.loadFirst(6)
            val calls =
                ids.take(6).map { id ->
                    async {
                        h.runtime
                            .clientFor(id)
                            .value()
                            .chapters("m")
                    }
                }
            runCurrent()
            h.install("s7")
            h.runtime.clientFor("s7").value()
            gate.complete(Unit)
            calls.forEach { it.await().value() }
            for (id in ids.drop(2).take(5)) h.runtime.clientFor(id).value()
            h.install("s8")

            h.runtime.clientFor("s8").value()
            runCurrent()

            assertEquals(listOf("s3", "s4", "s5", "s6", "s7", "s8"), h.loader.open)
        }

    @Test
    fun `an evicted source loads again on its next call`() =
        runTest {
            val h = RuntimeHarness(this)
            h.loadFirst(6)
            val old = h.runtime.clientFor("s1").value()
            h.install("s7")
            for (id in ids.drop(1).take(5)) h.runtime.clientFor(id).value()
            h.runtime.clientFor("s7").value()
            assertFalse(h.runtime.isLoaded("s1"))

            val fresh = h.runtime.clientFor("s1").value()

            assertNotSame(old, fresh)
            assertEquals(2, h.loader.loadsOf("s1"))
            assertEquals(6, h.loader.open.size)
        }

    @Test
    fun `a client of an evicted source loads the source again and answers`() =
        runTest {
            val h = RuntimeHarness(this, ControlledLoader { _, _, _ -> resolved("[]") })
            h.loadFirst(1)
            val held = h.runtime.clientFor("s1").value()
            for (id in ids.drop(1).take(6)) {
                h.install(id)
                h.runtime.clientFor(id).value()
            }
            runCurrent()
            assertFalse(h.runtime.isLoaded("s1"))

            assertEquals(emptyList(), held.chapters("m").value())

            assertTrue(h.runtime.isLoaded("s1"))
            assertEquals(2, h.loader.loadsOf("s1"))
            assertEquals(
                1,
                h.loader
                    .enginesOf("s1")
                    .last()
                    .calls.size,
            )
            assertTrue(
                h.loader
                    .enginesOf("s1")
                    .first()
                    .closed,
            )
            assertEquals(emptyList(), held.chapters("m").value())
            assertEquals(2, h.loader.loadsOf("s1"))
        }

    @Test
    fun `a reader that keeps its client through an eviction still fetches the next chapter`() =
        runTest {
            val h = RuntimeHarness(this, ControlledLoader { _, _, _ -> resolved("""{"pages":["https://cdn.example/p1.jpg"]}""") })
            h.install("s1")
            val held = h.runtime.clientFor("s1").value()
            held.chapterPages("m", "c1").value()
            for (id in ids.drop(1).take(6)) {
                h.install(id)
                h.runtime.clientFor(id).value()
            }
            assertFalse(h.runtime.isLoaded("s1"))

            val next = held.chapterPages("m", "c2").value()

            assertEquals(listOf("https://cdn.example/p1.jpg"), next.pages)
            assertTrue(h.log.entries.isEmpty())
        }

    @Test
    fun `a source that is still loading is never chosen and does not count toward the cap`() =
        runTest {
            val h = RuntimeHarness(this)
            h.install("s1")
            h.loader.hold("s1")
            val loading = async { h.runtime.clientFor("s1") }
            runCurrent()
            for (id in ids.drop(1).take(5)) {
                h.install(id)
                h.runtime.clientFor(id).value()
            }
            h.install("s7")

            h.runtime.clientFor("s7").value()
            runCurrent()

            assertTrue(h.runtime.isLoaded("s1"))
            assertTrue(h.runtime.isLoaded("s2"))
            h.loader.release("s1")
            loading.await().value()
            runCurrent()
            assertTrue(h.runtime.isLoaded("s1"))
            assertEquals(6, h.loader.open.size)
        }

    @Test
    fun `loads that run together never close the engine a reader holds`() =
        runTest {
            val h = RuntimeHarness(this)
            h.loadFirst(6)
            val held = h.runtime.clientFor("s1").value()
            for (id in ids.drop(6)) h.install(id)
            h.loader.hold("s7")
            h.loader.hold("s8")
            val loads = ids.drop(6).map { id -> async { h.runtime.clientFor(id) } }
            runCurrent()

            h.loader.release("s7")
            h.loader.release("s8")
            loads.forEach { it.await().value() }
            runCurrent()

            assertTrue(h.runtime.isLoaded("s1"))
            assertEquals(held, h.runtime.clientFor("s1").value())
            assertEquals(1, h.loader.loadsOf("s1"))
            assertEquals(6, h.loader.open.size)
            assertTrue(listOf("s1", "s7", "s8").all { it in h.loader.open })
        }

    @Test
    fun `two evictions take the two oldest and keep the newest`() =
        runTest {
            val h = RuntimeHarness(this)
            h.loadFirst(6)
            h.install("s7")
            h.install("s8")
            h.runtime.clientFor("s7").value()
            h.runtime.clientFor("s8").value()
            runCurrent()

            assertTrue(h.runtime.isLoaded("s6"))
            assertTrue(h.runtime.isLoaded("s7"))
            assertTrue(h.runtime.isLoaded("s8"))
            assertFalse(h.runtime.isLoaded("s1"))
            assertFalse(h.runtime.isLoaded("s2"))
        }

    @Test
    fun `evicted engines are closed off the callers path`() =
        runTest {
            val slow = CompletableDeferred<Unit>()
            val closed = mutableListOf<String>()
            val loader =
                object : SourceEngineLoader {
                    override suspend fun load(spec: SourceEngineSpec): Outcome<SourceEngine> {
                        val inner = FakeSourceEngine(spec.sourceId)
                        return Outcome.Success(
                            object : SourceEngine by inner {
                                override suspend fun close() {
                                    slow.await()
                                    inner.close()
                                    closed += spec.sourceId
                                }
                            },
                        )
                    }
                }
            val h = RuntimeHarness(this, loader = ControlledLoader(), engineLoader = loader)
            h.loadFirst(6)
            h.install("s7")

            val answered = h.runtime.clientFor("s7").value()

            assertEquals("s7", answered.sourceId)
            assertEquals(emptyList(), closed)
            slow.complete(Unit)
            runCurrent()
            assertEquals(listOf("s1"), closed)
        }

    @Test
    fun `a failed load does not take a place`() =
        runTest {
            val h = RuntimeHarness(this)
            h.loadFirst(5)
            h.install("s6")
            h.loader.fail("s6", Outcome.Failure(AppError.Source("s6 failed to load: x")))
            h.runtime.clientFor("s6")
            h.install("s7")

            h.runtime.clientFor("s7").value()

            assertEquals(listOf("s1", "s2", "s3", "s4", "s5", "s7"), h.loader.open)
        }

    @Test
    fun `the refresh of an evicted source dies with its engine`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val loader =
                ControlledLoader { _, _, _ ->
                    gate.await()
                    resolved("""{"pages":["https://cdn.example/new.jpg"]}""")
                }
            val h = RuntimeHarness(this, loader)
            h.install("s1")
            h.cache.stale = true
            // A novel: its stale copy is served at once and refreshed behind the reader, which is what this test watches end.
            h.cache.seed("s1", "m", "c", ChapterContent(emptyList(), null, "Old text."))
            h.runtime
                .clientFor("s1")
                .value()
                .chapterPages("m", "c")
                .value()
            runCurrent()
            assertEquals(
                1,
                h.loader
                    .enginesOf("s1")
                    .single()
                    .calls.size,
            )
            for (id in ids.drop(1).take(6)) {
                h.install(id)
                h.runtime.clientFor(id).value()
            }

            gate.complete(Unit)
            runCurrent()

            assertFalse(h.runtime.isLoaded("s1"))
            assertTrue(h.cache.writes.isEmpty())
            assertTrue(h.log.entries.isEmpty())
        }
}
