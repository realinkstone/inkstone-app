package moe.boundless.feature.reader.comic.input

import moe.boundless.core.model.reader.ReaderFloatingButton
import moe.boundless.core.model.reader.ReaderFloatingContext
import moe.boundless.core.model.reader.isAvailableIn
import moe.boundless.core.model.reader.visibleFloatingButtons
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderUiState
import moe.boundless.feature.reader.platform.ReaderDevice

/**
 * Which of the pinned floating buttons make sense now (the context of the Flutter `_buildControlButtons`). The chrome draws the
 * list [visible] gives and the comic input accepts a press of exactly those, so a button that is not drawn never does anything and
 * one that is drawn always does.
 */
public object FloatingButtons {
    /**
     * What the reader can do right now. [canDownload] is false for a title that cannot be queued for download (the Flutter local
     * source); no source of this build is local, so it is true unless a later slice says otherwise.
     */
    public fun contextOf(
        state: ReaderUiState,
        device: ReaderDevice,
        canDownload: Boolean = true,
    ): ReaderFloatingContext =
        ReaderFloatingContext(
            longStrip = state.comicSettings.readingMode.isLongStrip,
            rotationLockIgnored = device.rotationLockIgnored,
            autoPageTurnOn = state.comicSettings.autoPageTurnSeconds > 0,
            canDownload = canDownload,
        )

    /** The pinned buttons to draw, in pick order: none until the comic's pages are on screen, then those that make sense. */
    public fun visible(
        state: ReaderUiState,
        device: ReaderDevice,
        canDownload: Boolean = true,
    ): List<ReaderFloatingButton> {
        if (state.body !is ReaderBody.Comic) return emptyList()
        return visibleFloatingButtons(state.comicSettings.floatingButtons, contextOf(state, device, canDownload))
    }

    /** Whether [button] makes sense now, pinned or not. */
    public fun isAvailable(
        button: ReaderFloatingButton,
        state: ReaderUiState,
        device: ReaderDevice,
        canDownload: Boolean = true,
    ): Boolean = state.body is ReaderBody.Comic && button.isAvailableIn(contextOf(state, device, canDownload))
}
