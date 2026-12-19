package moe.boundless.feature.reader.sheets.pages

import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.feature.reader.session.ReaderHost
import moe.boundless.feature.reader.sheets.chapters.SheetRules

/**
 * The jump to page dialog (ported from `_showJumpToPageDialog`): opened by the start label of the dock and by the Jump To Page
 * floating button, and by the page actions' own row. It is for a paged comic with more than one page, as the Flutter reader offers
 * it; a long strip scrolls and has no page to jump to. The sheet carries the page count and the page being read, held inside the
 * chapter. The page it picks is `JumpToPage(page)`, which the comic input answers and clamps, and closes the dialog. Used on the
 * lane only.
 */
internal class JumpToPageSheet(
    private val host: ReaderHost,
) {
    /** Whether the dialog applies to what is on screen now: a paged comic chapter of more than one page. */
    fun applies(): Boolean = pageCount() > 1 && host.current.comicSettings.readingMode.isPaged

    /** Opens the dialog when it applies and no other sheet is in the way. */
    fun open() {
        if (!SheetRules.mayOpenJump(host.current.sheet) || !applies()) return
        val state = host.current
        val chapterId = state.chapter?.id ?: return
        val count = pageCount()
        val current = (OpenPage.of(state, chapterId) ?: 0).coerceIn(0, count - 1)
        host.update { it.copy(sheet = ReaderSheet.JumpToPage(count, current)) }
    }

    // The pages of the chapter on screen, 0 for a novel or a body that is not there.
    private fun pageCount(): Int {
        val state = host.current
        val chapterId = state.chapter?.id ?: return 0
        val book = (state.body as? ReaderBody.Comic)?.book ?: return 0
        return book.chapters
            .firstOrNull { it.chapterId == chapterId }
            ?.pages
            ?.size ?: 0
    }
}
