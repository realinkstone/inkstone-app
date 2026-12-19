package moe.boundless.desktop.ui.reader

import androidx.compose.ui.input.pointer.PointerEventType
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReaderCursorTest {
    @Test
    fun `the pointer hides once it has rested over bare pages`() {
        assertFalse(CursorIdle.hidden(CursorIdle.IDLE_MILLIS - 1, controlsShown = false, inFront = false))
        assertTrue(CursorIdle.hidden(CursorIdle.IDLE_MILLIS, controlsShown = false, inFront = false))
    }

    @Test
    fun `the pointer stays while controls or a sheet are in front`() {
        assertFalse(CursorIdle.hidden(60_000, controlsShown = true, inFront = false))
        assertFalse(CursorIdle.hidden(60_000, controlsShown = false, inFront = true))
    }

    @Test
    fun `a move, a press and a wheel turn bring the pointer back and an entry does not`() {
        assertTrue(CursorIdle.wakes(PointerEventType.Move))
        assertTrue(CursorIdle.wakes(PointerEventType.Press))
        assertTrue(CursorIdle.wakes(PointerEventType.Scroll))
        assertFalse(CursorIdle.wakes(PointerEventType.Enter))
        assertFalse(CursorIdle.wakes(PointerEventType.Exit))
    }
}
