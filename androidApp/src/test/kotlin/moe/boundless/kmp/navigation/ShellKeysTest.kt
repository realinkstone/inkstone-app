package moe.boundless.kmp.navigation

import android.view.KeyEvent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.navigation.SidebarMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ShellKeysTest {
    @Test
    fun `control and backslash toggle the sidebar`() {
        assertEquals(ShellKey.ToggleSidebar, ShellKeyMap.of(KeyEvent.KEYCODE_BACKSLASH, controlPressed = true))
    }

    @Test
    fun `backslash alone is not the chord`() {
        assertNull(ShellKeyMap.of(KeyEvent.KEYCODE_BACKSLASH, controlPressed = false))
    }

    @Test
    fun `escape is a key with or without a modifier`() {
        assertEquals(ShellKey.Escape, ShellKeyMap.of(KeyEvent.KEYCODE_ESCAPE, controlPressed = false))
        assertEquals(ShellKey.Escape, ShellKeyMap.of(KeyEvent.KEYCODE_ESCAPE, controlPressed = true))
    }

    @Test
    fun `any other key is not the shell's`() {
        assertNull(ShellKeyMap.of(KeyEvent.KEYCODE_A, controlPressed = true))
    }

    @Test
    fun `the chord summons a closed drawer and dismisses an open one`() {
        assertEquals(KeyReaction.OpenSidebar, reactionTo(ShellKey.ToggleSidebar, SidebarMode.Drawer, open = false))
        assertEquals(KeyReaction.CloseSidebar, reactionTo(ShellKey.ToggleSidebar, SidebarMode.Drawer, open = true))
    }

    @Test
    fun `the chord collapses a docked sidebar`() {
        assertEquals(KeyReaction.CollapseSidebar, reactionTo(ShellKey.ToggleSidebar, SidebarMode.Docked, open = false))
    }

    @Test
    fun `a window with no sidebar ignores the chord`() {
        assertEquals(KeyReaction.None, reactionTo(ShellKey.ToggleSidebar, SidebarMode.None, open = false))
    }

    @Test
    fun `escape closes an open drawer and is left alone while it is closed`() {
        assertEquals(KeyReaction.CloseSidebar, reactionTo(ShellKey.Escape, SidebarMode.Drawer, open = true))
        assertEquals(KeyReaction.None, reactionTo(ShellKey.Escape, SidebarMode.Drawer, open = false))
        assertEquals(KeyReaction.None, reactionTo(ShellKey.Escape, SidebarMode.None, open = false))
    }

    @Test
    fun `only the chord is consumed by the activity`() {
        val keys = ShellKeys()

        assertTrue(keys.offer(ShellKey.ToggleSidebar))
        assertFalse(keys.offer(ShellKey.Escape))
    }

    @Test
    fun `a key reaches the scaffold that is collecting`() =
        runTest(UnconfinedTestDispatcher()) {
            val keys = ShellKeys()
            val seen = mutableListOf<ShellKey>()
            backgroundScope.launch { keys.events.collect { seen += it } }

            keys.offer(ShellKey.ToggleSidebar)
            keys.offer(ShellKey.Escape)

            assertEquals(listOf(ShellKey.ToggleSidebar, ShellKey.Escape), seen)
        }

    @Test
    fun `a key pressed while no scaffold is collecting is dropped`() =
        runTest(UnconfinedTestDispatcher()) {
            val keys = ShellKeys()
            keys.offer(ShellKey.ToggleSidebar)
            val seen = mutableListOf<ShellKey>()
            backgroundScope.launch { keys.events.collect { seen += it } }

            keys.offer(ShellKey.Escape)

            assertEquals(listOf(ShellKey.Escape), seen)
        }
}
