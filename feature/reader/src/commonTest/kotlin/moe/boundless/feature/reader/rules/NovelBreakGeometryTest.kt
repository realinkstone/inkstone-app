package moe.boundless.feature.reader.rules

import kotlin.test.Test
import kotlin.test.assertEquals

class NovelBreakGeometryTest {
    @Test
    fun `the room is added under the margin and the margin never goes below the least`() {
        assertEquals(88.0 + NovelBreakGeometry.ROOM, NovelBreakGeometry.bottomInset(88.0))
        assertEquals(NovelBreakGeometry.MIN_MARGIN + NovelBreakGeometry.ROOM, NovelBreakGeometry.bottomInset(10.0))
        assertEquals(NovelBreakGeometry.MIN_MARGIN + NovelBreakGeometry.ROOM, NovelBreakGeometry.bottomInset(0.0))
    }

    @Test
    fun `the card is down until the last line is at the bottom margin`() {
        assertEquals(0.0, NovelBreakGeometry.reveal(offset = 0.0, extent = 2000.0))
        assertEquals(0.0, NovelBreakGeometry.reveal(offset = 2000.0 - NovelBreakGeometry.ROOM, extent = 2000.0))
    }

    @Test
    fun `the card comes up with the scroll and is whole at the end`() {
        val half = NovelBreakGeometry.reveal(offset = 2000.0 - NovelBreakGeometry.ROOM / 2, extent = 2000.0)
        assertEquals(0.5, half, 1e-9)
        assertEquals(1.0, NovelBreakGeometry.reveal(offset = 2000.0, extent = 2000.0))
    }

    @Test
    fun `a pull past the end keeps the card whole`() {
        assertEquals(1.0, NovelBreakGeometry.reveal(offset = 2040.0, extent = 2000.0))
    }

    @Test
    fun `a chapter that does not scroll shows the card in the room under its text`() {
        assertEquals(1.0, NovelBreakGeometry.reveal(offset = 0.0, extent = 0.0))
    }

    @Test
    fun `a chapter only a little taller than the screen shows part of the card from the start`() {
        val value = NovelBreakGeometry.reveal(offset = 0.0, extent = 100.0)
        assertEquals((NovelBreakGeometry.ROOM - 100.0) / NovelBreakGeometry.ROOM, value, 1e-9)
        assertEquals(1.0, NovelBreakGeometry.reveal(offset = 100.0, extent = 100.0))
    }

    @Test
    fun `the room is on screen once its top is above the bottom edge and then follows the scroll point for point`() {
        val room = NovelBreakGeometry.ROOM
        assertEquals(null, NovelBreakGeometry.roomTop(total = 5000.0, offset = 0.0, viewport = 800.0))
        assertEquals(800.0 - room, NovelBreakGeometry.roomTop(total = 5000.0, offset = 4200.0, viewport = 800.0))
        assertEquals(800.0 - room / 2, NovelBreakGeometry.roomTop(total = 5000.0, offset = 4200.0 - room / 2, viewport = 800.0))
        assertEquals(600.0 - room, NovelBreakGeometry.roomTop(total = 600.0, offset = 0.0, viewport = 800.0))
    }

    @Test
    fun `a chapter with no card keeps no room`() {
        assertEquals(88.0, NovelBreakGeometry.bottomInset(88.0, withCard = false))
        assertEquals(NovelBreakGeometry.MIN_MARGIN, NovelBreakGeometry.bottomInset(10.0, withCard = false))
    }
}
