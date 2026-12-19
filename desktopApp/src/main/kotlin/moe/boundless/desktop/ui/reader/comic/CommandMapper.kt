package moe.boundless.desktop.ui.reader.comic

import moe.boundless.feature.reader.ReaderCommand

/** What the renderer does for a command, in its own terms. Each is performed once. */
internal sealed interface ComicAction {
    /** One cell forward or back. The adapter order is the reading order, so right to left changes nothing here. */
    data class Turn(
        val forward: Boolean,
        val auto: Boolean,
    ) : ComicAction

    /** A strip scrolls a share of its viewport. */
    data class ScrollViewport(
        val forward: Boolean,
        val share: Double,
    ) : ComicAction

    /** A strip scrolls one line. */
    data class ScrollLine(
        val forward: Boolean,
    ) : ComicAction

    /** Shows [page] of [chapterId]: the cell holding it, or the top of its row in a strip. */
    data class ShowPage(
        val chapterId: String,
        val page: Int,
    ) : ComicAction

    /** Moves to a share of the chapter, the scrubber. */
    data class ToFraction(
        val chapterId: String,
        val fraction: Double,
    ) : ComicAction

    /** One step of the zoom, the same as a zoom button. */
    data class Zoom(
        val zoomIn: Boolean,
    ) : ComicAction

    /** Back to 1x. */
    data object ResetZoom : ComicAction

    /** The e-ink flash. */
    data object Flash : ComicAction
}

/** Maps the holder's commands to the renderer's actions, and says which it can never perform in the layout it has. */
internal object CommandMapper {
    /** The action for [command] in a strip ([strip] true) or a paged layout, or null for one that layout has no use for. */
    fun map(
        command: ReaderCommand,
        strip: Boolean,
    ): ComicAction? =
        when (command) {
            is ReaderCommand.TurnPage -> if (strip) null else ComicAction.Turn(command.forward, command.auto)
            is ReaderCommand.ScrollViewport -> if (strip) ComicAction.ScrollViewport(command.forward, command.fraction) else null
            is ReaderCommand.ScrollLine -> if (strip) ComicAction.ScrollLine(command.forward) else null
            is ReaderCommand.ShowPage -> ComicAction.ShowPage(command.chapterId, command.page)
            is ReaderCommand.ScrollToFraction -> ComicAction.ToFraction(command.chapterId, command.fraction)
            is ReaderCommand.ZoomStep -> ComicAction.Zoom(command.zoomIn)
            ReaderCommand.ResetZoom -> ComicAction.ResetZoom
            ReaderCommand.Flash -> ComicAction.Flash
        }

    /**
     * Whether an automatic page turn is dropped: while the page is zoomed in or a finger is on the pages the timer's turn waits, and
     * the next tick tries again. The holder cannot see the zoom, so the renderer judges it, and acknowledges the command either way.
     */
    fun dropsAutoTurn(
        action: ComicAction.Turn,
        zoomedIn: Boolean,
        touching: Boolean,
    ): Boolean = action.auto && (zoomedIn || touching)
}
