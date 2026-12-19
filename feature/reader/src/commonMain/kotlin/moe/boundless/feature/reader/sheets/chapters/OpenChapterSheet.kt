package moe.boundless.feature.reader.sheets.chapters

import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import moe.boundless.core.common.runDetached
import moe.boundless.core.preferences.ChapterListSettings
import moe.boundless.feature.reader.ChapterSheetState
import moe.boundless.feature.reader.ChapterSheetTab
import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.feature.reader.session.ReaderHost
import moe.boundless.feature.reader.sheets.pages.PagesTab

/**
 * One opening of the chapter sheet. It follows Hide Read and the thumbnail options of `ChapterListPreferences` (the series page's
 * own switch) and the read marks of the title while it is open, so a change made anywhere, here, on the series page or by reading,
 * reaches the rows at once. The search, the tab and the Pages tab are its own and last as long as the sheet. The first answer of
 * the stores opens the sheet, so it never shows empty for the moment they take to answer; the follower ends when the chapter
 * sheet is not the sheet in front any more, whoever took it away. Used on the lane only.
 */
internal class OpenChapterSheet(
    private val host: ReaderHost,
    private val listing: ChapterListing,
    private val latestChapterId: String?,
) {
    private var job: Job? = null
    private var prefs: ChapterListSettings? = null
    private var read: Set<String> = emptySet()
    private var query = ""
    private var tab = ChapterSheetTab.Chapters
    private var shown = false
    private val pages = PagesTab(host, listing, ::publish)

    /** Whether it is following the stores: from the open until the sheet goes. */
    val active: Boolean get() = job?.isActive == true

    fun start() {
        job =
            host.scope.launch(host.lane) {
                runDetached(onFailure = {}) {
                    combine(host.services.chapterList.settings, host.services.readMarks.observe(host.chapter.series)) { p, r ->
                        p to r.readChapterIds
                    }.takeWhile { isMine() }
                        .collect { (p, r) ->
                            prefs = p
                            read = r
                            publish()
                        }
                }
            }
    }

    /** The sheet is closing or giving way: the stores are not followed any more and nothing in flight publishes. */
    fun stop() {
        job?.cancel()
        job = null
        pages.stop()
    }

    /** The search text changed. */
    fun search(text: String) {
        if (prefs == null) return
        query = text
        publish()
    }

    /** Shows [next]. The Pages tab starts on the chapter on screen and loads it. */
    fun showTab(next: ChapterSheetTab) {
        if (prefs == null) return
        tab = next
        if (next == ChapterSheetTab.Pages) pages.show()
        publish()
    }

    /** The Pages tab moves to the listed chapter after or before its own. */
    fun stepPages(forward: Boolean) {
        if (prefs == null || tab != ChapterSheetTab.Pages) return
        pages.step(forward)
        publish()
    }

    /** The Pages tab asks for its chapter again past the cache. */
    fun retryPages() {
        if (prefs == null || tab != ChapterSheetTab.Pages) return
        pages.retry()
        publish()
    }

    // Before the first answer the sheet is not there yet; after it, the sheet in front must still be this one.
    private fun isMine(): Boolean {
        val front = host.current.sheet
        return if (shown) front is ReaderSheet.Chapters else SheetRules.mayOpen(front)
    }

    private fun publish() {
        val settings = prefs ?: return
        if (!isMine()) return
        shown = true
        host.update { it.copy(sheet = ReaderSheet.Chapters(stateOf(settings))) }
    }

    private fun stateOf(settings: ChapterListSettings): ChapterSheetState {
        val currentId = host.current.chapter?.id
        val resume = currentId?.let(listing::indexOf)?.takeIf { it >= 0 }
        val places = listing.visible(ListingFilter(query, settings.hideRead, read, resume))
        val rows = listing.rows(places, read, currentId)
        return ChapterSheetState(
            rows = rows,
            query = query,
            hideRead = settings.hideRead,
            order = listing.order,
            currentRow = rows.indexOfFirst { it.isCurrent },
            tab = tab,
            pages = pages.view(),
            thumbSize = settings.pageThumbSize,
            thumbAspect = settings.pageThumbAspect,
            latestChapterId = latestChapterId,
        )
    }
}
