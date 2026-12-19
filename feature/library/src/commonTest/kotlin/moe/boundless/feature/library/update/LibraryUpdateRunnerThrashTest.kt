@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.feature.library.update

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.data.testing.testInstalled
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** A check over many sources works on a few at a time, so each pays for one engine load and not one per title. */
class LibraryUpdateRunnerThrashTest {
    private val ids = ('a'..'j').map { it.toString() }

    @Test
    fun `the open set holds the engine cap minus two sources`() {
        assertEquals(4, UpdateLimits().openCap)
        assertEquals(1, UpdateLimits(openLanes = 0).openCap)
    }

    @Test
    fun `no more sources than the open set are worked on at once`() =
        runTest {
            val h = UpdateHarness(this, limits = UpdateLimits(global = 8, perSource = 1))
            val tracker = FetchTracker()
            for (id in ids) {
                h.save(id, *Array(3) { "$id$it" })
                h.serve(id) {
                    tracker.track(id) {
                        delay(20)
                        Outcome.Success(chapterList(3))
                    }
                }
            }

            val report = h.report()

            assertEquals(30, report.checked)
            assertEquals(4, tracker.maxGlobal)
        }

    @Test
    fun `a source that is served keeps its engine until its titles are done`() =
        runTest {
            val runtime = EvictingRuntime(maxLoaded = 6, sourceIds = ids.toSet()) { Outcome.Success(chapterList(3)) }
            val h =
                UpdateHarness(
                    this,
                    sources = ids.map { testInstalled(it) },
                    limits = UpdateLimits(global = 6, perSource = 2),
                    runtime = runtime,
                )
            for (id in ids) h.save(id, *Array(5) { "$id$it" })

            val report = h.report()

            assertEquals(50, report.checked)
            assertEquals(0, report.failed)
            // Ten sources, five titles each: every source loads once and none is loaded again after another source pushed it out.
            assertEquals(ids.size, runtime.loads.size)
            assertEquals(ids.toSet(), runtime.loads.toSet())
        }

    @Test
    fun `a source outside the open set is not begun before an open one has drained`() =
        runTest {
            val h = UpdateHarness(this, limits = UpdateLimits(global = 1, perSource = 1))
            val tracker = FetchTracker()
            for (id in ids.take(6)) {
                h.save(id, *Array(4) { "$id$it" })
                h.serve(id) {
                    tracker.track(id) {
                        delay(5)
                        Outcome.Success(chapterList(3))
                    }
                }
            }

            val report = h.report()

            assertEquals(24, report.checked)
            // Four open sources of four titles each come first, whatever the order between them: the fifth and sixth wait.
            assertEquals(
                4,
                tracker.started
                    .take(16)
                    .toSet()
                    .size,
            )
        }

    @Test
    fun `every open source gets served while the others wait`() =
        runTest {
            val h = UpdateHarness(this, limits = UpdateLimits(global = 4, perSource = 1))
            val tracker = FetchTracker()
            for (id in ids.take(6)) {
                h.save(id, *Array(3) { "$id$it" })
                h.serve(id) {
                    tracker.track(id) {
                        delay(10)
                        Outcome.Success(chapterList(3))
                    }
                }
            }

            val report = h.report()

            assertEquals(18, report.checked)
            // The four open sources start before a fifth is let in: the first four starts are four different sources.
            assertEquals(
                4,
                tracker.started
                    .take(4)
                    .distinct()
                    .size,
            )
            assertTrue(
                tracker.started
                    .take(4)
                    .toSet()
                    .size == 4,
            )
        }

    @Test
    fun `a paused source gives its place to the next one`() =
        runTest {
            val h = UpdateHarness(this, limits = UpdateLimits(global = 4, perSource = 1, openLanes = 2))
            val tracker = FetchTracker()
            for (id in listOf("a", "b", "c", "d")) {
                h.save(id, *Array(2) { "$id$it" })
                h.serve(id) {
                    tracker.track(id) {
                        delay(10)
                        Outcome.Success(chapterList(3))
                    }
                }
            }
            val until = Instant.fromEpochMilliseconds(NOW) + 5.seconds
            h.lanes.pause("a", until)
            h.lanes.pause("b", until)

            val report = h.report()

            assertEquals(8, report.checked)
            assertEquals(setOf("c", "d"), tracker.started.take(4).toSet())
        }

    @Test
    fun `a source that trips gives its place to the next one`() =
        runTest {
            val h = UpdateHarness(this, limits = UpdateLimits(global = 2, perSource = 1, openLanes = 1, breakerThreshold = 2))
            h.save("bad", *Array(6) { "bad$it" })
            h.save("good", *Array(3) { "good$it" })
            h.serve("bad") { Outcome.Failure(AppError.Network("down")) }
            h.serve("good", chapterList(3))

            val report = h.report()

            assertEquals(3, report.checked - report.failed)
            assertEquals(4, report.skippedUnreachable)
        }
}
