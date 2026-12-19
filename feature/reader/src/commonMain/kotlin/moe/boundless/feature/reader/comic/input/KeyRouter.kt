package moe.boundless.feature.reader.comic.input

import moe.boundless.feature.reader.ReaderCommand
import moe.boundless.feature.reader.ReaderDestination
import moe.boundless.feature.reader.rules.KeyAction
import moe.boundless.feature.reader.rules.KeyPress
import moe.boundless.feature.reader.rules.ReaderKeyMap
import moe.boundless.feature.reader.session.ReaderHost
import moe.boundless.feature.reader.session.StepCause

/**
 * What a hardware key, a volume key or a Mac shortcut does to a comic. The shared [ReaderKeyMap] resolves the press from the
 * settings in force, and this runs the action. Used on the lane only.
 */
internal class KeyRouter(
    private val host: ReaderHost,
    private val moves: PageMoves,
) {
    /** True when the reader answers to [press]; a key it does not know is left to the view. */
    suspend fun handle(press: KeyPress): Boolean {
        val settings = host.current.comicSettings
        val device = host.services.device
        val keys =
            ReaderKeyMap(
                // The Mac is the one device a pointer selects on, and the one with the Mac shortcuts.
                mac = device.selectsWithPointer,
                mode = settings.readingMode,
                followReadingDirection = settings.hardwareKeysFollowReadingDirection,
                invert = settings.invertHardwareKeys,
                // Only a device that can take the volume keys from the system has them, whatever a stale setting says.
                volumeKeysPageTurn = settings.volumeKeysPageTurn && device.supportsVolumeKeys,
                volumeScrollPercent = settings.volumeKeyScrollPercent,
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

            KeyAction.NextChapter -> host.steps.step(forward = true, cause = StepCause.Key)

            KeyAction.PreviousChapter -> host.steps.step(forward = false, cause = StepCause.Key)

            KeyAction.ToggleControls -> host.chrome.toggle()

            // The destroy hook of the session writes what the pop leaves pending.
            KeyAction.Close -> host.navigate(ReaderDestination.Close)

            KeyAction.ZoomIn -> moves.command(ReaderCommand.ZoomStep(zoomIn = true))

            KeyAction.ZoomOut -> moves.command(ReaderCommand.ZoomStep(zoomIn = false))

            KeyAction.ResetZoom -> moves.command(ReaderCommand.ResetZoom)

            KeyAction.FirstPage -> moves.edgePage(last = false)

            KeyAction.LastPage -> moves.edgePage(last = true)

            KeyAction.LineNext -> moves.command(ReaderCommand.ScrollLine(forward = true))

            KeyAction.LinePrevious -> moves.command(ReaderCommand.ScrollLine(forward = false))

            is KeyAction.ScrollViewport -> moves.command(ReaderCommand.ScrollViewport(action.forward, action.percent / PERCENT))
        }
    }

    private companion object {
        const val PERCENT = 100.0
    }
}
