package moe.boundless.desktop.ui.reader.comic

import moe.boundless.feature.reader.ReaderCommand
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CommandMapperTest {
    @Test
    fun `a page turn is for the pager only`() {
        assertEquals(ComicAction.Turn(forward = true, auto = false), CommandMapper.map(ReaderCommand.TurnPage(true), strip = false))
        assertNull(CommandMapper.map(ReaderCommand.TurnPage(true), strip = true))
    }

    @Test
    fun `an automatic turn keeps its mark`() {
        assertEquals(
            ComicAction.Turn(forward = false, auto = true),
            CommandMapper.map(ReaderCommand.TurnPage(false, auto = true), strip = false),
        )
    }

    @Test
    fun `a viewport scroll and a line are for the strip only`() {
        assertEquals(ComicAction.ScrollViewport(true, 0.9), CommandMapper.map(ReaderCommand.ScrollViewport(true, 0.9), strip = true))
        assertNull(CommandMapper.map(ReaderCommand.ScrollViewport(true, 0.9), strip = false))
        assertEquals(ComicAction.ScrollLine(false), CommandMapper.map(ReaderCommand.ScrollLine(false), strip = true))
        assertNull(CommandMapper.map(ReaderCommand.ScrollLine(false), strip = false))
    }

    @Test
    fun `showing a page and moving to a share work in both layouts`() {
        for (strip in listOf(true, false)) {
            assertEquals(ComicAction.ShowPage("c", 4), CommandMapper.map(ReaderCommand.ShowPage("c", 4), strip))
            assertEquals(ComicAction.ToFraction("c", 0.5), CommandMapper.map(ReaderCommand.ScrollToFraction("c", 0.5), strip))
        }
    }

    @Test
    fun `the zoom commands and the flash work in both layouts`() {
        for (strip in listOf(true, false)) {
            assertEquals(ComicAction.Zoom(true), CommandMapper.map(ReaderCommand.ZoomStep(true), strip))
            assertEquals(ComicAction.ResetZoom, CommandMapper.map(ReaderCommand.ResetZoom, strip))
            assertEquals(ComicAction.Flash, CommandMapper.map(ReaderCommand.Flash, strip))
        }
    }

    @Test
    fun `an automatic turn is dropped while the page is zoomed in or touched`() {
        val auto = ComicAction.Turn(forward = true, auto = true)
        assertTrue(CommandMapper.dropsAutoTurn(auto, zoomedIn = true, touching = false))
        assertTrue(CommandMapper.dropsAutoTurn(auto, zoomedIn = false, touching = true))
        assertFalse(CommandMapper.dropsAutoTurn(auto, zoomedIn = false, touching = false))
    }

    @Test
    fun `a turn the reader asked for is never dropped`() {
        val manual = ComicAction.Turn(forward = true, auto = false)
        assertFalse(CommandMapper.dropsAutoTurn(manual, zoomedIn = true, touching = true))
    }
}
