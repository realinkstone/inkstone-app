package moe.boundless.kmp.library.home

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import moe.boundless.core.model.library.LibraryProgressReadout
import moe.boundless.feature.library.LibraryCard
import moe.boundless.kmp.R

/**
 * How far through a saved title the reader is, counted by chapter (the Flutter `LibraryProgress`). [permille] is the finished
 * chapters plus how far into the open one, over [known], from 0 to 1000.
 */
@Immutable
internal data class ReadoutProgress(
    /** Chapters finished, never above [known]. */
    val read: Int,
    /** Chapters the library knows about; always above zero. */
    val known: Int,
    val permille: Int,
) {
    /** The bar's fill, 0 to 1. */
    val fraction: Float get() = permille / PERMILLE_SCALE

    /** Whole percent read. It rounds down, so only a finished title reads 100. */
    val percentRead: Int get() = (permille / PERCENT_DIVISOR).coerceIn(0, MAX_PERCENT)

    /** Whole percent left. */
    val percentLeft: Int get() = MAX_PERCENT - percentRead

    /** Chapters still to read. */
    val chaptersLeft: Int get() = known - read

    private companion object {
        const val PERMILLE_SCALE = 1000f
        const val PERCENT_DIVISOR = 10
        const val MAX_PERCENT = 100
    }
}

/** A readout as a string resource and the numbers it formats: the first, and the second for "read/known". */
@Immutable
internal class ReadoutLabel(
    @StringRes val res: Int,
    val first: Int,
    val second: Int = 0,
)

/** The progress readouts of a card (design section 5.1, the Flutter `libraryProgressOf` and `libraryProgressLabel`). */
internal object ProgressReadouts {
    /** The progress of [card], or null while its chapter total or its progress is unknown. */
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
                ReadoutLabel(R.string.library_readout_percent_read, progress.percentRead)
            }

            LibraryProgressReadout.PercentLeft -> {
                ReadoutLabel(
                    if (short) R.string.library_readout_percent_left_short else R.string.library_readout_percent_left,
                    progress.percentLeft,
                )
            }

            LibraryProgressReadout.ChaptersRead -> {
                if (short) {
                    ReadoutLabel(R.string.library_readout_chapters_read_short, progress.read)
                } else {
                    ReadoutLabel(R.string.library_readout_chapters_read, progress.read, progress.known)
                }
            }

            LibraryProgressReadout.ChaptersLeft -> {
                ReadoutLabel(
                    if (short) R.string.library_readout_chapters_left_short else R.string.library_readout_chapters_left,
                    progress.chaptersLeft,
                )
            }
        }

    private const val MAX_PERMILLE = 1000
}
