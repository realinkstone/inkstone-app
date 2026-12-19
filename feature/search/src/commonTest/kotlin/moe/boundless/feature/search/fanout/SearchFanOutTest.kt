@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.feature.search.fanout

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.withContext
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.SourceSearchPage
import moe.boundless.core.testing.FakeClock
import moe.boundless.data.testing.FakeRateLaneStatuses
import moe.boundless.data.testing.FakeSourceClient
import moe.boundless.data.testing.FakeSourceRuntime
import moe.boundless.feature.search.manga
import moe.boundless.feature.search.runSearchTest
import moe.boundless.feature.search.source
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** The searches of one run, each held until the test lets it finish, so a test sees what is in flight. */
private class HeldSearches(
    val runtime: FakeSourceRuntime,
    ids: List<String>,
) {
    val started = mutableListOf<String>()
    var inFlight = 0
    var maxInFlight = 0
    private val gates = mutableMapOf<String, CompletableDeferred<List<SourceManga>>>()

    init {
        for (id in ids) {
            val client = FakeSourceClient(sourceId = id)
            client.searchHandler = {
                started += id
                inFlight += 1
                maxInFlight = maxOf(maxInFlight, inFlight)
                val gate = CompletableDeferred<List<SourceManga>>().also { gates[id] = it }
                try {
                    Outcome.Success(SourceSearchPage(gate.await(), null))
                } finally {
                    inFlight -= 1
                }
            }
            runtime.clients[id] = client
        }
    }

    fun finish(
        id: String,
        results: List<SourceManga> = emptyList(),
    ) {
        gates.getValue(id).complete(results)
    }

    fun finishAllStarted() {
        for (gate in gates.values.filter { !it.isCompleted }) gate.complete(emptyList())
    }

    /** Finishes the search that started first and has not finished. */
    fun finishOldest() {
        gates.values.firstOrNull { !it.isCompleted }?.complete(emptyList())
    }
}

private fun idsOf(count: Int): List<String> = List(count) { "s$it" }

private fun sourcesOf(ids: List<String>): List<InstalledSource> = ids.map { source(it) }

private class Rig(
    val sources: List<InstalledSource>,
) {
    val runtime = FakeSourceRuntime()
    val lanes = FakeRateLaneStatuses()
    val clock = FakeClock()
    val answers = mutableListOf<SourceAnswer>()
    val fanOut = SearchFanOut(runtime, lanes, clock)
    var finished = false

    val answeredIds: List<String> get() = answers.map { it.source.id }
}

private fun TestScope.start(
    rig: Rig,
    query: String = "dragon",
) {
    // A run that waits for a pause that never ends is cut off with the test.
    backgroundScope.launch {
        rig.fanOut.run(rig.sources, query) { rig.answers += it }
        rig.finished = true
    }
    runCurrent()
}

class SearchFanOutTest {
    @Test
    fun `four searches start at once and the rest as they finish`() =
        runSearchTest {
            val ids = idsOf(10)
            val rig = Rig(sourcesOf(ids))
            val held = HeldSearches(rig.runtime, ids)

            start(rig)
            assertEquals(4, held.started.size)

            held.finish(held.started.first())
            runCurrent()
            assertEquals(5, held.started.size)

            repeat(20) {
                held.finishAllStarted()
                runCurrent()
            }
            assertEquals(10, held.started.size)
            assertEquals(ids.toSet(), held.started.toSet())
            assertTrue(rig.finished)
        }

    @Test
    fun `never more than four are in flight and every source is asked exactly once`() =
        runSearchTest {
            val ids = idsOf(23)
            val rig = Rig(sourcesOf(ids))
            val held = HeldSearches(rig.runtime, ids)

            start(rig)
            var rounds = 0
            while (!rig.finished && rounds < 100) {
                held.finishOldest()
                runCurrent()
                rounds += 1
            }

            assertTrue(rig.finished)
            assertEquals(4, held.maxInFlight)
            assertEquals(ids.sorted(), held.started.sorted())
            assertEquals(ids.sorted(), rig.answeredIds.sorted())
        }

    @Test
    fun `sources are asked in the order given`() =
        runSearchTest {
            val ids = idsOf(8)
            val rig = Rig(sourcesOf(ids))
            val held = HeldSearches(rig.runtime, ids)

            start(rig)
            assertEquals(listOf("s0", "s1", "s2", "s3"), held.started)
            held.finish("s2")
            runCurrent()
            assertEquals(listOf("s0", "s1", "s2", "s3", "s4"), held.started)
            held.finish("s0")
            runCurrent()
            assertEquals(listOf("s0", "s1", "s2", "s3", "s4", "s5"), held.started)
        }

