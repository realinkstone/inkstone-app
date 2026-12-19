package moe.boundless.kmp.reader.chrome

import kotlin.test.Test
import kotlin.test.assertEquals

/** The small look rules of the floating buttons and the footer. */
class RulesTest {
    @Test
    fun `the floating buttons are half opacity while the controls are hidden`() {
        assertEquals(1f, FloatingRules.alpha(chromeVisible = true))
        assertEquals(0.5f, FloatingRules.alpha(chromeVisible = false))
    }

    @Test
    fun `a floating button is forty six dp`() {
        assertEquals(46, FloatingRules.BUTTON_SIZE_DP)
    }

    @Test
    fun `the footer does not grow past one point three times the text size`() {
        assertEquals(1f, FooterRules.fontScale(1f))
        assertEquals(1.3f, FooterRules.fontScale(2f))
        assertEquals(1.3f, FooterRules.fontScale(3f))
        assertEquals(1.15f, FooterRules.fontScale(1.15f))
    }

    @Test
    fun `the footer ink is the page ink at fifty five percent`() {
        assertEquals(0.55f, FooterRules.INK_ALPHA)
    }
}
