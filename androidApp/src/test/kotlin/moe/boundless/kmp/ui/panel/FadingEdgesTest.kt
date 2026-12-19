package moe.boundless.kmp.ui.panel

import moe.boundless.kmp.ui.theme.Dimens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FadingEdgesTest {
    @Test
    fun `the ramp starts at nothing, ends at all of it and never leaves that range`() {
        assertEquals(0f, FadingEdges.ease(0f), 1e-6f)
        assertEquals(1f, FadingEdges.ease(1f), 1e-6f)
        assertEquals(0.5f, FadingEdges.ease(0.5f), 1e-6f)
        assertEquals(0f, FadingEdges.ease(-3f), 1e-6f)
        assertEquals(1f, FadingEdges.ease(7f), 1e-6f)
    }

    @Test
    fun `the ramp only rises`() {
        var last = -1f
        for (step in 0..100) {
            val now = FadingEdges.ease(step / 100f)
            assertTrue(now >= last, "ease fell at $step")
            last = now
        }
    }

    @Test
    fun `no strength leaves everything showing and full strength hides the very edge`() {
        for (t in listOf(0f, 0.3f, 0.7f, 1f)) assertEquals(1f, FadingEdges.shown(t, 0f), 1e-6f)
        assertEquals(0f, FadingEdges.shown(0f, 1f), 1e-6f)
        assertEquals(1f, FadingEdges.shown(1f, 1f), 1e-6f)
    }

    @Test
    fun `half strength lifts the hidden edge to half`() {
        assertEquals(0.5f, FadingEdges.shown(0f, 0.5f), 1e-6f)
        assertEquals(1f, FadingEdges.shown(1f, 0.5f), 1e-6f)
    }

    @Test
    fun `a strength outside zero to one is held to it`() {
        assertEquals(FadingEdges.shown(0.2f, 1f), FadingEdges.shown(0.2f, 4f), 1e-6f)
        assertEquals(1f, FadingEdges.shown(0.2f, -2f), 1e-6f)
    }

    @Test
    fun `the stops run from the edge to the end in order`() {
        val stops = FadingEdges.stops(1f)
        assertEquals(0f, stops.first().first, 1e-6f)
        assertEquals(1f, stops.last().first, 1e-6f)
        assertEquals(0f, stops.first().second, 1e-6f)
        assertEquals(1f, stops.last().second, 1e-6f)
        assertTrue(stops.zipWithNext().all { (a, b) -> b.first > a.first && b.second >= a.second })
    }

    @Test
    fun `a page fades over less than the tail its scrolled content keeps, so the last row at rest is whole`() {
        assertTrue(FadingEdges.PAGE_FADE <= Dimens.spaceXl)
        assertTrue(FadingEdges.PAGE_FADE < FadingEdges.LIST_FADE)
    }
}
