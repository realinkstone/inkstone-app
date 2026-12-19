package moe.boundless.feature.reader.novel.marks

import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import moe.boundless.core.common.runDetached
import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.feature.reader.session.ReaderHost

/**
 * The marks sheet and its state (ported from `showNovelMarksSheet`). `OpenMarks` shows `ReaderSheet.Marks` with every mark of the
 * title and the title's chapters in reading order, and the sheet is kept true to the store while it is open: a mark added,
 * edited or removed anywhere, here or on another device, changes its list. The first list opens the sheet, so it never shows
 * empty for the moment the store takes to answer. The tab, the sort and the search are the view's own. The follower ends when
 * the sheet is not the marks sheet any more, whoever took it away. The find bar is a bar and not a modal, so the sheet may
 * replace it; any other sheet in front keeps the marks sheet from opening. Used on the lane only.
 */
internal class MarksSheetFollower(
    private val host: ReaderHost,
) {
    private var job: Job? = null

    fun open() {
        val ready = host.session?.ready ?: return
        val front = host.current.sheet
        if (front is ReaderSheet.Marks || (front != null && front !is ReaderSheet.Find)) return
        val chapters = MarksChapters.of(ready)
        job?.cancel()
        var shown = false
        job =
            host.scope.launch(host.lane) {
                runDetached(onFailure = {}) {
                    host.services.marks
                        .observeTitle(host.chapter.series)
                        .takeWhile { isMine(shown) }
                        .collect { marks ->
                            shown = true
                            host.update { it.copy(sheet = ReaderSheet.Marks(marks, chapters)) }
                        }
                }
            }
    }

    /** The sheet is closing or giving way to another: the store is not followed any more. */
    fun stop() {
        job?.cancel()
        job = null
    }

    // Before the first list the sheet is not there yet; after it, the sheet in front must still be this one.
    private fun isMine(shown: Boolean): Boolean {
        val front = host.current.sheet
        return if (shown) front is ReaderSheet.Marks else front == null || front is ReaderSheet.Find
    }
}
