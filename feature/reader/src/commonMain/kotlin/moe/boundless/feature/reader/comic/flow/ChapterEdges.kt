package moe.boundless.feature.reader.comic.flow

import moe.boundless.core.model.reader.PullDirection
import moe.boundless.feature.reader.ComicChapter
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.rules.ChapterTransitions
import moe.boundless.feature.reader.session.ReaderHost
import moe.boundless.feature.reader.session.StepCause
import kotlin.math.abs

/**
 * The ends of a chapter: what a pull or a swipe past them does, and what reaching the true bottom of a strip does (Auto Advance,
 * and the end of the series). Every way to another chapter goes through `host.steps`, which ignores a step while a load runs and
 * finishes the chapter left, so nothing here marks a chapter read on its own except the end of the last one. A call that
 * suspends in a step has nothing to do after it. Used on the lane only.
 */
internal class ChapterEdges(
    private val host: ReaderHost,
    private val memory: LoadMemory,
    private val facts: FlowFacts,
) {
    /**
     * A drag past either end let go. Only Pull acts on it, and only when the finger went the mode's distance
     * (`ChapterNavigationSettings.pullArmed`) toward a chapter that exists: a cancelled drag, a short one and a pull toward the
     * missing neighbour are nothing, and say nothing.
     */
    suspend fun pullReleased(release: ReaderEvent.PullReleased) {
        memory.book() ?: return
        val nav = host.current.comicSettings.chapterNavigation
        if (!nav.isPull || !nav.pullArmed(abs(release.distance))) return
        val forward = release.direction == PullDirection.Next
        if (!hasNeighbour(forward)) return
        host.steps.step(forward, StepCause.Pull)
    }

    /**
     * A paged layout swiped past its first or last cell. Buttons, Auto Advance and Infinite Scroll (which acts as Auto Advance
     * where there is no strip to stitch) need more than 70; Pull needs its own threshold, as the hint promised. Past the end of
     * the last chapter nothing can be pulled open, so even in Pull the swipe acts at 70 and the step finishes the series. Past
     * the start of the first chapter nothing happens.
     */
    suspend fun pagedOverscroll(swipe: ReaderEvent.PagedOverscroll) {
        memory.book() ?: return
        val settings = host.current.comicSettings
        if (!settings.readingMode.isPaged) return
        val reachable = hasNeighbour(swipe.forward)
        if (!reachable && !swipe.forward) return
        val nav = settings.chapterNavigation
        val distance = abs(swipe.distance)
        val enough = if (nav.isPull && reachable) nav.pullArmed(distance) else distance > ChapterTransitions.PAGED_SWIPE_THRESHOLD
        if (enough) host.steps.step(swipe.forward, StepCause.Pull)
    }

    /**
     * Auto Advance: at the true bottom of a strip, once per chapter load, after the last page has decoded and while a next chapter
     * exists, the next chapter opens by itself.
     */
    suspend fun autoAdvance(
        viewport: ReaderEvent.ComicViewport,
        decoded: Boolean,
    ) {
        val id = viewport.chapterId
        val index = facts.indexOf(id)
        val hasNext = index >= 0 && index < facts.count - 1
        val due = ChapterTransitions.shouldAutoAdvance(id in memory.autoAdvanced, viewport.extent, viewport.offset, decoded, hasNext)
        if (!due) return
        // Marked before the step, which suspends, so a second report does not start another; a refused step (a load in flight) is asked again.
        memory.autoAdvanced += id
        if (!host.steps.step(true, StepCause.AutoAdvance)) memory.autoAdvanced -= id
    }

    /**
     * The true bottom of the last chapter finishes it, once, after its last page decoded: there is no next chapter to hang the
     * read mark on, and a reader who scrolls the last chapter to its end produces no other signal.
     */
    suspend fun finishLast(
        viewport: ReaderEvent.ComicViewport,
        chapter: ComicChapter,
        decoded: Boolean,
    ) {
        val id = viewport.chapterId
        val index = facts.indexOf(id)
        val due =
            ChapterTransitions.shouldFinishLastChapter(
                alreadyTriggered = id in memory.finishedLast,
                isLastChapter = index >= 0 && index == facts.count - 1,
                pagesLoaded = chapter.pages.isNotEmpty(),
                lastPageDecoded = decoded,
                max = viewport.extent,
                pixels = viewport.offset,
            )
        if (!due) return
        memory.finishedLast += id
        host.progress.finished(id)
    }

    // Whether a chapter lies that way. With Skip Read Chapters the step target may be farther, but it exists exactly when this does.
    private fun hasNeighbour(forward: Boolean): Boolean {
        val chapter = host.current.chapter ?: return false
        return if (forward) chapter.hasNext else chapter.hasPrevious
    }
}
