package moe.boundless.feature.reader.comic.flow

import moe.boundless.core.common.Outcome
import moe.boundless.feature.reader.ComicChapter
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.open.ChapterBodies
import moe.boundless.feature.reader.open.ChapterPagesLoader
import moe.boundless.feature.reader.open.OpenedState
import moe.boundless.feature.reader.rules.ChapterTransitions
import moe.boundless.feature.reader.rules.ReaderKind
import moe.boundless.feature.reader.session.ReaderHost

/**
 * Infinite Scroll: the next chapter is fetched when the strip comes within a lead of its end and stitched on, once, under a
 * divider the renderer draws from the two labels (`StitchedStrip.dividerText`). While more than one chapter is stitched the strip's
 * scroll is not any one chapter's share, so each report says where the chapter in view runs on it (`StitchedStrip.chapterRange`) and
 * the session writes that chapter's own share (`stitched(true)`). A chapter scrolled past counts as read only if it was in view and
 * its last page decoded. The chapter in view is the one the renderer names in its report. Used on the lane only.
 */
internal class Stitching(
    private val host: ReaderHost,
    private val memory: LoadMemory,
    private val facts: FlowFacts,
    private val cacheAhead: CacheAhead,
) {
    // The book a fetch is running for, so a book that replaced it is not held up by a fetch nobody wants any more.
    private var fetchingFor = NONE
    private var closed = false

    // A fetch that failed is not asked again before this time, so a source that fails or is challenged is not hit on every report.
    private var retryAt = 0L

    /** A reader is opening. */
    fun opened() {
        closed = false
        fetchingFor = NONE
        retryAt = 0L
    }

    /** The reader is leaving: a fetch still running stitches nothing. */
    fun close() {
        closed = true
    }

    /**
     * Fetches the next chapter and stitches it on, when the strip is near its end and the chapter Next would open is the one
     * after the last stitched (with Skip Read Chapters it may be farther, and then the Next card is the way on). A fetch that fails
     * leaves the strip as it was, and a report after a short wait asks again; one that outlives its book, or the reader, stitches nothing.
     * [token] is the generation of the book the report belongs to.
     */
    suspend fun loadNext(
        viewport: ReaderEvent.ComicViewport,
        token: Int,
    ) {
        if (fetchingFor == token || closed || !memory.isCurrent(token) || host.now() < retryAt) return
        if (!ChapterTransitions.shouldLoadNextStripChapter(viewport.extent, viewport.offset)) return
        val ready = facts.ready ?: return
        val last = memory.book()?.chapters?.lastOrNull() ?: return
        val lastIndex = facts.indexOf(last.chapterId)
        val nextIndex = lastIndex + 1
        if (lastIndex < 0 || nextIndex >= facts.count) return
        fetchingFor = token
        try {
            val read = facts.readIds()
            if (!memory.isCurrent(token) || closed) return
            val chapters = ready.list.chapters
            val nav = host.current.comicSettings.chapterNavigation
            if (nav.stepIndex(lastIndex, chapters.size, forward = true) { chapters[it].id in read } != nextIndex) return
            val ref = facts.refAt(nextIndex) ?: return
            val answer = ChapterPagesLoader.load(ready.client, host.services.seams.downloads, ref)
            if (!memory.isCurrent(token) || closed) return
            val content = (answer as? Outcome.Success)?.value
            if (content == null) {
                retryAt = host.now() + RETRY_AFTER_MILLIS
                return
            }
            val target = OpenedState.chapter(ready.copy(index = nextIndex))
            val body =
                ChapterBodies.of(
                    kind = ReaderKind.Comic,
                    sourceId = ready.source.id,
                    chapter = chapters[nextIndex],
                    label = target.label,
                    content = content,
                    nowEpochMillis = host.now(),
                    landing = null,
                    endsSeries = !target.hasNext,
                    nextLabel = target.nextLabel,
                    firstLineIndent = false,
                )
            // A chapter with nothing to draw is stitched on as an empty one, so the strip goes on past it to the chapter after.
            val stitched =
                ((body as? ReaderBody.Comic)?.book?.chapters?.singleOrNull())
                    ?: ComicChapter(target.id, target.label, target.number, emptyList(), !target.hasNext, target.nextLabel)
            stitchOn(stitched)
        } finally {
            if (fetchingFor == token) fetchingFor = NONE
        }
    }

    /**
     * The report names a chapter after the one the dock shows: the chapters scrolled past are finished when they were in view and
     * their last page decoded, in reading order, before the session moves the dock to the new chapter. A fling over a short chapter
     * credits nothing for it, and scrolling back credits nothing at all.
     */
    suspend fun crossed(viewport: ReaderEvent.ComicViewport) {
        val inView = host.current.chapter?.id ?: return
        if (viewport.chapterId == inView) return
        val order = memory.book()?.chapters ?: return
        val from = order.indexOfFirst { it.chapterId == inView }
        val to = order.indexOfFirst { it.chapterId == viewport.chapterId }
        if (from < 0 || to <= from) return
        for (i in from until to) {
            val passed = order[i]
            val decoded = passed.pages.isNotEmpty() && passed.chapterId in memory.lastDecoded
            if (ChapterTransitions.countsAsRead(everShown = passed.chapterId in memory.shown, lastPageDecoded = decoded)) {
                host.progress.finished(passed.chapterId)
            }
        }
    }

    private suspend fun stitchOn(chapter: ComicChapter) {
        val book = memory.book() ?: return
        host.update { it.copy(body = ReaderBody.Comic(book.copy(chapters = book.chapters + chapter))) }
        memory.adopted()
        // The strip now measures its scroll over several chapters.
        host.progress.stitched(true)
        cacheAhead.enteredAhead(chapter)
    }

    private companion object {
        const val NONE = -1
        const val RETRY_AFTER_MILLIS = 15_000L
    }
}
