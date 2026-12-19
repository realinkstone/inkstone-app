package moe.boundless.feature.reader.sheets.pages

import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderUiState
import kotlin.math.floor

/**
 * The page being read, for the Pages tab's marker and the jump dialog's starting number (ported from `_currentPageForSheet`).
 * Known for the chapter on screen only. A paged comic reports its page (`ReaderProgress.page`); a landing the view has not placed
 * yet is where the viewport is about to be, so it comes first. A long strip reports a share, not a page, and its pages are not
 * all one height, so the page is the share of the pages: close enough to centre the grid on, and exactly 0 at the top. A stitched
 * strip measures over several chapters, so no page is named for it. Pure.
 */
internal object OpenPage {
    /** The page from 0 of [chapterId], or null when it is not the comic chapter on screen or its pages are unknown. */
    fun of(
        state: ReaderUiState,
        chapterId: String,
    ): Int? {
        if (state.chapter?.id != chapterId) return null
        val book = (state.body as? ReaderBody.Comic)?.book ?: return null
        val count =
            book.chapters
                .firstOrNull { it.chapterId == chapterId }
                ?.pages
                ?.size ?: 0
        if (count == 0) return null
        val landing = book.landing?.takeIf { it.chapterId == chapterId }
        val progress = state.progress
        val page =
            if (state.comicSettings.readingMode.isPaged) {
                landing?.page ?: progress.page.takeIf { it >= 0 } ?: 0
            } else {
                if (book.chapters.size > 1) return null
                floor((landing?.fraction ?: progress.fraction) * count).toInt()
            }
        return page.coerceIn(0, count - 1)
    }
}