    @Test
    fun `each answer is handed on the moment it lands`() =
        runSearchTest {
            val ids = idsOf(4)
            val rig = Rig(sourcesOf(ids))
            val held = HeldSearches(rig.runtime, ids)

            start(rig)
            assertTrue(rig.answers.isEmpty())

            held.finish("s2", listOf(manga("1", "Dragon Quest")))
            runCurrent()

            assertEquals(listOf("s2"), rig.answeredIds)
            val answer = rig.answers.single()
            assertIs<SourceAnswer.Results>(answer)
            assertEquals(listOf("Dragon Quest"), answer.titles.map { it.title })
            assertFalse(rig.finished)
        }

    @Test
    fun `the query reaches the source as the title`() =
        runSearchTest {
            val rig = Rig(sourcesOf(listOf("s0")))
            val client = FakeSourceClient(sourceId = "s0")
            rig.runtime.clients["s0"] = client

            start(rig, query = "one piece")

            assertEquals(listOf<String?>("one piece"), client.searches.map { it.title })
        }

    @Test
    fun `no sources finish at once with no answer`() =
        runSearchTest {
            val rig = Rig(emptyList())

            start(rig)

            assertTrue(rig.finished)
            assertTrue(rig.answers.isEmpty())
        }

    @Test
    fun `a paused lane is passed over and the others go first`() =
        runSearchTest {
            val ids = idsOf(6)
            val rig = Rig(sourcesOf(ids))
            val held = HeldSearches(rig.runtime, ids)
            rig.lanes.pause("s0", rig.clock.now() + 30.seconds)

            start(rig)
            assertEquals(listOf("s1", "s2", "s3", "s4"), held.started)

            held.finish("s1")
            runCurrent()
            assertEquals(listOf("s1", "s2", "s3", "s4", "s5"), held.started)
        }

    @Test
    fun `a paused source is taken when its pause ends`() =
        runSearchTest {
            val ids = idsOf(3)
            val rig = Rig(sourcesOf(ids))
            val held = HeldSearches(rig.runtime, ids)
            rig.lanes.pause("s0", rig.clock.now() + 30.seconds)

            start(rig)
            held.finishAllStarted()
            runCurrent()
            assertEquals(listOf("s1", "s2"), held.started)
            assertFalse(rig.finished)

            advance(rig, 29.seconds)
            assertEquals(listOf("s1", "s2"), held.started)

            advance(rig, 1.seconds)
            assertEquals(listOf("s1", "s2", "s0"), held.started)
            held.finish("s0")
            runCurrent()
            assertTrue(rig.finished)
        }

    @Test
    fun `when only paused sources remain the run waits for the earliest end`() =
        runSearchTest {
            val ids = idsOf(2)
            val rig = Rig(sourcesOf(ids))
            val held = HeldSearches(rig.runtime, ids)
            rig.lanes.pause("s0", rig.clock.now() + 40.seconds)
            rig.lanes.pause("s1", rig.clock.now() + 10.seconds)

            start(rig)
            assertTrue(held.started.isEmpty())

            advance(rig, 10.seconds)
            assertEquals(listOf("s1"), held.started)

            advance(rig, 29.seconds)
            assertEquals(listOf("s1"), held.started)

            advance(rig, 1.seconds)
            assertEquals(listOf("s1", "s0"), held.started)
        }

    @Test
    fun `a lane that resumed is taken in its place by order`() =
        runSearchTest {
            val ids = idsOf(6)
            val rig = Rig(sourcesOf(ids))
            val held = HeldSearches(rig.runtime, ids)
            rig.lanes.pause("s0", rig.clock.now() + 60.seconds)

            start(rig)
            rig.lanes.resume("s0")
            held.finish("s1")
            runCurrent()

            assertEquals(listOf("s1", "s2", "s3", "s4", "s0"), held.started)
        }

    @Test
    fun `a paced source takes a slot like any other`() =
        runSearchTest {
            val ids = idsOf(6)
            val rig = Rig(sourcesOf(ids))
            val held = HeldSearches(rig.runtime, ids)
            rig.lanes.pace("s0", 5.seconds)
            rig.lanes.pace("s1", 5.seconds)

            start(rig)

            assertEquals(listOf("s0", "s1", "s2", "s3"), held.started)
        }

    @Test
    fun `a source that never answers fails at twenty seconds and frees its slot`() =
        runSearchTest {
            val ids = idsOf(6)
            val rig = Rig(sourcesOf(ids))
            val held = HeldSearches(rig.runtime, ids)

            start(rig)
            assertEquals(listOf("s0", "s1", "s2", "s3"), held.started)
            held.finish("s1")
            held.finish("s2")
            held.finish("s3")
            runCurrent()
            assertEquals(listOf("s0", "s1", "s2", "s3", "s4", "s5"), held.started)
            held.finish("s4")
            held.finish("s5")
            runCurrent()

            advance(rig, 19.seconds)
            assertEquals(listOf("s1", "s2", "s3", "s4", "s5"), rig.answeredIds.sorted())

            advance(rig, 1.seconds)
            val timedOut = rig.answers.last()
            assertIs<SourceAnswer.Failure>(timedOut)
            assertEquals("s0", timedOut.source.id)
            assertEquals("Did not answer within 20 seconds.", timedOut.message)
            assertTrue(rig.finished)
            assertEquals(0, held.inFlight)
        }

