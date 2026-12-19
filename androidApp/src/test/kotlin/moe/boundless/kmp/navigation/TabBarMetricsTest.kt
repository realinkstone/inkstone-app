package moe.boundless.kmp.navigation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TabBarMetricsTest {
    @Test
    fun `five tabs on a phone each get the widest slot or what is left of the window`() {
        assertEquals(65.6f, TabBarMetrics.slotDp(availableDp = 360f, count = 5), 1e-3f)
        assertEquals(TabBarMetrics.SLOT_MAX_DP, TabBarMetrics.slotDp(availableDp = 600f, count = 5), 1e-3f)
    }

    @Test
    fun `a window too small for the margins gives a slot of nothing and never a negative one`() {
        assertEquals(0f, TabBarMetrics.slotDp(availableDp = 10f, count = 5), 1e-6f)
    }

    @Test
    fun `no tabs do not divide by zero`() {
        assertEquals(TabBarMetrics.SLOT_MAX_DP, TabBarMetrics.slotDp(availableDp = 360f, count = 0), 1e-3f)
    }

    @Test
    fun `a slot keeps its word from 56 dp up`() {
        assertTrue(TabBarMetrics.showsLabels(65.6f))
        assertTrue(TabBarMetrics.showsLabels(56f))
        assertFalse(TabBarMetrics.showsLabels(55.9f))
        assertFalse(TabBarMetrics.showsLabels(41f))
    }

    @Test
    fun `the lens sits an inset from the start edge at the first tab and a slot further for each after`() {
        assertEquals(4f, TabBarMetrics.lensOffsetPx(position = 0f, slotPx = 100f, insetPx = 4f, rtl = false), 1e-6f)
        assertEquals(304f, TabBarMetrics.lensOffsetPx(position = 3f, slotPx = 100f, insetPx = 4f, rtl = false), 1e-6f)
        assertEquals(154f, TabBarMetrics.lensOffsetPx(position = 1.5f, slotPx = 100f, insetPx = 4f, rtl = false), 1e-6f)
    }

    @Test
    fun `the lens runs the other way from the start edge in a right to left window`() {
        assertEquals(-4f, TabBarMetrics.lensOffsetPx(position = 0f, slotPx = 100f, insetPx = 4f, rtl = true), 1e-6f)
        assertEquals(-304f, TabBarMetrics.lensOffsetPx(position = 3f, slotPx = 100f, insetPx = 4f, rtl = true), 1e-6f)
    }

    @Test
    fun `the footprint is the capsule and the gap under it`() {
        assertEquals(74f, TabBarMetrics.footprint.value, 1e-6f)
    }

    @Test
    fun `a notice rides the footprint and a gap above the seat its scaffold gives it while the bar is shown`() {
        val inset = 48f
        val lift = TabBarMetrics.noticeLiftDp(barLiftDp = TabBarMetrics.footprint.value + inset, insetDp = inset, continueDp = 0f)

        assertEquals(TabBarMetrics.footprint.value + TabBarMetrics.NOTICE_GAP_DP, lift, 1e-6f)
    }

    @Test
    fun `a notice drops to the gap alone when the bar is away`() {
        assertEquals(TabBarMetrics.NOTICE_GAP_DP, TabBarMetrics.noticeLiftDp(barLiftDp = 48f, insetDp = 48f, continueDp = 0f), 1e-6f)
    }

    @Test
    fun `a notice clears the Continue button and the gap above it`() {
        val bare = TabBarMetrics.noticeLiftDp(barLiftDp = 122f, insetDp = 48f, continueDp = 0f)
        val withButton = TabBarMetrics.noticeLiftDp(barLiftDp = 122f, insetDp = 48f, continueDp = 52f)

        assertEquals(52f + TabBarMetrics.CONTINUE_GAP_DP, withButton - bare, 1e-6f)
    }

    @Test
    fun `a bar lift under the inset never pulls a notice below its seat`() {
        assertEquals(TabBarMetrics.NOTICE_GAP_DP, TabBarMetrics.noticeLiftDp(barLiftDp = 10f, insetDp = 48f, continueDp = 0f), 1e-6f)
    }

    @Test
    fun `a page notice ends where the notice of the shell itself would`() {
        for (inset in listOf(0f, 24f, 48f)) {
            for (barLift in listOf(inset, inset + TabBarMetrics.footprint.value)) {
                val page = inset + TabBarMetrics.noticeLiftDp(barLiftDp = barLift, insetDp = inset, continueDp = 0f)

                assertEquals(barLift + TabBarMetrics.NOTICE_GAP_DP, page, 1e-6f)
            }
        }
    }
}
