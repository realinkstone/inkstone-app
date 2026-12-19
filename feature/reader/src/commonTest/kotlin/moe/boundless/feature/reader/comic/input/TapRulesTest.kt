package moe.boundless.feature.reader.comic.input

import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.ReaderTapGrid
import moe.boundless.core.model.reader.TapGridAction
import moe.boundless.core.model.reader.TapGridArea
import moe.boundless.core.model.reader.TapGridCell
import kotlin.test.Test
import kotlin.test.assertEquals

/** What a tap or a long tap comes to, before the controller maps it onto commands (the pure half of the tap tests). */
class TapRulesTest {
    private val settings = ComicReaderSettings(readingMode = ComicReadingMode.PagedLtr, showActionsOnLongTap = false)

    private fun resolve(
        settings: ComicReaderSettings,
        x: Double = 0.5,
        y: Double = 0.5,
        longTap: Boolean = false,
        autoScrolling: Boolean = false,
    ) = TapRules.resolve(settings, x, y, longTap, autoScrolling)

    @Test
    fun `a plain tap is a page either way or the controls`() {
        assertEquals(TapOutcome.Advance(forward = false), resolve(settings, x = 0.1))
        assertEquals(TapOutcome.Advance(forward = true), resolve(settings, x = 0.9))
        assertEquals(TapOutcome.ToggleChrome, resolve(settings))
    }

    @Test
    fun `a plain tap ignores what Show Actions On Long Tap and auto scroll say`() {
        val noisy = settings.copy(showActionsOnLongTap = true, tapToPauseInsteadOfHold = true)

        assertEquals(TapOutcome.Advance(forward = true), resolve(noisy, x = 0.9, autoScrolling = true))
    }

    @Test
    fun `every grid action maps to its outcome`() {
        val grid =
            ReaderTapGrid.of(
                mapOf(
                    TapGridArea.TopLeft to TapGridCell(tap = TapGridAction.NextPage),
                    TapGridArea.TopCenter to TapGridCell(tap = TapGridAction.PreviousPage),
                    TapGridArea.TopRight to TapGridCell(tap = TapGridAction.NextChapter),
                    TapGridArea.MiddleLeft to TapGridCell(tap = TapGridAction.PreviousChapter),
                    TapGridArea.MiddleCenter to TapGridCell(tap = TapGridAction.ToggleControls),
                    TapGridArea.MiddleRight to TapGridCell(tap = TapGridAction.ShowMenu),
                ),
            )
        val on = settings.copy(customTapGridEnabled = true, tapGrid = grid)

        assertEquals(TapOutcome.Advance(forward = true), resolve(on, x = 0.1, y = 0.1))
        assertEquals(TapOutcome.Advance(forward = false), resolve(on, x = 0.5, y = 0.1))
        assertEquals(TapOutcome.Chapter(forward = true), resolve(on, x = 0.9, y = 0.1))
        assertEquals(TapOutcome.Chapter(forward = false), resolve(on, x = 0.1, y = 0.5))
        assertEquals(TapOutcome.ToggleChrome, resolve(on, x = 0.5, y = 0.5))
        assertEquals(TapOutcome.PageActions, resolve(on, x = 0.9, y = 0.5))
        assertEquals(TapOutcome.Idle, resolve(on, x = 0.5, y = 0.9))
    }

    @Test
    fun `a long tap while auto scroll runs stops it unless a tap was asked to`() {
        assertEquals(TapOutcome.StopAutoScroll, resolve(settings, longTap = true, autoScrolling = true))
        assertEquals(
            TapOutcome.Idle,
            resolve(settings.copy(tapToPauseInsteadOfHold = true), longTap = true, autoScrolling = true),
        )
    }

    @Test
    fun `a long tap without auto scroll opens the page actions only when the setting or the grid says so`() {
        assertEquals(TapOutcome.Idle, resolve(settings, longTap = true))
        assertEquals(TapOutcome.PageActions, resolve(settings.copy(showActionsOnLongTap = true), longTap = true))

        val grid = ReaderTapGrid.of(mapOf(TapGridArea.MiddleCenter to TapGridCell(longTap = TapGridAction.ShowMenu)))
        val on = settings.copy(customTapGridEnabled = true, tapGrid = grid)
        assertEquals(TapOutcome.PageActions, resolve(on, longTap = true))
        assertEquals(TapOutcome.Idle, resolve(on.copy(showActionsOnLongTap = true), x = 0.1, y = 0.1, longTap = true))
    }

    @Test
    fun `the grid without a stored layout follows the preset`() {
        val on = settings.copy(customTapGridEnabled = true, showActionsOnLongTap = true)

        assertEquals(TapOutcome.Advance(forward = true), resolve(on, x = 0.9))
        assertEquals(TapOutcome.PageActions, resolve(on, x = 0.9, longTap = true))
    }
}
