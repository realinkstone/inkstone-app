package moe.boundless.kmp.reader.wiring

import moe.boundless.feature.reader.ReaderLanding
import moe.boundless.feature.reader.ReaderUiState

/**
 * Where a renderer made again over a reader that stayed open lands. Android makes the activity again for a dark mode, font size or
 * language change while the holder keeps the reader, and the holder's landing was handled long ago, so the new renderer started at
 * the top of the chapter and reported it, which the history then wrote. It lands where the reader last reported instead, once, and
 * only when the holder has no landing of its own waiting.
 */
internal object ResumeLanding {
    /** The id of a landing the holder never issued: its `LandingHandled` changes nothing there. */
    const val ID: Long = -2L

    /** The place [state] last reported, or null before the reader has a chapter. */
    fun of(state: ReaderUiState): ReaderLanding? {
        val chapter = state.chapter?.id ?: return null
        val progress = state.progress
        return if (progress.cellCount > 0) {
            ReaderLanding(ID, chapter, page = progress.page, fraction = null)
        } else {
            ReaderLanding(ID, chapter, page = null, fraction = progress.fraction)
        }
    }
}
