package moe.boundless.ui.mint

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Single and double taps on a bar: a tap is answered at once and the second one inside the window is the double. */
class MintDoubleTapTest {
    private var clock = 0L
    private val taps = MintDoubleTap(300) { clock }

    private fun tap(
        key: String,
        after: Long,
    ): Boolean {
        clock += after
        return taps.tap(key)
    }

    @Test
    fun `a first tap is a single tap`() {
        assertFalse(tap("library", 0))
    }

    @Test
    fun `a second tap on the same slot inside the window is a double tap`() {
        tap("library", 0)

        assertTrue(tap("library", 299))
    }

    @Test
    fun `a second tap exactly at the window is still a double tap`() {
        tap("library", 0)

        assertTrue(tap("library", 300))
    }

    @Test
    fun `a second tap after the window is a single tap`() {
        tap("library", 0)

        assertFalse(tap("library", 301))
    }

    @Test
    fun `a tap on another slot is a single tap`() {
        tap("library", 0)

        assertFalse(tap("browse", 100))
    }

    @Test
    fun `a third tap after a double tap starts again`() {
        tap("library", 0)
        tap("library", 100)

        assertFalse(tap("library", 100))
        assertTrue(tap("library", 100))
    }

    @Test
    fun `the window runs from the latest single tap`() {
        tap("library", 0)
        tap("browse", 200)

        assertEquals(false, tap("library", 200))
    }
}
