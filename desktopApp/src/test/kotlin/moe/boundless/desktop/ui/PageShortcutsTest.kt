package moe.boundless.desktop.ui

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@OptIn(androidx.compose.ui.InternalComposeUiApi::class)
class PageShortcutsTest {
    private fun key(
        key: Key,
        ctrl: Boolean = true,
        shift: Boolean = false,
        type: KeyEventType = KeyEventType.KeyDown,
    ) = KeyEvent(key = key, type = type, isCtrlPressed = ctrl, isShiftPressed = shift)

    @Test
    fun `control and PageDown or Tab is the next page, and PageUp or shift Tab the one before`() {
        assertEquals(Shortcut.Page(1), shortcutOf(key(Key.PageDown)))
        assertEquals(Shortcut.Page(-1), shortcutOf(key(Key.PageUp)))
        assertEquals(Shortcut.Page(1), shortcutOf(key(Key.Tab)))
        assertEquals(Shortcut.Page(-1), shortcutOf(key(Key.Tab, shift = true)))
    }

    @Test
    fun `PageDown and Tab alone still move through a list and a form`() {
        assertNull(shortcutOf(key(Key.PageDown, ctrl = false)))
        assertNull(shortcutOf(key(Key.Tab, ctrl = false)))
        assertNull(shortcutOf(key(Key.Tab, ctrl = false, shift = true)))
    }

    @Test
    fun `a release is never a page step`() {
        assertNull(shortcutOf(key(Key.PageDown, type = KeyEventType.KeyUp)))
    }

    @Test
    fun `the window hands a page step to the page in front`() =
        runBlocking {
            val keys = WindowKeys()
            val seen = mutableListOf<Shortcut>()
            val job = launch(start = CoroutineStart.UNDISPATCHED) { keys.bus.events.collect { seen += it } }

            assertTrue(keys.onKey(key(Key.PageDown)))
            withTimeout(5.seconds) { while (seen.isEmpty()) yield() }

            assertEquals(listOf<Shortcut>(Shortcut.Page(1)), seen)
            job.cancel()
        }
}