    @Test
    fun `a timed out source gives its slot to the next one`() =
        runSearchTest {
            val ids = idsOf(5)
            val rig = Rig(sourcesOf(ids))
            val held = HeldSearches(rig.runtime, ids)

            start(rig)
            assertEquals(4, held.started.size)

            advance(rig, 20.seconds)

            assertTrue("s4" in held.started)
            assertEquals(4, rig.answers.count { it is SourceAnswer.Failure })
        }

    @Test
    fun `a source that cannot be loaded fails with the reason and the rest go on`() =
        runSearchTest {
            val rig = Rig(sourcesOf(listOf("s0", "s1")))
            rig.runtime.loadFailures["s0"] = AppError.NotFound("s0 is not installed.")
            val client = FakeSourceClient(sourceId = "s1")
            client.searchHandler = { Outcome.Success(SourceSearchPage(listOf(manga("1")), null)) }
            rig.runtime.clients["s1"] = client

            start(rig)

            val byId = rig.answers.associateBy { it.source.id }
            assertEquals("s0 is not installed.", assertIs<SourceAnswer.Failure>(byId.getValue("s0")).message)
            assertIs<SourceAnswer.Results>(byId.getValue("s1"))
            assertTrue(rig.finished)
        }

    @Test
    fun `a failed search carries the message of its error`() =
        runSearchTest {
            val rig = Rig(sourcesOf(listOf("s0")))
            val client = FakeSourceClient(sourceId = "s0")
            client.searchHandler = { Outcome.Failure(AppError.Network("No connection.")) }
            rig.runtime.clients["s0"] = client

            start(rig)

            assertEquals("No connection.", assertIs<SourceAnswer.Failure>(rig.answers.single()).message)
        }

    @Test
    fun `a client that throws is a failure and never ends the run`() =
        runSearchTest {
            val rig = Rig(sourcesOf(listOf("s0", "s1")))
            val broken = FakeSourceClient(sourceId = "s0")
            broken.searchHandler = { error("boom") }
            rig.runtime.clients["s0"] = broken
            rig.runtime.clients["s1"] = FakeSourceClient(sourceId = "s1")

            start(rig)

            val failure = rig.answers.first { it.source.id == "s0" }
            assertEquals("The source could not be searched.", assertIs<SourceAnswer.Failure>(failure).message)
            assertIs<SourceAnswer.Results>(rig.answers.first { it.source.id == "s1" })
            assertTrue(rig.finished)
        }

    @Test
    fun `cancelling the run stops it and drops an answer that lands late`() =
        runSearchTest {
            val ids = idsOf(6)
            val rig = Rig(sourcesOf(ids))
            val gate = CompletableDeferred<Unit>()
            val started = mutableListOf<String>()
            for (id in ids) {
                val client = FakeSourceClient(sourceId = id)
                client.searchHandler = {
                    started += id
                    // A source call that does not stop when the caller does, as a script mid request does not.
                    withContext(NonCancellable) { gate.await() }
                    Outcome.Success(SourceSearchPage(listOf(manga("1")), null))
                }
                rig.runtime.clients[id] = client
            }
            val job = launch { rig.fanOut.run(rig.sources, "dragon") { rig.answers += it } }
            runCurrent()
            assertEquals(4, started.size)

            job.cancel()
            gate.complete(Unit)
            runCurrent()

            assertTrue(rig.answers.isEmpty())
            assertEquals(4, started.size)
        }

    @Test
    fun `a pause that is still on after waiting is waited for again`() =
        runSearchTest {
            val rig = Rig(sourcesOf(listOf("s0")))
            val client = FakeSourceClient(sourceId = "s0")
            rig.runtime.clients["s0"] = client
            rig.lanes.pause("s0", rig.clock.now() + 10.seconds)

            start(rig)
            // The pause is stretched by a throttle reply while the run waits.
            rig.lanes.pause("s0", rig.clock.now() + 25.seconds)
            advance(rig, 10.seconds)
            assertTrue(client.searches.isEmpty())

            advance(rig, 15.seconds)
            assertEquals(1, client.searches.size)
        }

    private fun TestScope.advance(
        rig: Rig,
        time: Duration,
    ) {
        rig.clock.advance(time)
        testScheduler.advanceTimeBy(time)
        testScheduler.runCurrent()
    }
}
