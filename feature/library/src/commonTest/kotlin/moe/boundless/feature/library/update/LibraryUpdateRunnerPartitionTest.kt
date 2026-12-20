@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.feature.library.update

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.library.LibraryUpdateProgress
import moe.boundless.core.model.library.NotRunReason
import moe.boundless.core.model.library.UpdateTrigger
import moe.boundless.data.testing.testInstalled
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The partition, progress and result order groups of the Flutter `library_update_sweep_test`. */
class LibraryUpdateRunnerPartitionTest {
    @Test
    fun `missing and disabled and locked titles are never fetched`() =
        runTest {
            val h =
                UpdateHarness(
                    this,
                    sources =
                        listOf(
                            testInstalled("off", enabled = false),
                            testInstalled("adult", rating = SourceContentRating.Restricted),
                            testInstalled("on"),
                        ),
                )
            h.save("gone", "c")
            h.save("off", "d")
            h.save("adult", "x")
            h.save("on", "e")
            val fetched = mutableListOf<String>()
            h.serve("on") { id ->
                fetched += id
                Outcome.Success(chapterList(3))
            }
            h.serve("off") { error("never asked") }
            h.serve("adult") { error("never asked") }
            // Inkstone opens restricted content by default, so the lock is built on purpose.
            h.content.set(ContentRules(ContentSettings(unrestrictedUnlocked = false)))

            val report = h.report()

            assertEquals(listOf("e"), fetched)
            assertEquals(listOf("on"), h.sourceRuntime.requested)
            assertEquals(1, report.checked)
            assertEquals(1, report.skippedMissing)
            assertEquals(2, report.skippedDisabled)
            assertEquals(0, report.skippedUnreachable)
            assertEquals(3, report.skipped)
            assertFalse(h.runner.progress.value.running)
        }

    @Test
    fun `checked leaves out skipped titles and keeps failed ones`() =
        runTest {
            val h = UpdateHarness(this)
            h.save("gone", "x")
            h.save("a", "good", "bad")
            h.serve("a") { id -> if (id == "bad") Outcome.Failure(AppError.Source("no")) else Outcome.Success(chapterList(3)) }

            val report = h.report()

            assertEquals(2, report.checked)
            assertEquals(1, report.failed)
            assertEquals(1, report.skipped)
            val status = assertNotNull(h.status.status.first())
            assertEquals(2, status.checked)
            assertEquals(1, status.skipped)
            assertEquals(1, status.skippedMissing)
            assertEquals(1, status.failed)
            assertNotNull(status.durationMs)
            assertEquals(UpdateTrigger.Manual, status.trigger)
            assertEquals(2, status.sources["a"]?.checked)
        }

    @Test
    fun `an empty library ends at once and records nothing`() =
        runTest {
            val h = UpdateHarness(this)
            h.serve("a", chapterList(3))

            val report = h.report()

            assertEquals(NotRunReason.EmptyLibrary, report.notRun)
            assertEquals(0, report.checked)
            assertFalse(h.runner.progress.value.running)
            assertNull(h.status.status.first())
            assertEquals(emptyList(), h.sourceRuntime.requested)
        }

    @Test
    fun `the progress climbs to the total and ends idle`() =
        runTest {
            val h = UpdateHarness(this)
            h.save("a", *Array(10) { "m$it" }, known = 3)
            h.serve("a") { id ->
                delay(5)
                when (id) {
                    "m4" -> Outcome.Failure(AppError.Source("x"))
                    "m0" -> Outcome.Success(chapterList(5))
                    else -> Outcome.Success(chapterList(3))
                }
            }
            val seen = mutableListOf<LibraryUpdateProgress>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { h.runner.progress.toList(seen) }

            val report = h.report()

            assertTrue(seen.first().let { !it.running })
            assertTrue(seen.any { it.running && it.total == 10 })
            var lastDone = 0
            for (progress in seen.dropLast(1)) {
                assertTrue(progress.done >= lastDone)
                lastDone = progress.done
            }
            assertEquals(10, seen.maxOf { it.done })
            assertEquals(1, seen.maxOf { it.failed })
            assertEquals(1, seen.maxOf { it.updated })
            assertEquals(LibraryUpdateProgress.Idle, seen.last())
            assertEquals(1, report.updated)
            assertEquals(1, report.failed)
        }

    @Test
    fun `skipped titles count in the progress`() =
        runTest {
            val h = UpdateHarness(this)
            h.save("gone", "x", "y")
            h.save("a", "m0")
            h.serve("a") {
                delay(10)
                Outcome.Success(chapterList(3))
            }
            val seen = mutableListOf<LibraryUpdateProgress>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { h.runner.progress.toList(seen) }

            h.run()

            assertTrue(seen.any { it.running && it.total == 1 && it.skipped == 2 })
        }

    @Test
    fun `fast first and slow first give the same library`() =
        runTest {
            suspend fun sweepWith(latency: (Int) -> Long): List<List<Any?>> {
                val h = UpdateHarness(this)
                for (i in 0 until 12) h.save(if (i % 2 == 0) "a" else "b", "m$i", known = 2)
                for (source in listOf("a", "b")) {
                    h.serve(source) { id ->
                        val i = id.removePrefix("m").toInt()
                        delay(latency(i))
                        Outcome.Success(chapterList(3 + i % 4))
                    }
                }
                h.report()
                val candidates = (h.library.updateCandidates() as Outcome.Success).value.associateBy { it.series }
                return (0 until 12).map { i ->
                    val series = SeriesRef(if (i % 2 == 0) "a" else "b", "m$i")
                    val entry = h.library.get(series)
                    listOf(
                        entry?.knownChapterCount,
                        entry?.newChapterCount,
                        entry?.latestChapterAtEpochMillis,
                        candidates[series]?.nextExpectedAtEpochMillis,
                    )
                }
            }

            val ascending = sweepWith { 2L + it * 3 }
            val descending = sweepWith { 2L + (11 - it) * 3 }

            assertEquals(ascending, descending)
            assertTrue(ascending.all { (it[0] as Int) >= 3 })
        }
}
