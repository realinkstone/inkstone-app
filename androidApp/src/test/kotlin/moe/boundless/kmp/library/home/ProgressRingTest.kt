package moe.boundless.kmp.library.home

import kotlin.test.Test
import kotlin.test.assertEquals

class ProgressRingTest {
    @Test
    fun `the arc is the share of a full turn and never more`() {
        assertEquals(0f, ProgressRings.sweep(0f))
        assertEquals(180f, ProgressRings.sweep(0.5f))
        assertEquals(360f, ProgressRings.sweep(1f))
        assertEquals(360f, ProgressRings.sweep(7f))
        assertEquals(0f, ProgressRings.sweep(-1f))
    }
}
