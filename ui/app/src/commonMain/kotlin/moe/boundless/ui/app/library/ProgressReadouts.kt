package moe.boundless.ui.app.library

import androidx.compose.runtime.Immutable
import moe.boundless.core.model.library.LibraryProgressReadout
import moe.boundless.feature.library.LibraryCard

/**
 * How far through a saved title the viewer is, counted by episode. [permille] is the finished episodes plus how far into the open
 * one, over [known], from 0 to 1000.
 */
@Immutable
internal data class ReadoutProgress(
    /** Episodes finished, never above [known]. */
    val read: Int,
    /** Episodes the library knows about; always above zero. */
    val known: Int,
    val permille: Int,
) {
    /** The bar's fill, 0 to 1. */
    val fraction: Float get() = permille / PERMILLE_SCALE

    /** Whole percent watched. It rounds down, so only a finished title reads 100. */
    val percentRead: Int get() = (permille / PERCENT_DIVISOR).coerceIn(0, MAX_PERCENT)

    /** Whole percent left. */
    val percentLeft: Int get() = MAX_PERCENT - percentRead

    /** Episodes still to watch. */
    val chaptersLeft: Int get() = known - read

    private companion object {
        const val PERMILLE_SCALE = 1000f
        const val PERCENT_DIVISOR = 10
        const val MAX_PERCENT = 100
    }
}

/** The shapes a readout takes on a card. */
internal enum class ReadoutKind {
    PercentRead,
    PercentLeft,
    PercentLeftShort,
    ChaptersRead,
    ChaptersReadShort,
    ChaptersLeft,
    ChaptersLeftShort,
}

/** A readout and the numbers it shows: the first, and the second for "read/known". The words around them come from the view. */
@Immutable
internal class ReadoutLabel(
    val kind: ReadoutKind,
    val first: Int,
    val second: Int = 0,
) {
    /** The text with [left] standing for the word "left"; a percent sign and a slash are the same in every language. */
    fun text(left: String): String =
        when (kind) {
            ReadoutKind.PercentRead -> "$first%"
            ReadoutKind.PercentLeft -> "$first% $left"
            ReadoutKind.PercentLeftShort -> "$first%"
            ReadoutKind.ChaptersRead -> "$first/$second"
            ReadoutKind.ChaptersReadShort -> "$first"
            ReadoutKind.ChaptersLeft -> "$first $left"
            ReadoutKind.ChaptersLeftShort -> "$first"
        }
}

/** The progress readouts of a card. */
internal object ProgressReadouts {
    /** The progress of [card], or null while its episode total or its progress is unknown. */
    fun of(card: LibraryCard): ReadoutProgress? {
        val known = card.knownChapters ?: return null
        val permille = card.progressPermille ?: return null
        if (known <= 0) return null
        return ReadoutProgress(card.readChapters.coerceIn(0, known), known, permille.coerceIn(0, MAX_PERMILLE))
    }

    /** The text for [readout], or null for [LibraryProgressReadout.None]. [short] drops the unit words for a badge that is too small. */
    fun label(
        progress: ReadoutProgress,
        readout: LibraryProgressReadout,
        short: Boolean,
    ): ReadoutLabel? =
        when (readout) {
            LibraryProgressReadout.None -> {
                null
            }

            LibraryProgressReadout.PercentRead -> {
                ReadoutLabel(ReadoutKind.PercentRead, progress.percentRead)
            }

            LibraryProgressReadout.PercentLeft -> {
                ReadoutLabel(if (short) ReadoutKind.PercentLeftShort else ReadoutKind.PercentLeft, progress.percentLeft)
            }

            LibraryProgressReadout.ChaptersRead -> {
                if (short) {
                    ReadoutLabel(ReadoutKind.ChaptersReadShort, progress.read)
                } else {
                    ReadoutLabel(ReadoutKind.ChaptersRead, progress.read, progress.known)
                }
            }

            LibraryProgressReadout.ChaptersLeft -> {
                ReadoutLabel(if (short) ReadoutKind.ChaptersLeftShort else ReadoutKind.ChaptersLeft, progress.chaptersLeft)
            }
        }

    private const val MAX_PERMILLE = 1000
}
