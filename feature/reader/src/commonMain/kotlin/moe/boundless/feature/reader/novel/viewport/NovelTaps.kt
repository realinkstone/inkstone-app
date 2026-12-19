package moe.boundless.feature.reader.novel.viewport

import moe.boundless.core.common.runDetached
import moe.boundless.core.preferences.reader.updateNovels
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.feature.reader.rules.NovelSelection
import moe.boundless.feature.reader.session.ReaderHost
import moe.boundless.feature.reader.session.StepCause
import moe.boundless.feature.reader.settings.ReadingSettingsViewModel

/**
 * Taps and long taps on the novel (ported from `_onTapZone`, `_handleTap`, `_handleLongPress` and `_offerTextSelection`). A tap
 * resolves to a zone or a grid cell ([NovelTapRules]); the middle zone and a cell set to Toggle Controls show or hide the
 * controls and stop running auto scroll when selection took the long press or Tap To Pause Instead Of Hold asks for a tap
 * ([NovelSelection.tapStopsAutoScroll]). A page zone does not stop it: it moves a page, as the Flutter zones do. A long tap is the
 * reader's only while text cannot be selected: it stops running auto scroll unless Tap To Pause took that, and the first one
 * offers to turn selection on. Used on the lane only.
 */
internal class NovelTaps(
    private val host: ReaderHost,
    private val moves: NovelMoves,
    private val autoScroll: NovelAutoScroll,
) {
    // The settings catch up with the write a moment later, so a second long tap in between must not offer again.
    private var offered = false

    suspend fun tap(tap: ReaderEvent.Tap) {
        // A right click has nothing to open on a novel: the platform's own text menu takes it.
        if (tap.secondary) return
        host.chrome.activity()
        if (tap.longTap) {
            longTap()
            return
        }
        when (val outcome = NovelTapRules.resolve(host.current.novelSettings, tap.x, tap.y)) {
            // Taps and keys share the keyboard step in the Flutter reader, which backs into the end of the chapter before.
            is NovelTapOutcome.Advance -> moves.advance(outcome.forward, StepCause.Key)

            is NovelTapOutcome.Chapter -> moves.chapter(outcome.forward)

            NovelTapOutcome.ToggleChrome -> toggleControls()

            NovelTapOutcome.QuickSettings -> host.update { it.copy(sheet = ReaderSheet.QuickSettings) }

            NovelTapOutcome.Idle -> Unit
        }
    }

    /** The middle zone, a Toggle Controls cell and Enter. */
    fun toggleControls() {
        val settings = host.current.novelSettings
        if (autoScroll.playing && NovelSelection.tapStopsAutoScroll(settings, host.services.device)) autoScroll.stop()
        host.chrome.toggle()
    }

    private suspend fun longTap() {
        val settings = host.current.novelSettings.let { if (offered) it.copy(markSelectionOffered = true) else it }
        val decision = NovelSelection.longTap(settings, host.services.device, autoScroll.playing)
        if (decision.stopsAutoScroll) autoScroll.stop()
        if (!decision.offersSelection) return
        // Remembered as it is shown, so the offer comes once however it is answered. The two answers are the marks controller's.
        offered = true
        host.update { it.copy(sheet = ReaderSheet.SelectionOffer) }
        runDetached(onFailure = { host.message(ReadingSettingsViewModel.WRITE_FAILED, isError = true) }) {
            host.services.preferences.updateNovels { it.copy(markSelectionOffered = true) }
        }
    }
}
