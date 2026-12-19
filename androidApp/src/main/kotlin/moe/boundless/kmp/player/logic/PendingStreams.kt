package moe.boundless.kmp.player.logic

import moe.boundless.kmp.player.model.StreamOption

/** What the player does after a player page it opened gave no stream. */
internal sealed interface AfterOpenFailure {
    /** A security check the viewer can finish: the failure card with Verify. */
    data object Verify : AfterOpenFailure

    /** The stream the viewer was watching goes on; a short line says the player did not open. */
    data object Notice : AfterOpenFailure

    /** Go on to this option. */
    data class Next(
        val index: Int,
    ) : AfterOpenFailure

    /** No option is left: the failure card. */
    data object Card : AfterOpenFailure
}

/** The rules for the options that open a player page (pending streams). Pure, so a test pins them. */
internal object PendingStreams {
    /**
     * What follows a pending option that failed. A check the viewer can finish is the Verify card, whatever else is left. A stream
     * the viewer was watching ([keepsPrevious]) goes on and the failure is only said. Otherwise the fallback goes on to the next
     * untried option (pending ones last, [ServerFallback]), and when none is left the failure card shows.
     */
    fun afterFailure(
        options: List<StreamOption>,
        tried: Set<Int>,
        needsCheck: Boolean,
        keepsPrevious: Boolean,
    ): AfterOpenFailure =
        when {
            needsCheck -> AfterOpenFailure.Verify
            keepsPrevious -> AfterOpenFailure.Notice
            else -> ServerFallback.next(options, tried)?.let { AfterOpenFailure.Next(it) } ?: AfterOpenFailure.Card
        }

    /**
     * [options] with the pending option at [index] replaced by [found], the stream it led to. It keeps its place in the list, its
     * label and its server.
     */
    fun replaced(
        options: List<StreamOption>,
        index: Int,
        found: StreamOption,
    ): List<StreamOption> =
        options.mapIndexed { at, option ->
            if (at == index && option.isPending) found.copy(label = option.label, server = option.server) else option
        }

    /** Whether a stream the viewer was watching is still there to keep: it reached play and has not failed since. */
    fun keepsPrevious(
        opened: Boolean,
        failureShown: Boolean,
    ): Boolean = opened && !failureShown
}
