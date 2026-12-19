package moe.boundless.kmp.series.page

import moe.boundless.kmp.ui.adaptive.WindowWidthClass
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Port of "splits Info from Chapters at tablet widths" from `series_ipad_layout_test`. The Flutter test split at 800 on four iPad
 * sizes; the design moves the line to 840 dp for every window (section 17), so the widths here are the same devices measured by
 * that rule: an 11 inch iPad in portrait (834) is one column, every other tablet size is two panes.
 */
class SeriesLayoutTest {
    @Test
    fun `a phone is one column`() {
        assertEquals(SeriesLayout.SinglePane, seriesLayoutForWidthDp(402))
        assertEquals(SeriesLayout.SinglePane, seriesLayoutForWidthDp(360))
    }

    @Test
    fun `a window just below 840 dp is still one column`() {
        assertEquals(SeriesLayout.SinglePane, seriesLayoutForWidthDp(839))
        assertEquals(SeriesLayout.SinglePane, seriesLayoutForWidthDp(834))
        assertEquals(SeriesLayout.SinglePane, seriesLayoutForWidthDp(600))
    }

    @Test
    fun `from 840 dp the details are split from the chapters`() {
        assertEquals(SeriesLayout.TwoPane, seriesLayoutForWidthDp(840))
        assertEquals(SeriesLayout.TwoPane, seriesLayoutForWidthDp(1032))
        assertEquals(SeriesLayout.TwoPane, seriesLayoutForWidthDp(1194))
        assertEquals(SeriesLayout.TwoPane, seriesLayoutForWidthDp(1376))
    }

    @Test
    fun `a phone in landscape wide enough gets two panes because the window decides not the device`() {
        assertEquals(SeriesLayout.TwoPane, seriesLayoutForWidthDp(874))
        assertEquals(SeriesLayout.SinglePane, seriesLayoutForWidthDp(800))
    }

    @Test
    fun `the layout follows the window width class`() {
        assertEquals(SeriesLayout.SinglePane, seriesLayoutFor(WindowWidthClass.Compact))
        assertEquals(SeriesLayout.SinglePane, seriesLayoutFor(WindowWidthClass.Medium))
        assertEquals(SeriesLayout.TwoPane, seriesLayoutFor(WindowWidthClass.Expanded))
    }

    @Test
    fun `the details pane is a third of the window within 360 and 420 dp`() {
        assertEquals(360f, infoPaneWidthDp(840f))
        assertEquals(360f, infoPaneWidthDp(1032f))
        assertEquals(1194f * 0.34f, infoPaneWidthDp(1194f))
        assertEquals(420f, infoPaneWidthDp(1376f))
        assertEquals(420f, infoPaneWidthDp(2000f))
    }

    @Test
    fun `the synopsis collapses to four lines`() {
        assertEquals(4, SYNOPSIS_COLLAPSED_LINES)
    }
}
