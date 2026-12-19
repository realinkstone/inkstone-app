package moe.boundless.desktop.ui

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import moe.boundless.desktop.platform.HostOs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(androidx.compose.ui.InternalComposeUiApi::class)
class ShortcutsTest {
    private fun key(
        key: Key,
        ctrl: Boolean = false,
        type: KeyEventType = KeyEventType.KeyDown,
        alt: Boolean = false,
        meta: Boolean = false,
    ) = KeyEvent(key = key, type = type, isCtrlPressed = ctrl, isAltPressed = alt, isMetaPressed = meta)

    @Test
    fun `AltGr is control and alt together and types a character, so it is no shortcut`() {
        assertNull(shortcutOf(key(Key.Two, ctrl = true, alt = true)))
        assertNull(shortcutOf(key(Key.F, ctrl = true, alt = true)))
        assertNull(shortcutOf(key(Key.DirectionLeft, ctrl = true, alt = true)))
    }

    @Test
    fun `alt with the arrows still goes back and forward`() {
        assertEquals(Shortcut.Back, shortcutOf(key(Key.DirectionLeft, alt = true), HostOs.Windows))
        assertEquals(Shortcut.Forward, shortcutOf(key(Key.DirectionRight, alt = true), HostOs.Windows))
    }

    @Test
    fun `a letter or a digit alone is typing, never a shortcut`() {
        assertNull(shortcutOf(key(Key.F)))
        assertNull(shortcutOf(key(Key.K)))
        assertNull(shortcutOf(key(Key.Slash)))
    }

    @Test
    fun `control and a digit picks the tab at that place`() {
        assertEquals(Shortcut.TabDigit(1), shortcutOf(key(Key.One, ctrl = true)))
        assertEquals(Shortcut.TabDigit(9), shortcutOf(key(Key.Nine, ctrl = true)))
    }

    @Test
    fun `a digit alone is typing and not a shortcut`() {
        assertNull(shortcutOf(key(Key.One)))
    }

    @Test
    fun `control F finds and control R or F5 refreshes`() {
        assertEquals(Shortcut.Find, shortcutOf(key(Key.F, ctrl = true), HostOs.Windows))
        assertEquals(Shortcut.Refresh, shortcutOf(key(Key.R, ctrl = true)))
        assertEquals(Shortcut.Refresh, shortcutOf(key(Key.F5)))
    }

    @Test
    fun `escape backs out`() {
        assertEquals(Shortcut.Back, shortcutOf(key(Key.Escape)))
    }

    @Test
    fun `F11 takes the whole screen on its own and never with control`() {
        assertEquals(Shortcut.Fullscreen, shortcutOf(key(Key.F11)))
        assertNull(shortcutOf(key(Key.F11, ctrl = true)))
        assertNull(shortcutOf(key(Key.F11, type = KeyEventType.KeyUp)))
    }

    @Test
    fun `a release is never a shortcut`() {
        assertNull(shortcutOf(key(Key.Escape, type = KeyEventType.KeyUp)))
        assertNull(shortcutOf(key(Key.F, ctrl = true, type = KeyEventType.KeyUp)))
    }

    @Test
    fun `the window uses escape only when something can be backed out of`() {
        val keys = WindowKeys()
        assertEquals(false, keys.onKey(key(Key.Escape)), "nothing to back out of: the key goes on to the field")

        var closed = 0
        keys.back.push { closed++ }
        assertTrue(keys.onKey(key(Key.Escape)))
        assertEquals(1, closed)
    }

    @Test
    fun `the newest thing is backed out of first`() {
        val back = BackStack()
        val order = mutableListOf<String>()
        back.push { order += "page" }
        val dialog: () -> Unit = { order += "dialog" }
        back.push(dialog)

        back.back()
        back.remove(dialog)
        back.back()

        assertEquals(listOf("dialog", "page"), order)
    }

    @Test
    fun `on a Mac the emacs keys and option arrows stay with the text field`() {
        assertNull(shortcutOf(key(Key.F, ctrl = true), HostOs.MacOs))
        assertNull(shortcutOf(key(Key.K, ctrl = true), HostOs.MacOs))
        assertNull(shortcutOf(key(Key.B, ctrl = true), HostOs.MacOs))
        assertNull(shortcutOf(key(Key.DirectionLeft, alt = true), HostOs.MacOs))
        assertEquals(Shortcut.Find, shortcutOf(key(Key.F, ctrl = false, meta = true), HostOs.MacOs))
        assertEquals(Shortcut.Back, shortcutOf(key(Key.LeftBracket, ctrl = false, meta = true), HostOs.MacOs))
    }
}
