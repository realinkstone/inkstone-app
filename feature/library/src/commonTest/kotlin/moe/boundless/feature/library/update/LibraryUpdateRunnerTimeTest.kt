@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.feature.library.update

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.library.LibraryUpdateRequest
import moe.boundless.core.model.library.UpdateTrigger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Paused lanes, the deadline and the rotation by when a title was last asked. */
class LibraryUpdateRunnerTimeTest {
    private fun at(offsetMs: Long): Instant = Instant.fromEpochMilliseconds(NOW + offsetMs)

    @Test
    fun `a paused lane is waited for while the others go on`() =
        runTest {
            val h = UpdateHarness(this)
            h.save("p", "p0", "p1")
            h.save("q", "q0", "q1")
            h.lanes.pause("p", at(10_000))
            val startedAt = mutableMapOf<String, Long>()
            for (source in listOf("p", "q")) {
                h.serve(source) { id ->
                    startedAt[id] = testScheduler.currentTime
                    delay(5)
                    Outcome.Success(chapterList(3))
                }
            }

            val report = h.report()

            assertEquals(4, report.checked)
            assertTrue(startedAt.getValue("q0") < 100)
            assertTrue(startedAt.getValue("q1") < 100)
            assertTrue(startedAt.getValue("p0") >= 10_000)
        }

    @Test
    fun `when every lane is paused the check waits for the earliest end`() =
        runTest {
            val h = UpdateHarness(this)
            h.save("p", "p0")
            h.save("q", "q0")
            h.lanes.pause("p", at(10_000))
            h.lanes.pause("q", at(4_000))
            val startedAt = mutableMapOf<String, Long>()
            for (source in listOf("p", "q")) {
                h.serve(source) { id ->
                    startedAt[id] = testScheduler.currentTime
                    Outcome.Success(chapterList(3))
                }
            }

            h.report()

            assertEquals(4_000L, startedAt["q0"])
            assertEquals(10_000L, startedAt["p0"])
        }

    @Test
    fun `a title its source throttled is asked once more after the pause and is no failed title`() =
        runTest {
            val h = UpdateHarness(this)
            h.save("p", "p0", "p1", "p2")
            val asked = mutableListOf<Pair<String, Long>>()
            h.serve("p") { id ->
                asked += id to testScheduler.currentTime
                if (id == "p0" && asked.count { it.first == "p0" } == 1) {
                    // The source's lane pauses on the throttle reply, and the call that drew it fails.
                    h.lanes.pause("p", at(testScheduler.currentTime + 2_000))
                    Outcome.Failure(AppError.Source("HTTP 429"))
                } else {
                    Outcome.Success(chapterList(3))
                }
            }

            val report = h.report()

            assertEquals(3, report.checked)
            assertEquals(0, report.failed)
            assertEquals(listOf("p0", "p1", "p2", "p0"), asked.map { it.first })
            assertTrue(asked.drop(1).all { it.second >= 2_000 }, "nothing is asked of the source before its pause ends")
        }

    @Test
    fun `a title throttled on its second ask too is a failed title and is asked no more`() =
        runTest {
            val h = UpdateHarness(this)
            h.save("p", "p0")
            var asks = 0
            h.serve("p") {
                asks += 1
                h.lanes.pause("p", at(testScheduler.currentTime + 2_000))
                Outcome.Failure(AppError.Source("HTTP 429"))
            }

            val report = h.report()

            assertEquals(2, asks)
            assertEquals(1, report.checked)
            assertEquals(1, report.failed)
        }

    @Test
    fun `a title put back is left out with its source when the source then asks for a long pause`() =
        runTest {
            val h = UpdateHarness(this)
            h.save("p", "p0", "p1")
            // One title at a time, so the title put back is still waiting when the long pause comes.
            h.lanes.pace("p", 10.milliseconds)
            val asked = mutableListOf<String>()
            h.serve("p") { id ->
                asked += id
                if (id == "p0") {
                    h.lanes.pause("p", at(testScheduler.currentTime + 2_000))
                    Outcome.Failure(AppError.Source("HTTP 429"))
                } else {
                    h.lanes.pause("p", at(testScheduler.currentTime + 120_000))
                    Outcome.Success(chapterList(3))
                }
            }

            val report = h.report(LibraryUpdateRequest(UpdateTrigger.Manual))

            assertEquals(listOf("p0", "p1"), asked)
            assertEquals(1, report.checked)
            assertEquals(0, report.failed)
            assertEquals(1, report.skipped, "the title put back is counted with what the check left out")
            assertTrue(testScheduler.currentTime < 10_000, "the check does not sit out the long pause")
        }

