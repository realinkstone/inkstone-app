package moe.boundless.data.sources.webview.challenge

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.data.sources.SourceLimits
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val A = "https://a.example"
private const val B = "https://b.example"

/** `pendingOrigins` is what background work watches to hold back requests to a site with a check open. */
@OptIn(ExperimentalCoroutinesApi::class)
class ChallengeCoordinatorOriginsTest {
    @Test
    fun `an idle coordinator has no pending origins`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            runCurrent()

            assertTrue(
                harness.coordinator.pendingOrigins.value
                    .isEmpty(),
            )
        }

    @Test
    fun `the origin being solved and the origins queued are pending`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            harness.ask("$A/one")
            harness.ask("$B/one")
            harness.ask("$A/two")
            runCurrent()

            assertEquals(setOf(A, B), harness.coordinator.pendingOrigins.value)
        }

    @Test
    fun `an origin stops being pending once its pages are solved`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            harness.ask("$A/one")
            harness.ask("$B/one")
            runCurrent()

            harness.clear(0)
            runCurrent()

            assertEquals(setOf(B), harness.coordinator.pendingOrigins.value)
            harness.clear(1)
            runCurrent()
            assertTrue(
                harness.coordinator.pendingOrigins.value
                    .isEmpty(),
            )
        }

    @Test
    fun `a failed solve empties the pending origins`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            harness.ask("$A/one")
            harness.ask("$B/one")
            runCurrent()

            harness.fail(0)
            runCurrent()

            assertTrue(
                harness.coordinator.pendingOrigins.value
                    .isEmpty(),
            )
        }

    @Test
    fun `a waiter that times out or cancels leaves the pending origins`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            val a = harness.ask("$A/one")
            harness.ask("$B/one")
            runCurrent()

            a.handle.cancel()
            runCurrent()
            assertEquals(setOf(B), harness.coordinator.pendingOrigins.value)

            advanceTimeBy(SourceLimits.challengeSolve)
            runCurrent()
            assertTrue(
                harness.coordinator.pendingOrigins.value
                    .isEmpty(),
            )
        }

    @Test
    fun `an origin stays pending until its session is saved`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            harness.ask("$A/one")
            runCurrent()

            harness.clear(0)
            runCurrent()

            // By the time the origin is released the session is already in the store.
            assertTrue(
                harness.coordinator.pendingOrigins.value
                    .isEmpty(),
            )
            assertEquals(A, harness.store.sessionFor(A)?.origin)
        }
}
