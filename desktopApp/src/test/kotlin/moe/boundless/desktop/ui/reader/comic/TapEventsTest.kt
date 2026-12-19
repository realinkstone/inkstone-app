package moe.boundless.desktop.ui.reader.comic

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TapEventsTest {
    @Test
    fun `a tap is a share of the viewport`() {
        val tap = TapEvents.tap(x = 270f, y = 600f, width = 1080, height = 2400)
        assertEquals(0.25, tap.x)
        assertEquals(0.25, tap.y)
        assertFalse(tap.longTap)
        assertFalse(tap.secondary)
    }

    @Test
    fun `a tap on a tall page resolves against the viewport and not the page`() {
        // The page under the finger is 16000 pixels tall, but the tap is still the middle of a 2400 pixel screen.
        val tap = TapEvents.tap(x = 540f, y = 1200f, width = 1080, height = 2400, chapterId = "c1", page = 3)
        assertEquals(0.5, tap.y)
        assertEquals("c1", tap.chapterId)
        assertEquals(3, tap.page)
    }

    @Test
    fun `a long tap and a right click keep their marks`() {
        assertTrue(TapEvents.tap(1f, 1f, 100, 100, longTap = true).longTap)
        assertTrue(TapEvents.tap(1f, 1f, 100, 100, secondary = true).secondary)
    }

    @Test
    fun `a point outside the viewport is held to its edge`() {
        val tap = TapEvents.tap(x = -20f, y = 5000f, width = 1080, height = 2400)
        assertEquals(0.0, tap.x)
        assertEquals(1.0, tap.y)
    }

    @Test
    fun `a viewport with no size reads as the middle`() {
        val tap = TapEvents.tap(x = 10f, y = 10f, width = 0, height = 0)
        assertEquals(0.5, tap.x)
        assertEquals(0.5, tap.y)
    }

    @Test
    fun `a tap off the pages names none`() {
        assertNull(TapEvents.tap(1f, 1f, 100, 100).chapterId)
        assertNull(TapEvents.tap(1f, 1f, 100, 100).page)
    }
}
