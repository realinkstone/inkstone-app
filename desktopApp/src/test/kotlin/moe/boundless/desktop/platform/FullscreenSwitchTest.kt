package moe.boundless.desktop.platform

import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A taker of the screen that only counts, standing in for one window of the system. */
private class FakeTaker(
    private val flag: FullscreenFlag,
    private val canTake: Boolean = true,
    private val canResume: Boolean = true,
) : ScreenTaker {
    var entered = 0
    var resumed = 0
    var left = 0

    override fun enter(): Boolean {
        entered++
        if (canTake) flag.before = WindowBefore(style = STYLE, exStyle = 0, left = 100, top = 80, right = 1280, bottom = 860)
        return canTake
    }

    override fun resume(): Boolean {
        resumed++
        return canResume && flag.before != null
    }

    override fun leave() {
        left++
        flag.before = null
    }

    companion object {
        const val STYLE = 0x14CF0000
    }
}

class FullscreenSwitchTest {
    @Test
    fun `F11 takes the screen once and gives it back once`() {
        val flag = FullscreenFlag()
        val state = WindowState()
        val taker = FakeTaker(flag)
        val switch = FullscreenSwitch(state, flag, taker)

        switch.toggle()
        assertTrue(switch.fullscreen)
        assertTrue(flag.on)
        assertEquals(WindowPlacement.Floating, state.placement, "the window state is not asked to do a second kind of full screen")

        switch.toggle()
        assertFalse(switch.fullscreen)
        assertEquals(1, taker.entered)
        assertEquals(1, taker.left)
    }

    @Test
    fun `a window made again while the screen is taken takes it again and gives back the first bounds`() {
        // The flag is made above the window, as in main: the second window is built on the same flag.
        val flag = FullscreenFlag()
        val state = WindowState()
        val first = FakeTaker(flag)
        FullscreenSwitch(state, flag, first).toggle()
        val bounds = flag.before

        val second = FakeTaker(flag)
        val rebuilt = FullscreenSwitch(state, flag, second)
        assertTrue(rebuilt.fullscreen, "the pages of the new window already read a full screen")
        rebuilt.resume()

        assertEquals(1, second.resumed)
        assertEquals(0, second.entered, "the screen is taken again, not taken as new: the bounds of the first window stay")
        assertTrue(rebuilt.fullscreen)
        assertTrue(flag.before === bounds)

        rebuilt.toggle()
        assertFalse(rebuilt.fullscreen)
        assertEquals(1, second.left, "the new window gives it back")
        assertNull(flag.before)
    }

    @Test
    fun `a window that cannot take the screen again does not claim to have it`() {
        val flag = FullscreenFlag()
        val state = WindowState()
        FullscreenSwitch(state, flag, FakeTaker(flag)).toggle()

        val rebuilt = FullscreenSwitch(state, flag, FakeTaker(flag, canResume = false))
        rebuilt.resume()

        assertFalse(rebuilt.fullscreen)
        assertFalse(flag.on)
    }

    @Test
    fun `a rebuild with the screen not taken does nothing`() {
        val flag = FullscreenFlag()
        val taker = FakeTaker(flag)
        FullscreenSwitch(WindowState(), flag, taker).resume()

        assertEquals(0, taker.resumed)
        assertFalse(flag.on)
    }

    @Test
    fun `without a native taker the full screen of the window state is the fallback and it survives a rebuild too`() {
        val flag = FullscreenFlag()
        val state = WindowState(placement = WindowPlacement.Maximized)
        val first = FullscreenSwitch(state, flag, null)

        first.toggle()
        assertEquals(WindowPlacement.Fullscreen, state.placement)
        assertFalse(flag.on)

        val rebuilt = FullscreenSwitch(state, flag, null)
        assertTrue(rebuilt.fullscreen)
        rebuilt.toggle()
        assertEquals(WindowPlacement.Maximized, state.placement, "it gives back what the window was, also after a rebuild")
    }

    @Test
    fun `a taker that fails leaves the fallback in charge`() {
        val flag = FullscreenFlag()
        val state = WindowState()
        val taker = FakeTaker(flag, canTake = false)
        val switch = FullscreenSwitch(state, flag, taker)

        switch.toggle()

        assertEquals(WindowPlacement.Fullscreen, state.placement)
        assertFalse(flag.on)
        switch.toggle()
        assertEquals(WindowPlacement.Floating, state.placement)
        assertEquals(0, taker.left, "nothing was taken, so nothing is given back")
    }
}
