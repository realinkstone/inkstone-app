package moe.boundless.feature.reader.comic

import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.comic.flow.CacheAhead
import moe.boundless.feature.reader.comic.flow.ChapterEdges
import moe.boundless.feature.reader.comic.flow.FlowFacts
import moe.boundless.feature.reader.comic.flow.LoadMemory
import moe.boundless.feature.reader.comic.flow.PageAspects
import moe.boundless.feature.reader.comic.flow.ProgressFeed
import moe.boundless.feature.reader.comic.flow.Stitching
import moe.boundless.feature.reader.comic.flow.WebtoonWatch
import moe.boundless.feature.reader.rules.ReaderKind
import moe.boundless.feature.reader.session.ReaderController
import moe.boundless.feature.reader.session.ReaderHost
import moe.boundless.feature.reader.session.ReaderSession

/**
 * How a comic moves between chapters and how it loads: the viewport into progress (`ViewportProgress.comic`), the four chapter
 * navigation modes (Buttons, Pull, Auto Advance, Infinite Scroll stitching), Cache Ahead through the preload gate and the page
 * warmer, and the webtoon detection that turns a paged title into a strip. The renderer reports geometry and decoded pages; every
 * decision about them is here (design sections 7 and 8).
 *
 * The true bottom, Auto Advance, Infinite Scroll, the lookahead and the end of the series are judged on every `ComicViewport` and
 * every `PageDecoded`, not only on a scroll: a chapter that fits its viewport never scrolls, so after its last page decodes the only
 * events are that decode and the report that follows it (the Flutter `_detectNonScrollableChapter`). The once per load flags are
 * keyed by chapter id and start over when the book is replaced, and a call that suspended (a step, the next chapter's fetch) looks
 * at the book again before it goes on, because the lane orders steps and not whole calls.
 *
 * It is offered every event after the session and the comic input, answers `ComicViewport`, `PageDecoded`, `PullReleased` and
 * `PagedOverscroll` of a comic, and sees `ScreenStarted` and `ScreenStopped` to close and reopen the preload gate (design 17.9).
 * The next chapter's lookahead is the session's: this controller starts it by reporting the position (`host.progress.moved`).
 */
internal class ComicFlowController(
    private val host: ReaderHost,
) : ReaderController {
    private val facts = FlowFacts(host)
    private val memory = LoadMemory(host)
    private val aspects = PageAspects()
    private val feed = ProgressFeed(host)
    private val cacheAhead = CacheAhead(host)
    private val edges = ChapterEdges(host, memory, facts)
    private val stitching = Stitching(host, memory, facts, cacheAhead)
    private val webtoon = WebtoonWatch(host, aspects)

    init {
        memory.whenReplaced {
            aspects.clear()
            webtoon.reset()
            cacheAhead.reset()
        }
    }

    override suspend fun handle(event: ReaderEvent): Boolean {
        if (host.current.kind != ReaderKind.Comic) return false
        return when (event) {
            is ReaderEvent.ComicViewport -> answered { viewport(event) }
            is ReaderEvent.PageDecoded -> answered { decoded(event) }
            is ReaderEvent.PullReleased -> answered { edges.pullReleased(event) }
            is ReaderEvent.PagedOverscroll -> answered { edges.pagedOverscroll(event) }
            ReaderEvent.ScreenStopped -> unanswered { cacheAhead.stop() }
            ReaderEvent.ScreenStarted -> unanswered { cacheAhead.start() }
            else -> false
        }
    }

    override suspend fun onOpened(session: ReaderSession) {
        memory.reset()
        stitching.opened()
        cacheAhead.opened()
    }

    override suspend fun onClosing() {
        stitching.close()
        cacheAhead.close()
    }

    override suspend fun onDestroyed() {
        stitching.close()
        cacheAhead.close()
    }

    // Runs [work] for an event this controller answers.
    private suspend inline fun answered(work: () -> Unit): Boolean {
        work()
        return true
    }

    // Runs [work] for an event every controller sees: the answer stays false so the others get it.
    private inline fun unanswered(work: () -> Unit): Boolean {
        work()
        return false
    }

    private suspend fun viewport(report: ReaderEvent.ComicViewport) {
        // A report of a chapter the book no longer holds is a late one from a renderer that has not caught up with a step.
        val chapter = memory.chapter(report.chapterId) ?: return
        memory.note(report)
        cacheAhead.reached(chapter, report.page)
        evaluate(report)
    }

    private suspend fun decoded(page: ReaderEvent.PageDecoded) {
        val chapter = memory.chapter(page.chapterId) ?: return
        if (page.page !in chapter.pages.indices) return
        if (page.page == chapter.pages.lastIndex) memory.lastDecoded += page.chapterId
        aspects.record(page.chapterId, page.page, page.aspect)
        // The report may have come first: its judgement waited for this page.
        memory.latest?.let { evaluate(it) }
        webtoon.decoded(chapter)
    }

    // Everything a report can decide, from the report and what the book has shown. Each step can suspend, and the book may have
    // been replaced by then, in which case what is left of the report is about a chapter that is gone.
    private suspend fun evaluate(report: ReaderEvent.ComicViewport) {
        val chapter = memory.chapter(report.chapterId) ?: return
        val token = memory.generation
        val strip = report.cellCount == 0
        val stitched = (memory.book()?.chapters?.size ?: 0) > 1
        if (strip && stitched) {
            stitching.crossed(report)
            if (!memory.isCurrent(token)) return
        }
        feed.report(report, chapter)
        if (!strip || !memory.isCurrent(token)) return
        val decoded = report.lastPageDecoded || report.chapterId in memory.lastDecoded
        edges.finishLast(report, chapter, decoded)
        if (!memory.isCurrent(token)) return
        val nav = host.current.comicSettings.chapterNavigation
        when {
            nav.isAuto -> edges.autoAdvance(report, decoded)
            nav.isInfinite -> stitching.loadNext(report, token)
        }
    }
}
