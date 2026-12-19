package moe.boundless.kmp.series.page

import kotlin.test.Test
import kotlin.test.assertEquals

class SeriesDockMetricsTest {
    @Test
    fun `the dock is a 58 dp capsule of 100 dp parts inside a 5 dp pad, as on Apple`() {
        assertEquals(58f, SeriesDockMetrics.HEIGHT_DP)
        assertEquals(100f, SeriesDockMetrics.SEGMENT_MAX_DP)
        assertEquals(5f, SeriesDockMetrics.PAD_DP)
        assertEquals(310f, SeriesDockMetrics.widthDp(segmentDp = 100f, count = 3))
        assertEquals(210f, SeriesDockMetrics.widthDp(segmentDp = 100f, count = 2))
    }

    @Test
    fun `three parts keep their width on a phone and shrink to fit a narrow window`() {
        assertEquals(100f, SeriesDockMetrics.segmentDp(availableDp = 360f, count = 3), 1e-4f)
        assertEquals(92.667f, SeriesDockMetrics.segmentDp(availableDp = 320f, count = 3), 1e-3f)
    }

    @Test
    fun `a window with no room gives no negative part`() {
        assertEquals(0f, SeriesDockMetrics.segmentDp(availableDp = 20f, count = 3), 1e-6f)
    }

    @Test
    fun `the lens sits a pad from the start edge at the first part and a part further for each after`() {
        assertEquals(5f, SeriesDockMetrics.lensOffsetPx(position = 0f, segmentPx = 100f, padPx = 5f, rtl = false), 1e-6f)
        assertEquals(205f, SeriesDockMetrics.lensOffsetPx(position = 2f, segmentPx = 100f, padPx = 5f, rtl = false), 1e-6f)
        assertEquals(-205f, SeriesDockMetrics.lensOffsetPx(position = 2f, segmentPx = 100f, padPx = 5f, rtl = true), 1e-6f)
    }
}
