package moe.boundless.desktop.ui.settings

import moe.boundless.desktop.ui.common.DialogMotion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PolishTest {
    @Test
    fun `a fade is off at the edge, whole at its ramp and never past it`() {
        assertEquals(0f, ScrollEdges.strength(0f, 40f))
        assertEquals(0.5f, ScrollEdges.strength(20f, 40f))
        assertEquals(1f, ScrollEdges.strength(40f, 40f))
        assertEquals(1f, ScrollEdges.strength(ScrollEdges.FAR, 40f))
        assertEquals(0f, ScrollEdges.strength(-5f, 40f))
        assertEquals(0f, ScrollEdges.strength(10f, 0f))
    }

    @Test
    fun `groups arrive in a short cascade that never waits long`() {
        assertEquals(0L, Appear.delayFor(0))
        assertEquals(Appear.BEAT_MILLIS * 3, Appear.delayFor(3))
        assertEquals(Appear.BEAT_MILLIS * Appear.MAX_BEATS, Appear.delayFor(40))
        assertEquals(0L, Appear.delayFor(-2))
        assertEquals(0f, Appear.alphaAt(0f))
        assertEquals(Appear.RISE_DP, Appear.offsetDp(0f))
        assertEquals(0f, Appear.offsetDp(1f))
    }

    @Test
    fun `a group arrives once in a run of the app`() {
        Appear.reset()
        assertTrue(Appear.firstTime("hub:library"))
        assertFalse(Appear.firstTime("hub:library"))
        assertTrue(Appear.firstTime("hub:reading"))
        Appear.reset()
    }

    @Test
    fun `a dialog settles from a small step under its place and leaves faster than it came`() {
        assertEquals(DialogMotion.FROM_SCALE, DialogMotion.scaleAt(0f))
        assertEquals(1f, DialogMotion.scaleAt(1f))
        assertEquals(DialogMotion.RISE_DP, DialogMotion.offsetDp(0f))
        assertEquals(0f, DialogMotion.offsetDp(1f))
        assertEquals(0f, DialogMotion.scrimAt(0f))
        assertTrue(DialogMotion.scrimAt(1f) > 0.5f)
        assertTrue(DialogMotion.EXIT_MILLIS < DialogMotion.ENTER_MILLIS)
        assertTrue(DialogMotion.ENTER_MILLIS in 120..300)
    }
}
