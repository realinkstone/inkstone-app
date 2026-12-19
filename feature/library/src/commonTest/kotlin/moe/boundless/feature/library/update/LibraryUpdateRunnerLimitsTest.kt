@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.feature.library.update

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import moe.boundless.data.testing.FakeSourceClient
import moe.boundless.data.testing.testInstalled
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

/** The ports of the single flight and limits groups of the Flutter `library_update_sweep_test`. */
class LibraryUpdateRunnerLimitsTest {
    @Test
    fun `a second caller gets the running check and not a new one`() =
        runTest {
            val h = UpdateHarness(this)
            h.save("a", "m0", "m1", "m2", "m3", "m4", "m5")
            val tracker = FetchTracker()
            h.serve("a") {
                tracker.track("a") {
                    delay(5)
                    Outcome.Success(chapterList(3))
                }
            }

            val first = async { h.run() }
            val second = async { h.run() }
            runCurrent()
            assertTrue(h.runner.progress.value.running)

            val a = first.await()
            val b = second.await()

            assertSame(a, b)
            assertEquals(6, tracker.calls)
            assertFalse(h.runner.progress.value.running)
            h.run()
            assertEquals(12, tracker.calls)
        }

    @Test
    fun `the global and per source caps hold and are reached`() =
        runTest {
            val h = UpdateHarness(this, limits = UpdateLimits(global = 4, perSource = 2))
            val tracker = FetchTracker()
            for (source in listOf("a", "b", "c")) {
                h.save(source, *Array(6) { "$source$it" })
                h.serve(source) {
                    tracker.track(source) {
                        delay(15)
                        Outcome.Success(chapterList(3))
                    }
                }
            }

            val report = h.report()

            assertEquals(18, report.checked)
            assertEquals(0, report.failed)
            assertEquals(4, tracker.maxGlobal)
            for (source in listOf("a", "b", "c")) assertTrue(tracker.maxPer.getValue(source) <= 2)
            assertTrue(tracker.maxPer.values.any { it == 2 })
        }

    @Test
    fun `a source that declared a rate limit runs one title at a time`() =
        runTest {
            val h = UpdateHarness(this, limits = UpdateLimits(global = 6, perSource = 2))
            val tracker = FetchTracker()
            h.lanes.pace("paced", 100.milliseconds)
            for (source in listOf("paced", "free")) {
                h.save(source, *Array(6) { "$source$it" })
                h.serve(source) {
                    tracker.track(source) {
                        delay(10)
                        Outcome.Success(chapterList(3))
                    }
                }
            }

            h.run()

            assertEquals(1, tracker.maxPer["paced"])
            assertEquals(2, tracker.maxPer["free"])
        }

    @Test
    fun `the first title of a source runs alone until its client is ready`() =
        runTest {
            val tracker = FetchTracker()
            val client = FakeSourceClient("a")
            client.chaptersHandler = {
                tracker.track("a") {
                    delay(10)
                    Outcome.Success(chapterList(3))
                }
            }
            val runtime = GatedRuntime(mapOf("a" to client))
            val h =
                UpdateHarness(
                    this,
                    sources = listOf(testInstalled("a")),
                    limits = UpdateLimits(global = 4, perSource = 3),
                    runtime = runtime,
                )
            h.save("a", "m0", "m1", "m2", "m3")

            val check = async { h.run() }
            advanceTimeBy(30)
            runCurrent()
            assertEquals(0, tracker.calls)
            assertEquals(listOf("a"), runtime.loads)

            runtime.gates.getValue("a").complete(Unit)
            check.await()

            assertEquals(4, tracker.calls)
            assertEquals(3, tracker.maxPer["a"])
            // Every title asks the runtime again, so a client closed in between is never reused.
            assertEquals(List(4) { "a" }, runtime.loads)
        }

    @Test
    fun `scarce slots go to each source in turn`() =
        runTest {
            val h = UpdateHarness(this, limits = UpdateLimits(global = 2, perSource = 2))
            val tracker = FetchTracker()
            for (source in listOf("a", "b", "c")) {
                h.save(source, *Array(4) { "$source$it" })
                h.serve(source) {
                    tracker.track(source) {
                        delay(15)
                        Outcome.Success(chapterList(3))
                    }
                }
            }

            h.run()

            // Two slots for three sources: the slot freed first goes to the source that has not had one, not back to the first.
            assertEquals(setOf("a", "b", "c"), tracker.started.take(4).toSet())
            assertEquals(2, tracker.maxGlobal)
        }

    @Test
    fun `a stuck source holds nobody up and never more than its own lanes`() =
        runTest {
            val h = UpdateHarness(this, limits = UpdateLimits(global = 4, perSource = 2))
            val tracker = FetchTracker()
            val gate = CompletableDeferred<Unit>()
            h.save("slow", *Array(8) { "s$it" })
            h.save("b", "b0", "b1", "b2")
            h.save("c", "c0", "c1", "c2")
            for (source in listOf("slow", "b", "c")) {
                h.serve(source) {
                    tracker.track(source) {
                        if (source == "slow") gate.await()
                        delay(5)
                        Outcome.Success(chapterList(3))
                    }
                }
            }

            val check = async { h.run() }
            advanceTimeBy(1_000)
            runCurrent()

            assertEquals(6, h.runner.progress.value.done)
            assertEquals(3, tracker.started.count { it == "b" })
            assertEquals(3, tracker.started.count { it == "c" })
            assertTrue(h.runner.progress.value.running)
            assertEquals(2, tracker.maxPer["slow"])

            gate.complete(Unit)
            assertEquals(14, check.await().report().checked)
        }
}
