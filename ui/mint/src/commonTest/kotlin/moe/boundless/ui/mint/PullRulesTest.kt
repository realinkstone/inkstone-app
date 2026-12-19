package moe.boundless.ui.mint

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PullRulesTest {
    @Test
    fun `a pull short of the threshold does not arm`() {
        assertFalse(PullRules.armed(pull = 99f, thresholdPx = 100f))
    }

    @Test
    fun `a pull at the threshold arms`() {
        assertTrue(PullRules.armed(pull = 100f, thresholdPx = 100f))
    }

    @Test
    fun `the share runs from nothing to one and stops there`() {
        assertEquals(0f, PullRules.share(0f, 100f))
        assertEquals(0.5f, PullRules.share(50f, 100f))
        assertEquals(1f, PullRules.share(400f, 100f))
    }

    @Test
    fun `a share against no threshold is nothing`() {
        assertEquals(0f, PullRules.share(50f, 0f))
    }
}
