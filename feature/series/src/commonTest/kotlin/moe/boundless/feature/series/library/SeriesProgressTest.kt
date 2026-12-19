package moe.boundless.feature.series.library

import moe.boundless.feature.series.SERIES
import moe.boundless.feature.series.SeriesFixture
import moe.boundless.feature.series.chaptersOf
import moe.boundless.feature.series.runSeriesTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The progress of a chapter the reader opened and did not finish, on its row and on the Continue button. */
class SeriesProgressTest {
    private fun SeriesFixture.fractions(): Map<String, Double> = state.chapters.rows.associate { it.id to it.progressFraction }

    @Test
    fun `a chapter in progress shows how far the reader got and the others show none`() =
        runSeriesTest(chapters = chaptersOf(4)) {
            readMarks.set(SERIES, readState(at = anchorAt("c2", progress = 0.45), inProgress = mapOf("c2" to 0.45, "c3" to 0.1)))
            settle()

            assertEquals(mapOf("c1" to 0.0, "c2" to 0.45, "c3" to 0.1, "c4" to 0.0), fractions())
        }

    @Test
    fun `a finished chapter shows no progress whatever was saved`() =
        runSeriesTest(chapters = chaptersOf(3)) {
            readMarks.set(SERIES, readState(read = setOf("c2"), inProgress = mapOf("c2" to 0.7)))
            settle()

            assertEquals(0.0, fractions().getValue("c2"))
        }

    @Test
    fun `progress changing while the page is open updates the row`() =
        runSeriesTest(chapters = chaptersOf(3)) {
            readMarks.set(SERIES, readState(inProgress = mapOf("c1" to 0.2)))
            settle()
            assertEquals(0.2, fractions().getValue("c1"))

            readMarks.set(SERIES, readState(inProgress = mapOf("c1" to 0.6)))
            settle()
            assertEquals(0.6, fractions().getValue("c1"))

            readMarks.set(SERIES, readState(read = setOf("c1")))
            settle()
            assertEquals(0.0, fractions().getValue("c1"))
        }

    @Test
    fun `the button says where the reader stopped`() =
        runSeriesTest(chapters = chaptersOf(4)) {
            readMarks.set(SERIES, readState(at = anchorAt("c3", progress = 0.45), inProgress = mapOf("c3" to 0.45)))
            settle()

            assertEquals("c3", state.resume?.chapterId)
            assertEquals(0.45, state.resume?.progressFraction)
            assertEquals(true, state.resume?.isContinue)
        }

    @Test
    fun `the button starts a chapter after a finished one from the top`() =
        runSeriesTest(chapters = chaptersOf(4)) {
            readMarks.set(SERIES, readState(read = setOf("c3"), at = anchorAt("c3", progress = 1.0)))
            settle()

            assertEquals("c4", state.resume?.chapterId)
            assertEquals(0.0, state.resume?.progressFraction)
            assertEquals(true, state.resume?.isContinue)
        }

    @Test
    fun `the button of a reader who has not started shows no progress`() =
        runSeriesTest(chapters = chaptersOf(4)) {
            assertEquals(0.0, state.resume?.progressFraction)
            assertEquals(false, state.resume?.isContinue)
        }
}
