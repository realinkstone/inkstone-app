@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.feature.library.update

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceChapter
import moe.boundless.data.testing.testInstalled
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

/** The timeout and breaker groups of the Flutter `library_update_sweep_test`. */
class LibraryUpdateRunnerBreakerTest {
    @Test
    fun `a title that never answers fails at the timeout`() =
        runTest {
            val h = UpdateHarness(this, limits = UpdateLimits(titleTimeout = 40.milliseconds))
            h.save("a", "hang", "ok")
            val never = CompletableDeferred<Outcome<List<SourceChapter>>>()
            h.serve("a") { id -> if (id == "hang") never.await() else Outcome.Success(chapterList(3)) }

            val report = h.report()

            assertEquals(2, report.checked)
            assertEquals(1, report.failed)
            assertTrue(testScheduler.currentTime < 1_500)
            assertEquals(
                40L,
                h.status.status
                    .first()
                    ?.sources
                    ?.get("a")
                    ?.elapsedMs,
            )
        }

    @Test
    fun `three failures in a row cut the rest of that source only`() =
        runTest {
            val h = UpdateHarness(this, limits = UpdateLimits(perSource = 1))
            val tracker = FetchTracker()
            h.save("dead", *Array(6) { "d$it" })
            h.save("ok", *Array(4) { "o$it" })
            h.serve("dead") {
                tracker.track("dead") {
                    delay(5)
                    Outcome.Failure(AppError.Source("down"))
                }
            }
            h.serve("ok") {
                tracker.track("ok") {
                    delay(5)
                    Outcome.Success(chapterList(3))
                }
            }

            val report = h.report()

            assertEquals(3, tracker.started.count { it == "dead" })
            assertEquals(3, report.failed)
            assertEquals(3, report.skippedUnreachable)
            assertEquals(3 + 4, report.checked)
            assertEquals(3, report.skipped)
            val dead = assertNotNull(report.sources["dead"])
            assertTrue(dead.tripped)
            assertEquals(3, dead.failed)
            assertFalse(assertNotNull(report.sources["ok"]).tripped)
        }

    @Test
    fun `a success resets the count so scattered failures never trip`() =
        runTest {
            val h = UpdateHarness(this, limits = UpdateLimits(perSource = 1))
            h.save("a", *Array(8) { "m$it" })
            h.serve("a") { id ->
                if (id.removePrefix("m").toInt() % 3 != 2) Outcome.Failure(AppError.Source("flaky")) else Outcome.Success(chapterList(3))
            }

            val report = h.report()

            assertEquals(0, report.skippedUnreachable)
            assertEquals(8, report.checked)
            assertEquals(6, report.failed)
        }

    @Test
    fun `an engine that will not load is tried three times and not once per title`() =
        runTest {
            val h = UpdateHarness(this)
            h.save("broken", *Array(6) { "m$it" })
            h.installed.add(testInstalled("broken"))
            h.sourceRuntime.loadFailures["broken"] = AppError.Source("cannot load")

            val report = h.report()

            assertEquals(3, h.sourceRuntime.requested.size)
            assertEquals(3, report.failed)
            assertEquals(3, report.skippedUnreachable)
        }

    @Test
    fun `a source that throws is a failed title and the check goes on`() =
        runTest {
            val h = UpdateHarness(this)
            h.save("a", "bad", "good")
            h.serve("a") { id -> if (id == "bad") error("boom") else Outcome.Success(chapterList(3)) }

            val report = h.report()

            assertEquals(2, report.checked)
            assertEquals(1, report.failed)
            assertTrue(h.log.entries.any { it.message.contains("boom") })
        }

    @Test
    fun `an unreachable source does not fail the check`() =
        runTest {
            val h = UpdateHarness(this, limits = UpdateLimits(perSource = 1))
            h.save("dead", *Array(5) { "d$it" })
            h.serve("dead") { Outcome.Failure(AppError.Network("offline")) }

            val report = h.run().report()

            assertEquals(3, report.checked)
            assertEquals(2, report.skippedUnreachable)
            assertEquals(
                2,
                h.status.status
                    .first()
                    ?.skippedUnreachable,
            )
        }
}
