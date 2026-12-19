package moe.boundless.kmp.ui.adaptive

import androidx.window.core.layout.WindowSizeClass
import kotlin.test.Test
import kotlin.test.assertEquals

class WindowWidthClassTest {
    @Test
    fun `widths below 600 are compact`() {
        for (width in listOf(0, 320, 360, 411, 599)) {
            assertEquals(WindowWidthClass.Compact, WindowWidthClass.fromWidthDp(width), "width $width")
        }
    }

    @Test
    fun `widths from 600 up to 839 are medium`() {
        for (width in listOf(600, 720, 839)) {
            assertEquals(WindowWidthClass.Medium, WindowWidthClass.fromWidthDp(width), "width $width")
        }
    }

    @Test
    fun `widths from 840 are expanded`() {
        for (width in listOf(840, 1024, 1600)) {
            assertEquals(WindowWidthClass.Expanded, WindowWidthClass.fromWidthDp(width), "width $width")
        }
    }

    @Test
    fun `the lines are the Material window size class lines`() {
        assertEquals(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND, WindowWidthClass.MEDIUM_MIN_DP)
        assertEquals(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND, WindowWidthClass.EXPANDED_MIN_DP)
    }

    @Test
    fun `a window size class maps to the class of its width bucket`() {
        assertEquals(WindowWidthClass.Compact, WindowWidthClass.of(WindowSizeClass(0, 0)))
        assertEquals(WindowWidthClass.Medium, WindowWidthClass.of(WindowSizeClass(600, 480)))
        assertEquals(WindowWidthClass.Expanded, WindowWidthClass.of(WindowSizeClass(840, 480)))
        assertEquals(WindowWidthClass.Expanded, WindowWidthClass.of(WindowSizeClass(1200, 900)))
    }
}
