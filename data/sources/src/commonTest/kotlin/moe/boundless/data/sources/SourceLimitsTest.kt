package moe.boundless.data.sources

import kotlin.test.Test
import kotlin.test.assertTrue

class SourceLimitsTest {
    @Test
    fun `a source call outlasts two sequential challenge solves`() {
        assertTrue(SourceLimits.engineCall > SourceLimits.challengeSolve * 2)
    }

    @Test
    fun `a throttle pause is shorter than a source call`() {
        assertTrue(SourceLimits.maxThrottlePause < SourceLimits.engineCall)
    }
}
