package moe.boundless.kmp.reader.novel

import moe.boundless.feature.reader.ReaderCommand
import kotlin.math.roundToInt

/** What the renderer does for a command, in its own terms. Each is performed once. */
internal sealed interface NovelAction {
    /** One screen forward or back. The adapter order is the reading order, so right to left changes nothing here. */
    data class Turn(
        val forward: Boolean,
        val auto: Boolean,
    ) : NovelAction

    /** A scrolling text moves a share of its viewport. */
    data class ScrollViewport(
        val forward: Boolean,
        val share: Double,
    ) : NovelAction

    /** A scrolling text moves one line. */
    data class ScrollLine(
        val forward: Boolean,
    ) : NovelAction

    /** Shows the screen [page] from 0 of a paged text. */
    data class ShowPage(
        val chapterId: String,
        val page: Int,
    ) : NovelAction

    /** Moves to a share of the chapter's characters. */
    data class ToFraction(
        val chapterId: String,
        val fraction: Double,
    ) : NovelAction

    /** The e-ink flash. */
    data object Flash : NovelAction
}

/** Maps the holder's commands to the renderer's actions, and says which it can never perform in the layout it has. */
internal object NovelCommands {
    /** The action for [command] in a paged ([paged] true) or a scrolling text, or null for one that layout has no use for. */
    fun map(
        command: ReaderCommand,
        paged: Boolean,
    ): NovelAction? =
        when (command) {
            is ReaderCommand.TurnPage -> if (paged) NovelAction.Turn(command.forward, command.auto) else null
            is ReaderCommand.ScrollViewport -> if (paged) null else NovelAction.ScrollViewport(command.forward, command.fraction)
            is ReaderCommand.ScrollLine -> if (paged) null else NovelAction.ScrollLine(command.forward)
            is ReaderCommand.ShowPage -> if (paged) NovelAction.ShowPage(command.chapterId, command.page) else null
            is ReaderCommand.ScrollToFraction -> NovelAction.ToFraction(command.chapterId, command.fraction)
            is ReaderCommand.ZoomStep, ReaderCommand.ResetZoom -> null
            ReaderCommand.Flash -> NovelAction.Flash
        }

    /** One line of a scrolling text, in dp: the step of the Mac Up and Down keys (the Flutter reader's 56). */
    const val LINE_DP: Double = 56.0

    /** The distance of one line in pixels, signed. */
    fun linePx(
        forward: Boolean,
        density: Float,
    ): Int = ((if (forward) 1 else -1) * LINE_DP * density).roundToInt()

    /** Whether an automatic page turn is dropped: a finger on the pages makes the timer wait, and the next tick tries again. */
    fun dropsAutoTurn(
        action: NovelAction.Turn,
        touching: Boolean,
    ): Boolean = action.auto && touching
}
