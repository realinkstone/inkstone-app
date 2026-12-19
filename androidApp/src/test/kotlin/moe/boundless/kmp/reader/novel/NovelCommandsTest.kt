package moe.boundless.kmp.reader.novel

import moe.boundless.feature.reader.ReaderCommand
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NovelCommandsTest {
    @Test
    fun `a paged text turns pages and shows pages`() {
        assertEquals(NovelAction.Turn(forward = true, auto = false), NovelCommands.map(ReaderCommand.TurnPage(true), paged = true))
        assertEquals(
            NovelAction.Turn(forward = false, auto = true),
            NovelCommands.map(ReaderCommand.TurnPage(false, auto = true), paged = true),
        )
        assertEquals(NovelAction.ShowPage("c", 3), NovelCommands.map(ReaderCommand.ShowPage("c", 3), paged = true))
    }

    @Test
    fun `a scrolling text scrolls a share of the viewport and a line`() {
        assertEquals(NovelAction.ScrollViewport(true, 0.9), NovelCommands.map(ReaderCommand.ScrollViewport(true, 0.9), paged = false))
        assertEquals(NovelAction.ScrollLine(false), NovelCommands.map(ReaderCommand.ScrollLine(false), paged = false))
    }

    @Test
    fun `a layout ignores the commands that are the other layouts`() {
        assertNull(NovelCommands.map(ReaderCommand.TurnPage(true), paged = false))
        assertNull(NovelCommands.map(ReaderCommand.ShowPage("c", 1), paged = false))
        assertNull(NovelCommands.map(ReaderCommand.ScrollViewport(true, 0.9), paged = true))
        assertNull(NovelCommands.map(ReaderCommand.ScrollLine(true), paged = true))
    }

    @Test
    fun `a share of the chapter and the flash are for both layouts`() {
        for (paged in listOf(true, false)) {
            assertEquals(NovelAction.ToFraction("c", 0.5), NovelCommands.map(ReaderCommand.ScrollToFraction("c", 0.5), paged))
            assertEquals(NovelAction.Flash, NovelCommands.map(ReaderCommand.Flash, paged))
        }
    }

    @Test
    fun `zoom is for pictures and a novel has none`() {
        for (paged in listOf(true, false)) {
            assertNull(NovelCommands.map(ReaderCommand.ZoomStep(true), paged))
            assertNull(NovelCommands.map(ReaderCommand.ResetZoom, paged))
        }
    }

    @Test
    fun `an automatic turn waits for a finger and a manual one never does`() {
        assertTrue(NovelCommands.dropsAutoTurn(NovelAction.Turn(forward = true, auto = true), touching = true))
        assertFalse(NovelCommands.dropsAutoTurn(NovelAction.Turn(forward = true, auto = true), touching = false))
        assertFalse(NovelCommands.dropsAutoTurn(NovelAction.Turn(forward = true, auto = false), touching = true))
    }

    @Test
    fun `a line is 56 points and its sign follows the direction`() {
        assertEquals(168, NovelCommands.linePx(forward = true, density = 3f))
        assertEquals(-112, NovelCommands.linePx(forward = false, density = 2f))
    }
}
