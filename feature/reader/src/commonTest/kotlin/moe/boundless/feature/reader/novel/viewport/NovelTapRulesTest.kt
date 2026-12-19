package moe.boundless.feature.reader.novel.viewport

import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.NovelReadingMode
import moe.boundless.core.model.reader.TapGridAction
import moe.boundless.core.model.reader.TapGridArea
import moe.boundless.core.model.reader.TapZones
import kotlin.test.Test
import kotlin.test.assertEquals

/** What a tap comes to for each preset and for a custom grid, as pure arithmetic. */
class NovelTapRulesTest {
    private fun resolve(
        settings: NovelReaderSettings,
        x: Double,
        y: Double = 0.5,
    ) = NovelTapRules.resolve(settings, x, y)

    @Test
    fun `the default zones are back on the left third forward on the right third and the controls between`() {
        val settings = NovelReaderSettings()

        assertEquals(NovelTapOutcome.Advance(forward = false), resolve(settings, 0.2))
        assertEquals(NovelTapOutcome.ToggleChrome, resolve(settings, 0.5))
        assertEquals(NovelTapOutcome.Advance(forward = true), resolve(settings, 0.8))
    }

    @Test
    fun `right to left and Invert Tap Zones mirror and cancel`() {
        val rtl = NovelReaderSettings(readingMode = NovelReadingMode.PagedRtl)

        assertEquals(NovelTapOutcome.Advance(forward = true), resolve(rtl, 0.2))
        assertEquals(NovelTapOutcome.Advance(forward = false), resolve(rtl.copy(invertTapZones = true), 0.2))
        assertEquals(NovelTapOutcome.Advance(forward = true), resolve(NovelReaderSettings(invertTapZones = true), 0.2))
    }

    @Test
    fun `disabled zones toggle everywhere`() {
        val settings = NovelReaderSettings(tapZones = TapZones.Disabled)

        assertEquals(NovelTapOutcome.ToggleChrome, resolve(settings, 0.05))
        assertEquals(NovelTapOutcome.ToggleChrome, resolve(settings, 0.95))
    }

    @Test
    fun `every action of the grid maps to its outcome`() {
        val actions =
            listOf(
                TapGridAction.NextPage,
                TapGridAction.PreviousPage,
                TapGridAction.NextChapter,
                TapGridAction.PreviousChapter,
                TapGridAction.ToggleControls,
                TapGridAction.ShowMenu,
                TapGridAction.None,
                TapGridAction.NextPage,
                TapGridAction.PreviousPage,
            )
        val expected =
            listOf(
                NovelTapOutcome.Advance(forward = true),
                NovelTapOutcome.Advance(forward = false),
                NovelTapOutcome.Chapter(forward = true),
                NovelTapOutcome.Chapter(forward = false),
                NovelTapOutcome.ToggleChrome,
                NovelTapOutcome.QuickSettings,
                NovelTapOutcome.Idle,
                NovelTapOutcome.Advance(forward = true),
                NovelTapOutcome.Advance(forward = false),
            )
        val settings = NovelReaderSettings(customTapGrid = actions)
        for (area in TapGridArea.entries) {
            val x = (area.ordinal % 3) / 3.0 + 0.05
            val y = (area.ordinal / 3) / 3.0 + 0.05
            assertEquals(expected[area.ordinal], resolve(settings, x, y), "$area")
        }
    }
}
