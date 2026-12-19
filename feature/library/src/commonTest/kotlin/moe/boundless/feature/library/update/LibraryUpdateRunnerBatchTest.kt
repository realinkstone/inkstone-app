@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.feature.library.update

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.ReleaseConfidence
import moe.boundless.data.testing.testChapter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

/** The batched writes group of the Flutter `library_update_sweep_test`, and what an observation carries. */
class LibraryUpdateRunnerBatchTest {
    private fun recording(h: UpdateHarness) = h.repository as RecordingLibrary

    @Test
    fun `results are applied in batches and not one title at a time`() =
        runTest {
            val h = UpdateHarness(this, limits = UpdateLimits(flushEvery = 8), wrap = ::RecordingLibrary)
            h.save("a", *Array(20) { "m$it" }, known = 2)
            h.serve("a", chapterList(5))

            val report = h.report()

            assertEquals(20, report.updated)
            // Twenty results are written as 8, 8 and the remaining 4.
            assertEquals(listOf(8, 8, 4), recording(h).batches.map { it.size })

            // The same data again changes nothing: no arrivals.
            val quiet = h.report()
            assertEquals(0, quiet.updated)
            assertTrue(quiet.arrivals.isEmpty())
        }

    @Test
    fun `a partial batch is written by the timer and not held to the end`() =
        runTest {
            val h = UpdateHarness(this, limits = UpdateLimits(flushEvery = 100, flushAfter = 30.milliseconds))
            h.save("a", "quick", known = 2)
            h.save("a", "stuck")
            val gate = CompletableDeferred<Unit>()
            h.serve("a") { id ->
                if (id == "stuck") gate.await()
                Outcome.Success(chapterList(5))
            }

            val check = async { h.run() }
            advanceTimeBy(100)
            runCurrent()

            assertEquals(5, h.entry("a", "quick")?.knownChapterCount)
            assertTrue(h.runner.progress.value.running)

            gate.complete(Unit)
            check.await()
            assertEquals(5, h.entry("a", "stuck")?.knownChapterCount)
        }

    @Test
    fun `a batch that is short of the size and the time is written when the check ends`() =
        runTest {
            val h =
                UpdateHarness(this, limits = UpdateLimits(flushEvery = 100, flushAfter = 60_000.milliseconds), wrap = ::RecordingLibrary)
            h.save("a", "m0", "m1", known = 2)
            h.serve("a", chapterList(4))

            h.report()

            assertEquals(listOf(2), recording(h).batches.map { it.size })
            assertEquals(4, h.entry("a", "m1")?.knownChapterCount)
        }

    @Test
    fun `a failed title is marked as asked and a skipped one is not`() =
        runTest {
            val h = UpdateHarness(this, wrap = ::RecordingLibrary)
            h.save("gone", "skipped")
            h.save("a", "good", "bad")
            h.serve("a") { id -> if (id == "bad") Outcome.Failure(AppError.Source("no")) else Outcome.Success(chapterList(3)) }

            h.report()

            assertEquals(listOf(listOf(SeriesRef("a", "bad"))), recording(h).marked)
            assertTrue((h.entry("a", "bad")?.lastCheckedAtEpochMillis ?: 0L) > 0L)
            assertNull(h.entry("gone", "skipped")?.lastCheckedAtEpochMillis)
        }

    @Test
    fun `a batch the library refuses is logged and the check still reports`() =
        runTest {
            val h = UpdateHarness(this, wrap = ::RecordingLibrary)
            h.save("a", "m0", known = 2)
            h.serve("a", chapterList(5))
            recording(h).refuseWrites = true

            val report = h.report()

            assertEquals(1, report.checked)
            assertEquals(0, report.updated)
            val logged = h.log.entries.single { it.message.startsWith("Library update could not save a batch") }
            assertEquals(LogLevel.Error, logged.level)
            assertEquals(2, h.entry("a", "m0")?.knownChapterCount)
        }

    @Test
    fun `an observation carries the count and the newest chapter time and a cadence estimate`() =
        runTest {
            val h = UpdateHarness(this, wrap = ::RecordingLibrary)
            h.save("a", "m0", known = 2)
            h.serve("a", chapterList(3, newest = NOW - 5 * DAY))

            h.report()

            val observation = recording(h).batches.single().single()
            assertEquals(SeriesRef("a", "m0"), observation.series)
            assertEquals(3, observation.count)
            assertEquals(NOW - 5 * DAY, observation.latestChapterAtEpochMillis)
            val estimate = assertNotNull(observation.estimate)
            assertEquals(DAY, estimate.intervalMs)
            assertEquals(NOW - 4 * DAY, estimate.nextExpectedAtEpochMillis)
            assertEquals(ReleaseConfidence.Low, estimate.confidence)
        }

    @Test
    fun `a source with no dated chapters gives no newest time and no estimate`() =
        runTest {
            val h = UpdateHarness(this, wrap = ::RecordingLibrary)
            h.save("a", "m0", known = 1)
            h.serve("a", listOf(testChapter("c1"), testChapter("c2", number = 2.0)))

            h.report()

            val observation = recording(h).batches.single().single()
            assertEquals(2, observation.count)
            assertNull(observation.latestChapterAtEpochMillis)
            assertNull(observation.estimate)
        }

    @Test
    fun `an empty chapter list is still an observation of zero chapters`() =
        runTest {
            val h = UpdateHarness(this, wrap = ::RecordingLibrary)
            h.save("a", "m0", known = 4)
            h.serve("a", emptyList())

            val report = h.report()

            assertEquals(
                0,
                recording(h)
                    .batches
                    .single()
                    .single()
                    .count,
            )
            assertEquals(0, report.updated)
            assertEquals(4, h.entry("a", "m0")?.knownChapterCount)
        }

    @Test
    fun `a first total is a quiet baseline and never an arrival`() =
        runTest {
            val h = UpdateHarness(this)
            h.save("a", "fresh")
            h.serve("a", chapterList(40))

            val report = h.report()

            assertEquals(0, report.updated)
            assertEquals(40, h.entry("a", "fresh")?.knownChapterCount)
            assertEquals(0, h.entry("a", "fresh")?.newChapterCount)
        }

    @Test
    fun `arrivals name the title and how many chapters it gained`() =
        runTest {
            val h = UpdateHarness(this)
            h.save("a", "m0", known = 3)
            h.serve("a", chapterList(7))

            val report = h.report()

            val arrival = report.arrivals.single()
            assertEquals(SeriesRef("a", "m0"), arrival.series)
            assertEquals("Title m0", arrival.title)
            assertEquals(4, arrival.delta)
            assertEquals(1, report.updated)
        }
}
