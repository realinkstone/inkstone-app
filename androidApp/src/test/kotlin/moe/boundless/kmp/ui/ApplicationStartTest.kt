package moe.boundless.kmp.ui

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.kmp.LAUNCH_SWEEP_DELAY
import moe.boundless.kmp.launchUpdateSweepAfterDelay
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** The start of the update check at launch, which lives in the application class (`BoundlessApplication`). */
@OptIn(ExperimentalCoroutinesApi::class)
class ApplicationStartTest {
    @Test
    fun `the update check waits five seconds so it is off the start path`() =
        runTest {
            assertEquals(5.seconds, LAUNCH_SWEEP_DELAY)
            var runs = 0
            launchUpdateSweepAfterDelay(onFailure = {}) { runs++ }

            advanceTimeBy(5.seconds - 1.milliseconds)
            runCurrent()
            assertEquals(0, runs, "ran before five seconds")

            advanceTimeBy(1.milliseconds)
            runCurrent()
            assertEquals(1, runs)
        }

    @Test
    fun `a sweep that fails is reported and does not take the scope with it`() =
        runTest {
            val failures = mutableListOf<Exception>()
            val job = launchUpdateSweepAfterDelay(onFailure = { failures += it }) { error("the keystore is locked") }

            advanceTimeBy(LAUNCH_SWEEP_DELAY)
            runCurrent()

            assertEquals(listOf("the keystore is locked"), failures.map { it.message })
            assertTrue(job.isCompleted && !job.isCancelled, "the failure ended the job")
        }

    @Test
    fun `cancelling the scope before the delay is over cancels the check`() =
        runTest {
            var runs = 0
            val failures = mutableListOf<Exception>()
            val job = launchUpdateSweepAfterDelay(onFailure = { failures += it }) { runs++ }

            job.cancel()
            advanceTimeBy(LAUNCH_SWEEP_DELAY * 2)
            runCurrent()

            assertEquals(0, runs)
            assertTrue(failures.isEmpty(), "a cancellation was reported as a failure")
        }

    @Test
    fun `a cancellation inside the sweep is not reported as a failure`() =
        runTest {
            val failures = mutableListOf<Exception>()
            val job = launchUpdateSweepAfterDelay(onFailure = { failures += it }) { throw CancellationException("stopped") }

            advanceTimeBy(LAUNCH_SWEEP_DELAY)
            runCurrent()

            assertTrue(failures.isEmpty(), "a cancellation was reported as a failure")
            assertTrue(job.isCancelled)
        }
}
