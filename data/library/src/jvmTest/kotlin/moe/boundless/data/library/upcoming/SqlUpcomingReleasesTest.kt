package moe.boundless.data.library.upcoming

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.ChapterObservation
import moe.boundless.core.model.library.ReleaseConfidence
import moe.boundless.core.model.library.ReleaseEstimate
import moe.boundless.data.library.entries.value
import moe.boundless.data.library.entries.withEnv
import moe.boundless.data.testing.testNewEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The Upcoming read: the saved titles that have an estimate, with the shelves they are on. */
class SqlUpcomingReleasesTest {
    private val a = SeriesRef("ext", "a")
    private val b = SeriesRef("ext", "b")

    @Test
    fun `only titles with an estimate come back, with their estimate and shelves`() =
        runTest {
            withEnv {
                val shelf = shelves.create("Weekly").value()
                library.add(testNewEntry("a", known = null, categoryIds = setOf(shelf.id)))
                library.add(testNewEntry("b", known = null))
                val estimate =
                    ReleaseEstimate(
                        intervalMs = 604_800_000L,
                        nextExpectedAtEpochMillis = 9_000L,
                        sampleSize = 6,
                        confidence = ReleaseConfidence.High,
                        deviationMs = 3_600_000L,
                        habitualWeekday = 3,
                    )
                library.applyObservations(listOf(ChapterObservation(a, 3, null, estimate), ChapterObservation(b, 3, null, null)), 1L)

                val read = SqlUpcomingReleases(db.database, dispatchers, log).titles()

                val titles = assertIs<Outcome.Success<List<UpcomingTitle>>>(read).value
                assertEquals(listOf(a), titles.map { it.series })
                assertEquals(estimate, titles.single().estimate)
                assertEquals(setOf(shelf.id), titles.single().categoryIds)
                assertTrue(titles.none { it.series == b })
            }
        }
}
