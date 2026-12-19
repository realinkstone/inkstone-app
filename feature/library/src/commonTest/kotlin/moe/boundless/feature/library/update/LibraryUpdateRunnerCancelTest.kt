@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.feature.library.update

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.library.LibraryUpdateProgress
import moe.boundless.core.model.library.LibraryUpdateReport
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours

/** What cancelling the caller does, and what a check that fails inside does not do: throw. */
class LibraryUpdateRunnerCancelTest {
    private fun cancelledCheck(
        h: UpdateHarness,
        gate: CompletableDeferred<Unit>,
    ) {
        h.save("a", "m0", "m1", "m2", "m3", known = 2)
        h.serve("a") { id ->
            if (id == "m2" || id == "m3") gate.await()
            delay(5)
            Outcome.Success(chapterList(5))
        }
    }

    @Test
    fun `cancelling the caller keeps the applied batch and reports nothing`() =
        runTest {
            val h = UpdateHarness(this, limits = UpdateLimits(flushEvery = 100, flushAfter = 1.hours))
            val gate = CompletableDeferred<Unit>()
            cancelledCheck(h, gate)

            val check = async { h.run() }
            advanceTimeBy(30)
            runCurrent()
            check.cancel()
            advanceUntilIdle()

            assertTrue(check.isCancelled)
            // m0 and m1 answered before the cancel and sat in the batch, which is written on the way out.
            assertEquals(5, h.entry("a", "m0")?.knownChapterCount)
            assertEquals(5, h.entry("a", "m1")?.knownChapterCount)
            assertEquals(2, h.entry("a", "m2")?.knownChapterCount)
            assertNull(h.entry("a", "m2")?.lastCheckedAtEpochMillis)
            assertNull(h.status.status.first())
            assertEquals(LibraryUpdateProgress.Idle, h.runner.progress.value)
        }

    @Test
    fun `cancelling the caller still tells the sink about the arrivals it applied`() =
        runTest {
            val told = ArrayList<List<moe.boundless.core.model.library.NewChapterArrival>>()
            val h =
                UpdateHarness(
                    this,
                    limits = UpdateLimits(flushEvery = 100, flushAfter = 1.hours),
                    newChapters = NewChapterSink { told += it },
                )
            val gate = CompletableDeferred<Unit>()
            cancelledCheck(h, gate)

            val check = async { h.run() }
            advanceTimeBy(30)
            runCurrent()
            check.cancel()
            advanceUntilIdle()

            assertEquals(listOf("m0", "m1"), told.single().map { it.series.mangaId }.sorted())
        }

    @Test
    fun `a check can run again after the one that was cancelled`() =
        runTest {
            val h = UpdateHarness(this)
            val gate = CompletableDeferred<Unit>()
            cancelledCheck(h, gate)

            val check = async { h.run() }
            advanceTimeBy(30)
            runCurrent()
            check.cancel()
            advanceUntilIdle()
            gate.complete(Unit)

            val report = h.report()

            assertEquals(4, report.checked)
        }

    @Test
    fun `a caller that joined takes over when the check it joined is cancelled`() =
        runTest {
            val h = UpdateHarness(this)
            val gate = CompletableDeferred<Unit>()
            cancelledCheck(h, gate)

            val owner = async { h.run() }
            val joiner = async { h.run() }
            advanceTimeBy(30)
            runCurrent()
            owner.cancel()
            runCurrent()
            gate.complete(Unit)

            val outcome = joiner.await()

            assertTrue(owner.isCancelled)
            assertEquals(4, outcome.report().checked)
        }

    @Test
    fun `a caller that is cancelled while joined leaves the running check alone`() =
        runTest {
            val h = UpdateHarness(this)
            val gate = CompletableDeferred<Unit>()
            cancelledCheck(h, gate)

            val owner = async { h.run() }
            val joiner = async { h.run() }
            advanceTimeBy(30)
            runCurrent()
            joiner.cancel()
            gate.complete(Unit)

            assertEquals(4, owner.await().report().checked)
            assertTrue(joiner.isCancelled)
        }

    @Test
    fun `a library that cannot be read is a failure and the progress goes idle`() =
        runTest {
            val h = UpdateHarness(this)
            h.save("a", "m0")
            h.serve("a", chapterList(3))
            h.library.failWith = AppError.Storage("The library could not be read.")

            val outcome = h.run()

            assertEquals("The library could not be read.", assertIs<Outcome.Failure>(outcome).error.message)
            assertFalse(h.runner.progress.value.running)
            assertNull(h.status.status.first())
        }

    @Test
    fun `an exception from inside the check is a failure and not a throw`() =
        runTest {
            val h = UpdateHarness(this, wrap = { ThrowingLibrary(it) })
            h.save("a", "m0")

            val outcome = h.run()

            val failure = assertIs<Outcome.Failure>(outcome)
            assertIs<AppError.Source>(failure.error)
            assertTrue(
                h.log.entries
                    .single()
                    .message
                    .contains("kaboom"),
            )
            assertFalse(h.runner.progress.value.running)
        }

    @Test
    fun `a status that cannot be recorded is logged and the report still arrives`() =
        runTest {
            val h = UpdateHarness(this, statusStore = RefusingStatusStore())
            h.save("a", "m0", known = 1)
            h.serve("a", chapterList(3))

            val outcome: Outcome<LibraryUpdateReport> = h.run()

            assertEquals(1, outcome.report().checked)
            assertTrue(h.log.entries.any { it.message.startsWith("Library update could not record its result") })
        }
}