    @Test
    fun `a pause that has ended is not waited for`() =
        runTest {
            val h = UpdateHarness(this)
            h.save("p", "p0")
            h.lanes.pause("p", at(-1_000))
            val client = h.serve("p", chapterList(3))

            h.report()

            assertEquals(0L, testScheduler.currentTime)
            assertEquals(listOf("p0"), client.chaptersCalls)
        }

    @Test
    fun `a deadline that comes first ends the wait`() =
        runTest {
            val h = UpdateHarness(this)
            h.save("p", "p0", "p1")
            h.lanes.pause("p", at(60_000))
            val client = h.serve("p", chapterList(3))

            val report = h.report(LibraryUpdateRequest(UpdateTrigger.Manual, budget = 5.seconds))

            assertEquals(5_000L, testScheduler.currentTime)
            assertEquals(0, report.checked)
            assertEquals(emptyList(), client.chaptersCalls)
            assertEquals(0, report.skipped)
        }

    @Test
    fun `a source paused for longer than the check will wait is left out and the check ends at once`() =
        runTest {
            val h = UpdateHarness(this)
            h.save("p", "p0", "p1")
            h.lanes.pause("p", at(120_000))
            val client = h.serve("p", chapterList(3))

            val report = h.report(LibraryUpdateRequest(UpdateTrigger.Manual))

            assertEquals(0L, testScheduler.currentTime)
            assertEquals(emptyList(), client.chaptersCalls)
            assertEquals(2, report.skipped)
        }

    @Test
    fun `a zero budget asks no title`() =
        runTest {
            val h = UpdateHarness(this)
            h.save("a", "m0", "m1")
            val client = h.serve("a", chapterList(3))

            val report = h.report(LibraryUpdateRequest(UpdateTrigger.Manual, budget = 0.seconds))

            assertEquals(0, report.checked)
            assertEquals(emptyList(), client.chaptersCalls)
        }

    @Test
    fun `the deadline stops picking up titles and the next check takes the unreached ones first`() =
        runTest {
            val h = UpdateHarness(this, limits = UpdateLimits(global = 1, perSource = 1))
            h.save("a", *Array(6) { "m$it" })
            val client =
                h.serve("a") {
                    delay(20)
                    Outcome.Success(chapterList(3))
                }

            val first = h.report(LibraryUpdateRequest(UpdateTrigger.Manual, budget = 50.milliseconds))

            // m0 at 0, m1 at 20 and m2 at 40 begin before the deadline; m2 is in flight when it passes and finishes.
            assertEquals(3, first.checked)
            assertEquals(listOf("m0", "m1", "m2"), client.chaptersCalls)

            val second = h.report()

            assertEquals(6, second.checked)
            assertEquals(listOf("m3", "m4", "m5"), client.chaptersCalls.drop(3).take(3))
        }

    @Test
    fun `a title the deadline cut is not marked as asked`() =
        runTest {
            val h = UpdateHarness(this, limits = UpdateLimits(global = 1, perSource = 1))
            h.save("a", "m0", "m1", "m2")
            h.serve("a") {
                delay(20)
                Outcome.Success(chapterList(3))
            }

            h.report(LibraryUpdateRequest(UpdateTrigger.Manual, budget = 10.milliseconds))

            assertTrue((h.entry("a", "m0")?.lastCheckedAtEpochMillis ?: 0L) > 0L)
            assertEquals(null, h.entry("a", "m1")?.lastCheckedAtEpochMillis)
            assertEquals(null, h.entry("a", "m2")?.lastCheckedAtEpochMillis)
        }
}
