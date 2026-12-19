@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.feature.library.update

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.ChapterObservation
import moe.boundless.core.model.library.LibraryUpdateRequest
import moe.boundless.core.model.library.LibraryUpdateSettings
import moe.boundless.core.model.library.ObservationResult
import moe.boundless.core.model.library.UpdateCandidate
import moe.boundless.core.model.library.UpdateTrigger
import moe.boundless.data.library.LibraryRepository
import moe.boundless.data.testing.FakeLibrary
import moe.boundless.data.testing.scaledBudget
import moe.boundless.data.testing.testInstalled
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/** A library that lists the candidates it was given and counts the writes, without the cost of the fake's maps. */
private class ScaleLibrary(
    inner: FakeLibrary,
    private val candidates: List<UpdateCandidate>,
) : LibraryRepository by inner {
    var batches = 0
    var written = 0
    var largestBatch = 0

    override suspend fun updateCandidates(): Outcome<List<UpdateCandidate>> = Outcome.Success(candidates)

    override suspend fun applyObservations(
        observations: List<ChapterObservation>,
        checkedAtEpochMillis: Long,
    ): Outcome<ObservationResult> {
        batches++
        written += observations.size
        if (observations.size > largestBatch) largestBatch = observations.size
        return Outcome.Success(ObservationResult(arrivals = emptyList(), changedTitles = 0))
    }

    override suspend fun markChecked(
        series: Collection<SeriesRef>,
        checkedAtEpochMillis: Long,
    ): Outcome<Unit> = Outcome.Success(Unit)
}

/** The budget of the update check: a library of ten thousand titles, and a run that never holds more than a batch. */
class LibraryUpdateRunnerBudgetTest {
    @Test
    fun `ten thousand titles go through the partition and the lanes within the budget`() =
        runTest {
            val sources = List(4) { "s$it" }
            val candidates =
                List(10_000) { index ->
                    UpdateCandidate(
                        series = SeriesRef(sources[index % sources.size], "m$index"),
                        title = "Title $index",
                        contentRating = null,
                        status = MangaStatus.Ongoing,
                        knownChapterCount = 3,
                        hasBeenOpened = true,
                        nextExpectedAtEpochMillis = null,
                        categoryIds = emptyList(),
                        lastCheckedAtEpochMillis = 0L,
                    )
                }
            lateinit var library: ScaleLibrary
            val h =
                UpdateHarness(
                    this,
                    sources = sources.map { testInstalled(it) },
                    wrap = { ScaleLibrary(it, candidates).also { scale -> library = scale } },
                )
            for (source in sources) h.serve(source, chapterList(3))

            val began = TimeSource.Monotonic.markNow()
            val report = h.report()
            val elapsed = began.elapsedNow()

            assertEquals(10_000, report.checked)
            assertEquals(0, report.failed)
            assertTrue(elapsed < scaledBudget(500.milliseconds), "took $elapsed")
            assertEquals(10_000, library.written)
            // Results are written eight at a time, so the run holds a batch and never the chapter lists of the library.
            assertTrue(library.largestBatch <= UpdateLimits().flushEvery)
            assertEquals(1_250, library.batches)
        }

    @Test
    fun `ten thousand titles that the settings skip are partitioned within the budget`() =
        runTest {
            val candidates =
                List(10_000) { index ->
                    UpdateCandidate(
                        series = SeriesRef(if (index % 2 == 0) "here" else "gone", "m$index"),
                        title = "Title $index",
                        contentRating = null,
                        status = MangaStatus.Completed,
                        knownChapterCount = 3,
                        hasBeenOpened = false,
                        nextExpectedAtEpochMillis = null,
                        categoryIds = listOf("shelf-${index % 7}", "deleted"),
                        lastCheckedAtEpochMillis = 0L,
                    )
                }
            val h =
                UpdateHarness(
                    this,
                    sources = listOf(testInstalled("here")),
                    settings =
                        LibraryUpdateSettings(autoCheckEnabled = true, skipCompletedTitles = true),
                    wrap = { ScaleLibrary(it, candidates) },
                )
            h.serve("here", chapterList(3))

            val began = TimeSource.Monotonic.markNow()
            val report = h.report(LibraryUpdateRequest(UpdateTrigger.Background))
            val elapsed = began.elapsedNow()

            assertEquals(0, report.checked)
            assertEquals(5_000, report.skippedMissing)
            assertEquals(5_000, report.skipped - report.skippedMissing)
            assertTrue(elapsed < scaledBudget(500.milliseconds), "took $elapsed")
        }
}
