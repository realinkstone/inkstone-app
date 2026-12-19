package moe.boundless.feature.shell

import moe.boundless.core.model.navigation.AppTab
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TabDoubleTapTest {
    @Test
    fun `a tap on its own is not a double tap`() {
        assertFalse(TabDoubleTap().tapped(AppTab.Library, nowMillis = 1_000))
    }

    @Test
    fun `a second tap on the same tab inside the window is a double tap`() {
        val taps = TabDoubleTap()

        taps.tapped(AppTab.Library, nowMillis = 1_000)

        assertTrue(taps.tapped(AppTab.Library, nowMillis = 1_200))
    }

    @Test
    fun `the window runs to its last millisecond and no further`() {
        val within = TabDoubleTap().also { it.tapped(AppTab.Library, 1_000) }
        val past = TabDoubleTap().also { it.tapped(AppTab.Library, 1_000) }

        assertTrue(within.tapped(AppTab.Library, 1_000 + TabDoubleTap.WINDOW_MILLIS))
        assertFalse(past.tapped(AppTab.Library, 1_000 + TabDoubleTap.WINDOW_MILLIS + 1))
    }

    @Test
    fun `a second tap after the window starts a new pair`() {
        val taps = TabDoubleTap()

        taps.tapped(AppTab.Library, 1_000)

        assertFalse(taps.tapped(AppTab.Library, 2_000))
        assertTrue(taps.tapped(AppTab.Library, 2_100))
    }

    @Test
    fun `two different tabs are not a double tap`() {
        val taps = TabDoubleTap()

        taps.tapped(AppTab.Library, 1_000)

        assertFalse(taps.tapped(AppTab.Updates, 1_100))
    }

    @Test
    fun `a double tap ends the pair so a third quick tap does not count again`() {
        val taps = TabDoubleTap()

        taps.tapped(AppTab.Updates, 1_000)
        assertTrue(taps.tapped(AppTab.Updates, 1_100))

        assertFalse(taps.tapped(AppTab.Updates, 1_200))
        assertTrue(taps.tapped(AppTab.Updates, 1_300))
    }

    @Test
    fun `a clock that steps back is not a double tap`() {
        val taps = TabDoubleTap()

        taps.tapped(AppTab.Library, 5_000)

        assertFalse(taps.tapped(AppTab.Library, 4_900))
    }
}
