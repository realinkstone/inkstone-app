package moe.boundless.feature.reader.novel.viewport

import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.feature.reader.ReaderDestination
import moe.boundless.feature.reader.rules.KeyAction
import moe.boundless.feature.reader.rules.KeyPress
import moe.boundless.feature.reader.rules.ReaderKeyMap
import moe.boundless.feature.reader.session.ReaderHost
import moe.boundless.feature.reader.session.StepCause

/**
 * What a hardware key, a volume key or a Mac shortcut does to a novel. The shared [ReaderKeyMap] resolves the press from the
 * settings in force (Invert Key Direction flips every key, volume keys included) and this runs the action (ported from
 * `ReaderKeyboardShortcuts` and its use in the prose reader). Arrows, Space, the Page keys and the volume keys step a page;
 * Command (Control) with an arrow changes chapter, and does nothing past either end; Enter shows or hides the controls; Escape
 * closes Find when it is open and the reader otherwise. On a Mac Command with Plus, Minus and 0 change the type size, Home and End
 * go to the ends of the chapter and Up and Down move a line in Scroll mode. Used on the lane only.
 */
internal class NovelKeys(
    private val host: ReaderHost,
    private val moves: NovelMoves,
    private val taps: NovelTaps,
    private val settings: NovelSettingsActions,
    private val closeFind: () -> Boolean,
) {
    /** True when the reader answers to [press]; a key it does not know is left to the view. */
    suspend fun handle(press: KeyPress): Boolean {
        val novel = host.current.novelSettings
        val device = host.services.device
        val keys =
            ReaderKeyMap(
                mac = device.selectsWithPointer,
                // Only the line keys of a Mac need to know the novel scrolls, and a novel has no reading direction for the arrows.
                mode = if (novel.readingMode.isPaged) null else ComicReadingMode.LongStrip,
                followReadingDirection = false,
                invert = novel.invertHardwareKeys,
                // Only a device that can take the volume keys from the system has them, whatever a stale setting says.
                volumeKeysPageTurn = novel.volumeKeysPageTurn && device.supportsVolumeKeys,
            )
        val action = keys.actionFor(press) ?: return false
        host.chrome.activity()
        run(action)
        return true
    }

    private suspend fun run(action: KeyAction) {
        when (action) {
            KeyAction.NextPage -> moves.advance(forward = true, cause = StepCause.Key)

            KeyAction.PreviousPage -> moves.advance(forward = false, cause = StepCause.Key)

            // The volume keys of a strip scroll a share of the viewport; a novel steps a page like every other key.
            is KeyAction.ScrollViewport -> moves.advance(action.forward, StepCause.Key)

            KeyAction.NextChapter -> moves.chapter(forward = true)

            KeyAction.PreviousChapter -> moves.chapter(forward = false)

            KeyAction.ToggleControls -> taps.toggleControls()

            // The destroy hook of the session writes what the pop leaves pending.
            KeyAction.Close -> if (!closeFind()) host.navigate(ReaderDestination.Close)

            KeyAction.ZoomIn -> settings.stepFont(increase = true)

            KeyAction.ZoomOut -> settings.stepFont(increase = false)

            KeyAction.ResetZoom -> settings.resetFont()

            KeyAction.FirstPage -> moves.edge(end = false)

            KeyAction.LastPage -> moves.edge(end = true)

            KeyAction.LineNext -> moves.line(forward = true)

            KeyAction.LinePrevious -> moves.line(forward = false)
        }
    }
}
