package moe.boundless.kmp.navigation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SummonStripTest {
    @Test
    fun `the strip is 24 dp with no system gesture inset`() {
        assertEquals(24f, summonStripWidth(0f))
    }

    @Test
    fun `the strip reaches past the system gesture inset`() {
        assertEquals(104f, summonStripWidth(80f))
        assertEquals(48f, summonStripWidth(24f))
    }

    @Test
    fun `the strip is never narrower than 24 dp`() {
        assertEquals(24f, summonStripWidth(-10f))
    }

    @Test
    fun `a touch at 60 starts in the strip past an inset of 80 and not past an inset of 0`() {
        // The Android case of root_shell_drawer_test: with an inset of 80 the drag from x 60 opens it, without the inset it does not.
        assertTrue(startsInSummonStrip(x = 60f, windowWidthPx = 800f, stripWidthPx = summonStripWidth(80f), rtl = false))
        assertFalse(startsInSummonStrip(x = 60f, windowWidthPx = 800f, stripWidthPx = summonStripWidth(0f), rtl = false))
    }

    @Test
    fun `the strip is the leading edge so a right to left window has it on the right`() {
        assertTrue(startsInSummonStrip(x = 790f, windowWidthPx = 800f, stripWidthPx = 24f, rtl = true))
        assertFalse(startsInSummonStrip(x = 10f, windowWidthPx = 800f, stripWidthPx = 24f, rtl = true))
        assertFalse(startsInSummonStrip(x = 790f, windowWidthPx = 800f, stripWidthPx = 24f, rtl = false))
    }

    @Test
    fun `an inward mostly horizontal drag past the slop counts`() {
        val swipe = EdgeSwipe(rtl = false, slopPx = 8f)

        assertFalse(swipe.move(5f, 0f))
        assertTrue(swipe.move(10f, 1f))
    }

    @Test
    fun `a drag shorter than the slop does not count`() {
        val swipe = EdgeSwipe(rtl = false, slopPx = 8f)

        assertFalse(swipe.move(7f, 0f))
    }

    @Test
    fun `a vertical drag in the strip does nothing`() {
        val swipe = EdgeSwipe(rtl = false, slopPx = 8f)

        assertFalse(swipe.move(6f, -200f))
    }

    @Test
    fun `a drag that is not clearly horizontal does not count until it is`() {
        val swipe = EdgeSwipe(rtl = false, slopPx = 8f)

        assertFalse(swipe.move(30f, 25f))
        // Sixty across and twenty five down is more than 1.5 times as wide as it is tall.
        assertTrue(swipe.move(30f, 0f))
    }

    @Test
    fun `a leftward drag does nothing in a left to right window`() {
        val swipe = EdgeSwipe(rtl = false, slopPx = 8f)

        assertFalse(swipe.move(-15f, 0f))
        assertFalse(swipe.move(-15f, 0f))
    }

    @Test
    fun `a leftward drag is inward in a right to left window`() {
        val swipe = EdgeSwipe(rtl = true, slopPx = 8f)

        assertTrue(swipe.move(-20f, 0f))
    }

    @Test
    fun `the hint is invisible outside its run`() {
        assertEquals(0f, hintAlpha(0f))
        assertEquals(0f, hintAlpha(1f))
        assertEquals(0f, hintAlpha(-0.5f))
        assertEquals(0f, hintAlpha(1.5f))
    }

    @Test
    fun `the hint fades in holds and fades out`() {
        assertEquals(0.5f, hintAlpha(0.075f), 0.0001f)
        assertEquals(1f, hintAlpha(0.15f), 0.0001f)
        assertEquals(1f, hintAlpha(0.5f), 0.0001f)
        assertEquals(1f, hintAlpha(0.75f), 0.0001f)
        assertEquals(0.5f, hintAlpha(0.875f), 0.0001f)
    }
}
