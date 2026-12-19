package moe.boundless.feature.reader.novel.viewport

import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.TapAction
import moe.boundless.core.model.reader.TapGridAction
import moe.boundless.core.model.reader.TapZoneMap

/** What a tap on the novel comes to, before the controller maps it onto a move, a chapter step or the controls. */
internal sealed interface NovelTapOutcome {
    /** One page forward or back: a paged novel turns, a scrolling one moves most of a viewport. */
    data class Advance(
        val forward: Boolean,
    ) : NovelTapOutcome

    /** The next or the previous chapter (a cell of the custom grid). Nothing happens past either end of the list. */
    data class Chapter(
        val forward: Boolean,
    ) : NovelTapOutcome

    /** Shows or hides the controls: the middle zone, a cell set to Toggle Controls. */
    data object ToggleChrome : NovelTapOutcome

    /** The quick reading settings (a cell set to Show Menu). */
    data object QuickSettings : NovelTapOutcome

    /** The tap means nothing here. */
    data object Idle : NovelTapOutcome
}

/**
 * What a tap at a point of the viewport does (ported from `_onTapZone` and `_runTapGridAction` of the Flutter prose reader). The
 * point is a pair of fractions of the viewport. A right to left layout and Invert Tap Zones each mirror the columns and cancel each
 * other out, which the grid does itself and the presets do by mirroring their regions. A custom grid replaces the preset. A novel
 * grid carries no long tap action, so a long tap never gets here. Pure.
 */
internal object NovelTapRules {
    fun resolve(
        settings: NovelReaderSettings,
        x: Double,
        y: Double,
    ): NovelTapOutcome {
        val baseRtl = settings.readingMode.isRtl
        val grid = settings.effectiveTapGrid
        if (grid != null) return gridOutcome(grid.resolve(x, y, baseRtl, settings.invertTapZones))
        return when (TapZoneMap.resolve(settings.tapZones, x, y, invertHorizontal = baseRtl != settings.invertTapZones)) {
            TapAction.Backward -> NovelTapOutcome.Advance(forward = false)
            TapAction.Forward -> NovelTapOutcome.Advance(forward = true)
            TapAction.ToggleChrome, null -> NovelTapOutcome.ToggleChrome
        }
    }

    private fun gridOutcome(action: TapGridAction): NovelTapOutcome =
        when (action) {
            TapGridAction.None -> NovelTapOutcome.Idle
            TapGridAction.NextPage -> NovelTapOutcome.Advance(forward = true)
            TapGridAction.PreviousPage -> NovelTapOutcome.Advance(forward = false)
            TapGridAction.NextChapter -> NovelTapOutcome.Chapter(forward = true)
            TapGridAction.PreviousChapter -> NovelTapOutcome.Chapter(forward = false)
            TapGridAction.ToggleControls -> NovelTapOutcome.ToggleChrome
            TapGridAction.ShowMenu -> NovelTapOutcome.QuickSettings
        }
}
