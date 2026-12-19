package moe.boundless.feature.series.library

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.data.library.ReadMarks
import moe.boundless.data.library.ReadOrigin
import moe.boundless.feature.series.chapters.SeriesPage
import kotlin.coroutines.CoroutineContext

/**
 * The read mark events of the series page (design section 5.4): one chapter read or unread, everything up to a chapter, every
 * chapter read, every chapter unread. They are the reader's own marks ([ReadOrigin.Manual]). The page needs no state of its
 * own for them: it follows [ReadMarks.observe], so a mark shows as soon as the store has it. A write finishes even when the
 * screen goes away, and a failure is told to a screen that is still there.
 *
 * It writes into the [page] and calls [publish], all on [lane], so the page needs no lock.
 */
internal class ReadMarkEdits(
    private val series: SeriesRef,
    private val readMarks: ReadMarks,
    private val page: SeriesPage,
    private val ids: IdSequence,
    private val scope: CoroutineScope,
    private val lane: CoroutineContext,
    private val publish: () -> Unit,
) {
    /** One chapter of the list read or unread. An id the list does not hold does nothing. */
    fun setRead(
        chapterId: String,
        read: Boolean,
    ) {
        if (!page.isReady || !page.hasChapter(chapterId)) return
        write {
            if (read) readMarks.markRead(series, listOf(chapterId), ReadOrigin.Manual) else readMarks.markUnread(series, listOf(chapterId))
        }
    }

    /** Several chapters of the list read or unread in one write. Ids the list does not hold are left out. */
    fun setReadAll(
        chapterIds: List<String>,
        read: Boolean,
    ) {
        if (!page.isReady) return
        val known = chapterIds.distinct().filter { page.hasChapter(it) }
        if (known.isEmpty()) return
        write {
            if (read) readMarks.markRead(series, known, ReadOrigin.Manual) else readMarks.markUnread(series, known)
        }
    }

    /** The chapter and every chapter before it in reading order, whatever the filters hide. */
    fun markUpTo(chapterId: String) {
        if (!page.isReady) return
        val upTo = page.idsThrough(chapterId) ?: return
        write { readMarks.markRead(series, upTo, ReadOrigin.Manual) }
    }

    /** Every chapter the list holds, whatever the filters hide. */
    fun markAllRead() {
        val all = if (page.isReady) page.chapterIds() else emptyList()
        if (all.isEmpty()) return
        write { readMarks.markRead(series, all, ReadOrigin.Manual) }
    }

    /** Every mark of the title, including those of chapters the source no longer lists. */
    fun markAllUnread() {
        if (!page.isReady) return
        write { readMarks.markAllUnread(listOf(series)) }
    }

    private fun write(change: suspend () -> Outcome<Int>) {
        scope.launch(lane) {
            val failure = withContext(NonCancellable) { change().failureOrNull() }
            if (!isActive || failure == null) return@launch
            page.message = failure.toMessage(ids)
            publish()
        }
    }
}
