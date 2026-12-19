package moe.boundless.feature.reader.comic.input

import moe.boundless.core.model.reader.ComicReadingMode

/**
 * The two quick reading mode actions of the comic's top bar (ported from `_cycleReadingMode` and `_toggleReadingDirection`).
 * Pure. The caller writes the answer as the source's override, which is what the quick settings sheet's own picker writes, so a tap
 * never changes the default of every other source.
 */
internal object ReadingModeActions {
    /**
     * Where the cycle button goes from [current]: any long strip to paged left to right, paged vertical back to the long strip,
     * and either horizontal paged layout to paged vertical. Three rungs, as the React Native `NEXT_READING_MODE` had; the picker of
     * the settings sheet still offers the gaps layout and right to left.
     */
    fun cycle(current: ComicReadingMode): ComicReadingMode =
        when {
            current.isLongStrip -> ComicReadingMode.PagedLtr
            current == ComicReadingMode.PagedVertical -> ComicReadingMode.LongStrip
            else -> ComicReadingMode.PagedVertical
        }

    /** The other horizontal direction, or null outside the two horizontal paged layouts, where the button does nothing. */
    fun flipped(current: ComicReadingMode): ComicReadingMode? =
        when (current) {
            ComicReadingMode.PagedLtr -> ComicReadingMode.PagedRtl
            ComicReadingMode.PagedRtl -> ComicReadingMode.PagedLtr
            else -> null
        }
}
