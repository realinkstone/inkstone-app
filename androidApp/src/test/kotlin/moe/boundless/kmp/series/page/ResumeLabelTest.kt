package moe.boundless.kmp.series.page

import moe.boundless.feature.series.ResumeAction
import moe.boundless.kmp.R
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The label of the Continue button with and without the saved percent (design section 5.4). */
class ResumeLabelTest {
    private fun continueAt(fraction: Double) = ResumeAction("c5", "Chapter 5", isContinue = true, progressFraction = fraction)

    @Test
    fun `a chapter from the top says continue without a percent`() {
        val label = continueAt(0.0).label()
        assertEquals(R.string.series_continue_with, label.res)
        assertNull(label.percent)
    }

    @Test
    fun `a chapter in progress says continue with the percent`() {
        val label = continueAt(0.45).label()
        assertEquals(R.string.series_continue_with_percent, label.res)
        assertEquals(45, label.percent)
    }

    @Test
    fun `the percent is rounded to a whole number`() {
        assertEquals(46, continueAt(0.456).savedPercent())
        assertEquals(45, continueAt(0.454).savedPercent())
    }

    @Test
    fun `a chapter barely begun still says one percent`() {
        assertEquals(1, continueAt(0.01).savedPercent())
    }

    @Test
    fun `a position under half a percent is a chapter from the top`() {
        assertNull(continueAt(0.004).savedPercent())
        assertEquals(R.string.series_continue_with, continueAt(0.004).label().res)
    }

    @Test
    fun `ninety eight percent is the last one shown`() {
        assertEquals(98, continueAt(0.98).savedPercent())
    }

    @Test
    fun `a chapter as good as finished says no percent`() {
        assertNull(continueAt(0.99).savedPercent())
        assertNull(continueAt(1.0).savedPercent())
        assertEquals(R.string.series_continue_with, continueAt(1.0).label().res)
    }

    @Test
    fun `a button that starts the title says start reading without a percent`() {
        val start = ResumeAction("c1", "Chapter 1", isContinue = false)
        assertEquals(R.string.series_start_with, start.label().res)
        assertNull(start.label().percent)
    }

    @Test
    fun `a start button never quotes a position`() {
        val start = ResumeAction("c1", "Chapter 1", isContinue = false, progressFraction = 0.6)
        assertNull(start.savedPercent())
        assertEquals(R.string.series_start_with, start.label().res)
    }

    @Test
    fun `a fraction that is not a number says no percent`() {
        assertNull(continueAt(Double.NaN).savedPercent())
    }
}
