package moe.boundless.ui.app.library

import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LibraryKeysTest {
    private fun of(
        key: Key,
        down: Boolean = true,
        ctrl: Boolean = false,
        meta: Boolean = false,
        alt: Boolean = false,
    ) = LibraryKeys.of(key, down, ctrl, meta, alt)

    @Test
    fun `ctrl or cmd with a picks everything`() {
        assertEquals(LibraryKey.SelectAll, of(Key.A, ctrl = true))
        assertEquals(LibraryKey.SelectAll, of(Key.A, meta = true))
    }

    @Test
    fun `a bare a is typing and not a Library key`() {
        assertNull(of(Key.A))
    }

    @Test
    fun `delete asks to remove`() {
        assertEquals(LibraryKey.Remove, of(Key.Delete))
    }

    @Test
    fun `an arrow moves over the covers`() {
        assertEquals(LibraryKey.Move(FocusDirection.Right), of(Key.DirectionRight))
        assertEquals(LibraryKey.Move(FocusDirection.Left), of(Key.DirectionLeft))
        assertEquals(LibraryKey.Move(FocusDirection.Down), of(Key.DirectionDown))
        assertEquals(LibraryKey.Move(FocusDirection.Up), of(Key.DirectionUp))
    }

    @Test
    fun `an arrow with a modifier is left to the window`() {
        assertNull(of(Key.DirectionRight, ctrl = true))
        assertNull(of(Key.DirectionDown, meta = true))
        assertNull(of(Key.DirectionLeft, alt = true))
    }

    @Test
    fun `only the press counts`() {
        assertNull(of(Key.Delete, down = false))
        assertNull(of(Key.A, down = false, ctrl = true))
    }

    @Test
    fun `ctrl with alt is altgr and types a character`() {
        assertNull(of(Key.A, ctrl = true, alt = true))
        assertNull(of(Key.Delete, ctrl = true, alt = true))
    }

    @Test
    fun `a point finds the box that holds it`() {
        val offsets = listOf(IntOffset(0, 0), IntOffset(110, 0), IntOffset(0, 160))
        val size = IntSize(100, 150)
        val keys = listOf("a", "b", "c")

        fun hit(
            x: Float,
            y: Float,
        ) = hitKey(3, { keys[it] }, { offsets[it] }, { size }, Offset(x, y))
        assertEquals("a", hit(5f, 5f))
        assertEquals("b", hit(150f, 100f))
        assertEquals("c", hit(99f, 300f))
    }

    @Test
    fun `a point in a gap or outside finds nothing`() {
        val offsets = listOf(IntOffset(0, 0), IntOffset(110, 0))
        val size = IntSize(100, 150)

        fun hit(
            x: Float,
            y: Float,
        ) = hitKey(2, { it }, { offsets[it] }, { size }, Offset(x, y))
        assertNull(hit(105f, 10f))
        assertNull(hit(50f, 150f))
        assertNull(hit(-1f, 0f))
    }
}
