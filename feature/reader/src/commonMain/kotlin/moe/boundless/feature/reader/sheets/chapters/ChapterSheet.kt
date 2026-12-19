package moe.boundless.feature.reader.sheets.chapters

import moe.boundless.core.common.runDetached
import moe.boundless.core.model.reader.PageThumbAspect
import moe.boundless.core.model.reader.PageThumbSize
import moe.boundless.feature.reader.ChapterSheetTab
import moe.boundless.feature.reader.rules.ReaderKind
import moe.boundless.feature.reader.session.ReaderHost

/**
 * The chapter sheet of both readers (design 5.5; ported from `showReaderChapterSheet`): the chapters of the reader's list with a
 * search, Hide Read, Chapter Order and the open chapter marked, and the Pages tab. Opening a chapter from it, Jump to Latest
 * Chapter and the page picked in the Pages tab are `OpenChapterOf`, which closes the sheet and asks the session for the chapter.
 * Mark Read Up To Here is [markReadUpTo]. A novel has no Pages tab, as the Flutter prose reader has none. The work of one opening
 * lives in [OpenChapterSheet]. Used on the lane only.
 */
internal class ChapterSheet(
    private val host: ReaderHost,
) {
    private var open: OpenChapterSheet? = null
    private val marking =
        MarkReadUpTo(host.chapter.series, host.services.readMarks, host.services.seams.account) { text, isError ->
            host.message(text, isError)
        }

    /** Opens the sheet when the reader is open and no other sheet is in the way. */
    fun open() {
        val ready = host.session?.ready ?: return
        if (open?.active == true || !SheetRules.mayOpen(host.current.sheet)) return
        open?.stop()
        val listing = ChapterListing.of(ready, host.settings.comics)
        open =
            OpenChapterSheet(
                host,
                listing,
                ready.list.chapters
                    .lastOrNull()
                    ?.id,
            ).also { it.start() }
    }

    /** The sheet is going, by a close, a chapter opened from it, or the reader leaving. */
    fun close() {
        open?.stop()
        open = null
    }

    fun search(text: String) {
        following()?.search(text)
    }

    fun showTab(tab: ChapterSheetTab) {
        if (tab == ChapterSheetTab.Pages && host.current.kind != ReaderKind.Comic) return
        following()?.showTab(tab)
    }

    fun stepPages(forward: Boolean) {
        following()?.stepPages(forward)
    }

    fun retryPages() {
        following()?.retryPages()
    }

    /** Hide Read is the series page's switch, so it is written to the shared store and the sheet follows the store. */
    suspend fun hideRead(hide: Boolean) {
        if (following() == null) return
        write { host.services.chapterList.setHideRead(hide) }
    }

    suspend fun thumbSize(size: PageThumbSize) {
        if (following() == null) return
        write { host.services.chapterList.setPageThumbSize(size) }
    }

    suspend fun thumbAspect(aspect: PageThumbAspect) {
        if (following() == null) return
        write { host.services.chapterList.setPageThumbAspect(aspect) }
    }

    /** Marks the chapters of the reader's list up to [chapterId] read. The sheet stays open: the rows are the feedback. */
    suspend fun markReadUpTo(chapterId: String) {
        val ready = host.session?.ready ?: return
        marking.run(ready.list.chapters, chapterId)
    }

    private fun following(): OpenChapterSheet? = open?.takeIf { it.active }

    // DataStore throws when the disk refuses a write, and a detached coroutine that throws ends the process.
    private suspend fun write(change: suspend () -> Unit) {
        runDetached(onFailure = { host.message(SAVE_FAILED, isError = true) }) { change() }
    }

    private companion object {
        const val SAVE_FAILED = "Couldn't save that choice."
    }
}
