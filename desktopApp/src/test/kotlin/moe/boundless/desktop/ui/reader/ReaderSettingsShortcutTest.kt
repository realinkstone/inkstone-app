package moe.boundless.desktop.ui.reader

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import moe.boundless.desktop.ui.Shortcut
import moe.boundless.desktop.ui.shortcutOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(androidx.compose.ui.InternalComposeUiApi::class)
class ReaderSettingsShortcutTest {
    @Test
    fun `control comma opens the reader settings and a comma alone is typing`() {
        assertEquals(Shortcut.ReaderSettings, shortcutOf(KeyEvent(key = Key.Comma, type = KeyEventType.KeyDown, isCtrlPressed = true)))
        assertNull(shortcutOf(KeyEvent(key = Key.Comma, type = KeyEventType.KeyDown)))
    }
}
