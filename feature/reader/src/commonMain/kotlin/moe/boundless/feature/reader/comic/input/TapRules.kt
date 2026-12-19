package moe.boundless.feature.reader.comic.input

import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.TapAction
import moe.boundless.core.model.reader.TapGridAction
import moe.boundless.core.model.reader.TapZoneMap

/** What a tap or a long tap on the pages comes to, before the controller maps it onto commands, steps and state. */
internal sealed interface TapOutcome {
    /** One page forward or back: a paged comic turns a page, a strip scrolls a viewport. */
    data class Advance(
        val forward: Boolean,
    ) : TapOutcome

    /** The next or previous chapter (a cell of the custom grid). */
    data class Chapter(
        val forward: Boolean,
    ) : TapOutcome

    /** Shows or hides the controls: the middle zone, a cell set to Toggle Controls. */
    data object ToggleChrome : TapOutcome

    /** Opens the page actions of the page under the finger. */
    data object PageActions : TapOutcome

    /** Stops the auto scroll or the auto page turn that is running. */
    data object StopAutoScroll : TapOutcome

    /** The tap means nothing here. */
    data object Idle : TapOutcome
}

/**
 * What a tap at a point of the viewport does (ported from `_onTapZone`, `_runTapGridAction` and `_handleLongPress` of the Flutter
 * comic reader). The point is a pair of fractions of the viewport. A right to left layout and Invert Tap Zones each mirror the
 * columns and cancel each other out (the grid does it itself, the presets mirror their regions). Pure.
 */
internal object TapRules {
    fun resolve(
        settings: ComicReaderSettings,
        x: Double,
        y: Double,
        longTap: Boolean,
        autoScrolling: Boolean,
    ): TapOutcome {
        val baseRtl = settings.readingMode == ComicReadingMode.PagedRtl
        if (longTap) return longTap(settings, x, y, baseRtl, autoScrolling)
        if (settings.customTapGridEnabled) {
            return outcomeOf(settings.effectiveTapGrid.resolve(x, y, baseRtl, settings.invertTapZones))
        }
        val action = TapZoneMap.resolve(settings.tapZones, x, y, invertHorizontal = baseRtl != settings.invertTapZones)
        return when (action) {
            TapAction.Backward -> TapOutcome.Advance(forward = false)
            TapAction.Forward -> TapOutcome.Advance(forward = true)
            TapAction.ToggleChrome, null -> TapOutcome.ToggleChrome
        }
    }

    // While auto scroll runs, a hold is for stopping it, unless Tap To Pause Instead Of Hold gave that to a tap and left the hold
    // nothing to do. Only without auto scroll does the grid, or else Show Actions On Long Tap, say what a hold opens, and the grid
    // owns long taps while it is on: a cell left on none opens nothing, whatever Show Actions On Long Tap says.
    private fun longTap(
        settings: ComicReaderSettings,
        x: Double,
        y: Double,
        baseRtl: Boolean,
        autoScrolling: Boolean,
    ): TapOutcome =
        when {
            autoScrolling -> {
                if (settings.tapToPauseInsteadOfHold) TapOutcome.Idle else TapOutcome.StopAutoScroll
            }

            settings.customTapGridEnabled -> {
                outcomeOf(
                    settings.effectiveTapGrid.resolve(x, y, baseRtl, settings.invertTapZones, longTap = true),
                )
            }

            settings.showActionsOnLongTap -> {
                TapOutcome.PageActions
            }

            else -> {
                TapOutcome.Idle
            }
        }

    private fun outcomeOf(action: TapGridAction): TapOutcome =
        when (action) {
            TapGridAction.None -> TapOutcome.Idle
            TapGridAction.NextPage -> TapOutcome.Advance(forward = true)
            TapGridAction.PreviousPage -> TapOutcome.Advance(forward = false)
            TapGridAction.NextChapter -> TapOutcome.Chapter(forward = true)
            TapGridAction.PreviousChapter -> TapOutcome.Chapter(forward = false)
            TapGridAction.ToggleControls -> TapOutcome.ToggleChrome
            TapGridAction.ShowMenu -> TapOutcome.PageActions
        }
}
