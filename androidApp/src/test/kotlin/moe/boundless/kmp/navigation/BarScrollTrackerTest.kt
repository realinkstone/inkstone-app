package moe.boundless.kmp.navigation

import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.model.navigation.NavLayout
import moe.boundless.core.model.navigation.ShellChrome
import moe.boundless.core.model.navigation.SidebarPreference
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The cases of root_shell_behavior_test, "hide the tab bar while scrolling". Compose's sign: negative is toward the end. */
class BarScrollTrackerTest {
    private val tracker = BarScrollTracker()

    private fun scrollDown(by: Float = 400f) = tracker.onScroll(active = true, consumedY = -by, leftoverY = 0f)

    private fun scrollUp(by: Float = 120f) = tracker.onScroll(active = true, consumedY = by, leftoverY = 0f)

    @Test
    fun `the bar is showing before anything is scrolled`() {
        assertFalse(tracker.isHidden)
    }

    @Test
    fun `scrolling down hides it`() {
        assertEquals(BarMove.Hide, scrollDown())
        assertTrue(tracker.isHidden)
    }

    @Test
    fun `scrolling up brings it back`() {
        scrollDown()

        assertEquals(BarMove.Show, scrollUp())
        assertFalse(tracker.isHidden)
    }

    @Test
    fun `reaching the top brings it back`() {
        scrollDown()

        // The list took 30 of a 100 pixel pull and could not take the rest: it is at the top.
        assertEquals(BarMove.Show, tracker.onScroll(active = true, consumedY = 30f, leftoverY = 70f))
        assertFalse(tracker.isHidden)
    }

    @Test
    fun `a pull at the top with nothing to move brings it back`() {
        scrollDown()

        assertEquals(BarMove.Show, tracker.onScroll(active = true, consumedY = 0f, leftoverY = 30f))
    }

    @Test
    fun `reaching the end does not hide it`() {
        assertNull(tracker.onScroll(active = true, consumedY = -20f, leftoverY = -30f))
        assertNull(tracker.onScroll(active = true, consumedY = 0f, leftoverY = -30f))
        assertFalse(tracker.isHidden)
    }

    @Test
    fun `a list that does not scroll never hides it`() {
        assertNull(tracker.onScroll(active = true, consumedY = 0f, leftoverY = -400f))
    }

    @Test
    fun `scrolling down again while hidden changes nothing`() {
        scrollDown()

        assertNull(scrollDown())
        assertTrue(tracker.isHidden)
    }

    @Test
    fun `scrolling up while showing changes nothing`() {
        assertNull(scrollUp())
    }

    @Test
    fun `a sideways scroll changes nothing`() {
        assertNull(tracker.onScroll(active = true, consumedY = 0f, leftoverY = 0f))
    }

    @Test
    fun `switching tab brings it back`() {
        scrollDown()

        assertEquals(BarMove.Show, tracker.reset())
        assertFalse(tracker.isHidden)
    }

    @Test
    fun `switching tab with the bar showing changes nothing`() {
        assertNull(tracker.reset())
    }

    @Test
    fun `turning the setting off brings it back`() {
        scrollDown()

        assertEquals(BarMove.Show, tracker.onScroll(active = false, consumedY = 0f, leftoverY = 0f))
        assertFalse(tracker.isHidden)
    }

    @Test
    fun `nothing hides when hiding is not active`() {
        // Hiding is off with the sidebar docked, with Reduce Motion on, or with the switch off.
        assertNull(tracker.onScroll(active = false, consumedY = -400f, leftoverY = 0f))
        assertFalse(tracker.isHidden)
    }

    @Test
    fun `hiding is not active beside a docked sidebar or with Reduce Motion on`() {
        val layout = NavLayout(hideBarOnScroll = true)
        val docked =
            ShellChrome.of(
                layout,
                SidebarPreference.Auto,
                isMac = false,
                windowWidth = 1194.0,
                windowHeight = 834.0,
                selected = AppTab.Library,
            )
        val reduced =
            ShellChrome.of(
                layout,
                SidebarPreference.Auto,
                isMac = false,
                windowWidth = 402.0,
                windowHeight = 874.0,
                selected = AppTab.Library,
                reduceMotion = true,
            )
        val active =
            ShellChrome.of(
                layout,
                SidebarPreference.Auto,
                isMac = false,
                windowWidth = 402.0,
                windowHeight = 874.0,
                selected = AppTab.Library,
            )

        assertFalse(docked.barHidesOnScroll)
        assertFalse(reduced.barHidesOnScroll)
        assertTrue(active.barHidesOnScroll)
        assertNull(tracker.onScroll(docked.barHidesOnScroll, -400f, 0f))
        assertNull(tracker.onScroll(reduced.barHidesOnScroll, -400f, 0f))
        assertEquals(BarMove.Hide, tracker.onScroll(active.barHidesOnScroll, -400f, 0f))
    }

    @Test
    fun `a fling that follows a drag keeps it hidden`() {
        scrollDown(40f)

        assertNull(scrollDown(900f))
        assertTrue(tracker.isHidden)
    }
}
