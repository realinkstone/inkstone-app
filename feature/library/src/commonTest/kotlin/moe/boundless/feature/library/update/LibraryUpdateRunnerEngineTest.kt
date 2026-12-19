@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.feature.library.update

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import moe.boundless.data.testing.testInstalled
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The engine of a source can close between two of its titles, and a title can end in a cancellation that is not the check's. */
class LibraryUpdateRunnerEngineTest {
    @Test
    fun `a later title of a source still succeeds after its engine was closed for another source`() =
        runTest {
            val sourceIds = listOf("a", "b", "c")
            val runtime = EvictingRuntime(maxLoaded = 2, sourceIds = sourceIds.toSet()) { Outcome.Success(chapterList(3)) }
            val h =
                UpdateHarness(
                    this,
                    sources = sourceIds.map { testInstalled(it) },
                    limits = UpdateLimits(global = 1, perSource = 1),
                    runtime = runtime,
                )
            for (source in sourceIds) h.save(source, *Array(4) { "$source$it" })

            val report = h.report()

            // Three sources share two engines, so each source finds its engine closed by the time its next title comes round.
            assertTrue(runtime.closed.isNotEmpty())
            assertEquals(12, report.checked)
            assertEquals(0, report.failed)
            assertEquals(0, report.skippedUnreachable)
            assertEquals(12, runtime.answered)
        }

    @Test
    fun `every title asks the runtime for its source`() =
        runTest {
            val h = UpdateHarness(this)
            h.save("a", *Array(5) { "m$it" })
            h.serve("a", chapterList(3))

            h.report()

            assertEquals(List(5) { "a" }, h.sourceRuntime.requested)
        }

    @Test
    fun `a title that ends in a cancellation that is not the checks is a failed title`() =
        runTest {
            val h = UpdateHarness(this, limits = UpdateLimits(perSource = 1))
            h.save("a", "stray", "good")
            h.serve("a") { id -> if (id == "stray") throw CancellationException("not the check") else Outcome.Success(chapterList(3)) }

            val report = h.report()

            assertEquals(2, report.checked)
            assertEquals(1, report.failed)
            assertFalse(h.runner.progress.value.running)
        }
}
