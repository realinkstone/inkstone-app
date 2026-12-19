package moe.boundless.feature.reader.novel.viewport

import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import moe.boundless.core.model.reader.PullDirection
import moe.boundless.feature.reader.ChapterDwell
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.rules.ChapterTransitions
import moe.boundless.feature.reader.session.ReaderHost
import moe.boundless.feature.reader.session.StepCause

/**
 * The chapter changes a drag past either end of the novel asks for. The renderer owns the live hint and the haptic tick while the
 * finger is down and reports only the release, so this judges the release against the mode ([EdgeRules]) and asks
 * `host.steps` for the chapter. A scrolling novel reports `PullReleased`, a paged one `PagedOverscroll`, and the renderer lets
 * the finger drag past the ends of text shorter than its viewport in Pull, Auto Advance and Infinite Scroll
 * (`ChapterNavigationSettings.overscrollsShortContent`), so a chapter of one screen or one page is pulled and advanced the same
 * way. A drag that comes to rest at the end of the scroll without going past it is sent as a release of distance 0, and the
 * renderer sends it for a drag only, never for a wheel, a key or a jump.
 *
 * Auto Advance and Infinite Scroll do not open the next chapter the instant the text rests at its end: that is a dwell of
 * `ChapterTransitions.NOVEL_DWELL_MILLIS`, published as `ReaderUiState.dwell` for the break card to count down, and scrolling back
 * from the end cancels it. A drag past the end of [ChapterTransitions.NOVEL_AUTO_EDGE_PULL] is deliberate and does not wait.
 * Used on the lane only.
 */
internal class NovelEdges(
    private val host: ReaderHost,
    private val position: NovelPosition,
) {
    // The last chapter is finished by Auto Advance once, however often the reader drags at its end.
    private var finishedFor: String? = null
    private var dwell: Job? = null
    private var dwellFor: String? = null

    /** A drag past an end of a scrolling novel was let go. */
    suspend fun pullReleased(
        direction: PullDirection,
        distance: Double,
    ) {
        if (host.current.novelSettings.readingMode.isPaged) return
        val forward = direction == PullDirection.Next
        val rested = position.report()?.let(position::restedAtEnd) == true
        val chapter = host.current.chapter ?: return
        val nav = host.settings.comics.chapterNavigation
        val cause =
            EdgeRules.scrolled(
                nav = nav,
                forward = forward,
                distance = distance,
                restedAtEnd = rested,
                hasNext = chapter.hasNext,
                hasPrevious = chapter.hasPrevious,
            ) ?: return
        val pulled = distance >= ChapterTransitions.novelEdgeThreshold(nav, forward = true)
        step(forward, cause, waits = cause == StepCause.AutoAdvance && !pulled)
    }

    /** A paged novel was swiped past its first or last page. */
    suspend fun pagedOverscroll(
        forward: Boolean,
        distance: Double,
    ) {
        if (!host.current.novelSettings.readingMode.isPaged) return
        val chapter = host.current.chapter ?: return
        val cause =
            EdgeRules.paged(
                nav = host.settings.comics.chapterNavigation,
                forward = forward,
                distance = distance,
                hasNext = chapter.hasNext,
                hasPrevious = chapter.hasPrevious,
            ) ?: return
        host.steps.step(forward, cause)
    }

    /** Auto scroll ran the text to its end: Auto Advance and Infinite Scroll go on to the next chapter, as a drag there would. */
    suspend fun autoScrolled() {
        if (!host.settings.comics.chapterNavigation.advancesByItself) return
        step(forward = true, cause = StepCause.AutoAdvance, waits = true)
    }

    /** A report of the viewport: scrolling back from the end cancels the countdown to the next chapter. */
    fun observed(viewport: ReaderEvent.NovelViewport) {
        if (dwell != null && !position.restedAtEnd(viewport)) cancelDwell()
    }

    /** The chapter on screen is not the one a countdown was started for: it is over. */
    fun guardChapter() {
        if (dwell != null && host.current.chapter?.id != dwellFor) cancelDwell()
    }

    /** The reader changed chapter or the book was replaced: the last chapter may be finished by Auto Advance again. */
    fun reset() {
        finishedFor = null
        cancelDwell()
    }

    private suspend fun step(
        forward: Boolean,
        cause: StepCause,
        waits: Boolean = false,
    ) {
        val chapter = host.current.chapter ?: return
        if (forward && !chapter.hasNext) {
            if (finishedFor == chapter.id) return
            finishedFor = chapter.id
        } else if (waits && forward) {
            startDwell(chapter.id)
            return
        }
        cancelDwell()
        host.steps.step(forward, cause)
    }

    // The countdown the break card shows. The step is taken when it ends, if the text is still at its end on the same chapter.
    private fun startDwell(chapterId: String) {
        if (dwell != null) return
        dwellFor = chapterId
        val millis = ChapterTransitions.NOVEL_DWELL_MILLIS
        host.update { it.copy(dwell = ChapterDwell(host.ids.next(), millis)) }
        dwell =
            host.scope.launch(host.lane) {
                delay(millis)
                val atEnd = position.report()?.let(position::restedAtEnd) == true
                val same = host.current.chapter?.id == chapterId
                dwell = null
                dwellFor = null
                host.update { it.copy(dwell = null) }
                if (atEnd && same) host.steps.step(true, StepCause.AutoAdvance)
            }
    }

    private fun cancelDwell() {
        dwell?.cancel()
        dwell = null
        dwellFor = null
        if (host.current.dwell != null) host.update { it.copy(dwell = null) }
    }
}
