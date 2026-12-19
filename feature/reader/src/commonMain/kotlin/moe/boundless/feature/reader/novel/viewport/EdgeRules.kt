package moe.boundless.feature.reader.novel.viewport

import moe.boundless.core.model.reader.ChapterNavigationSettings
import moe.boundless.feature.reader.rules.ChapterTransitions
import moe.boundless.feature.reader.session.StepCause

/**
 * Whether a drag past an end of the chapter opens the chapter beyond it, for the four modes (ported from `ChapterPullListener`,
 * `ProseAutoAdvance`, `proseEdgeThreshold` and `_onSlideNotification` of the Flutter prose reader). The answer is the cause of the
 * chapter step, or null when nothing happens. Distances are the renderer's: how far the finger went past the edge. Pure.
 */
internal object EdgeRules {
    /**
     * A scrolling novel let go past an end by [distance] (`PullReleased`). Pull opens the neighbour when the drag reaches the
     * sensitivity's threshold and there is one. Auto Advance and Infinite Scroll go forward only: a drag past the end of
     * [ChapterTransitions.NOVEL_AUTO_EDGE_PULL], or any drag that comes to rest with the text scrolled to its end ([restedAtEnd]),
     * and on the last chapter that finishes it. Buttons never turns a chapter by a drag.
     */
    fun scrolled(
        nav: ChapterNavigationSettings,
        forward: Boolean,
        distance: Double,
        restedAtEnd: Boolean,
        hasNext: Boolean,
        hasPrevious: Boolean,
    ): StepCause? =
        when {
            nav.isPull -> {
                if (nav.pullArmed(distance) && (if (forward) hasNext else hasPrevious)) StepCause.Pull else null
            }

            nav.advancesByItself -> {
                val reached = distance >= ChapterTransitions.novelEdgeThreshold(nav, forward = true) || restedAtEnd
                if (forward && reached) StepCause.AutoAdvance else null
            }

            else -> {
                null
            }
        }

    /**
     * A paged novel swiped past its first or last page by [distance] (`PagedOverscroll`). Pull wants the threshold of the
     * sensitivity toward a neighbour that exists; past the last chapter a swipe of that length still finishes it, as the Flutter
     * slide did. Buttons wants more than the firm 70 either way, and Auto Advance and Infinite Scroll more than a light 24
     * forward and the firm 70 back. Going back needs a chapter before this one.
     */
    fun paged(
        nav: ChapterNavigationSettings,
        forward: Boolean,
        distance: Double,
        hasNext: Boolean,
        hasPrevious: Boolean,
    ): StepCause? {
        val neighbour = if (forward) hasNext else hasPrevious
        if (nav.isPull) {
            val reached = if (neighbour) nav.pullArmed(distance) else forward && distance > nav.pullThreshold
            return if (reached) StepCause.Pull else null
        }
        if (!forward && !hasPrevious) return null
        if (distance <= ChapterTransitions.novelEdgeThreshold(nav, forward)) return null
        return if (forward && nav.advancesByItself) StepCause.AutoAdvance else StepCause.Pull
    }
}
