package moe.boundless.kmp.navigation

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReduceMotionTest {
    @Test
    fun `a scale of zero means animations are off`() {
        assertTrue(isMotionReduced(0f))
    }

    @Test
    fun `the normal scale and the slowed ones mean motion is on`() {
        assertFalse(isMotionReduced(1f))
        assertFalse(isMotionReduced(0.5f))
        assertFalse(isMotionReduced(10f))
    }
}
