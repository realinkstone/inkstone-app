package moe.boundless.feature.reader.rules

import moe.boundless.core.model.reader.ChapterNavigationSettings
import kotlin.math.max

/**
 * The thresholds that decide when a reader moves to another chapter by itself, with the numbers of the Flutter comic and prose
 * readers. All distances are in dp or points.
 */
internal object ChapterTransitions {
    /** How far into the chapter (strip scroll fraction, paged cell fraction) the next chapter is prefetched. */
    const val PREFETCH_FRACTION: Double = 0.8

    /** The novel reader's paged lookahead: this many pages from the end. */
    const val NOVEL_PREFETCH_PAGES: Int = 2

    /** A strip counts as at its true bottom within this distance of its extent. */
    const val BOTTOM_SLACK: Double = 40.0

    /** A swipe past the first or last paged cell by more than this changes chapter (comics). */
    const val PAGED_SWIPE_THRESHOLD: Double = 70.0

    /** Infinite scroll loads the next chapter within this share of the extent from the end, never closer than [INFINITE_LEAD_FLOOR]. */
    const val INFINITE_LEAD_SHARE: Double = 0.2

    /** The least lead infinite scroll keeps, so a short chapter still gets a real distance. */
    const val INFINITE_LEAD_FLOOR: Double = 800.0

    /** The novel scroll reader's pull past the end when the mode advances by itself. */
    const val NOVEL_AUTO_EDGE_PULL: Double = 24.0

    /** The novel pull otherwise: firmer, so a bounce at the edge does not turn a chapter. */
    const val NOVEL_FIRM_EDGE_PULL: Double = 70.0

    /**
     * How long a scrolling novel rests at its end before Auto Advance and Infinite Scroll open the next chapter, so the break card
     * can be seen, the last line read and the step cancelled by scrolling back. A drag past the end does not wait.
     */
    const val NOVEL_DWELL_MILLIS: Long = 1800L

    /** Whether a position [max] long and scrolled to [pixels] is at the true bottom (a strip that fits its viewport is). */
    fun atTrueBottom(
        max: Double,
        pixels: Double,
    ): Boolean = max <= 0 || pixels >= max - BOTTOM_SLACK

    /**
     * Auto Advance: open the next chapter at the true bottom, once per chapter load, when the last page has decoded (a
     * placeholder inflated extent must not count) and a next chapter exists.
     */
    fun shouldAutoAdvance(
        alreadyTriggered: Boolean,
        max: Double,
        pixels: Double,
        lastPageDecoded: Boolean,
        hasNext: Boolean,
    ): Boolean = !alreadyTriggered && hasNext && lastPageDecoded && atTrueBottom(max, pixels)

    /** Whether reaching the bottom of the last chapter finishes it (there is no next chapter to hang the read mark on). */
    fun shouldFinishLastChapter(
        alreadyTriggered: Boolean,
        isLastChapter: Boolean,
        pagesLoaded: Boolean,
        lastPageDecoded: Boolean,
        max: Double,
        pixels: Double,
    ): Boolean = pagesLoaded && isLastChapter && !alreadyTriggered && lastPageDecoded && atTrueBottom(max, pixels)

    /** Infinite scroll: whether the scroll is close enough to the end of what is stitched to fetch the next chapter. */
    fun shouldLoadNextStripChapter(
        max: Double,
        pixels: Double,
    ): Boolean {
        val lead = max(max * INFINITE_LEAD_SHARE, INFINITE_LEAD_FLOOR)
        return !(max > 0 && pixels < max - lead)
    }

    /** Buttons, Pull and Auto Advance: whether to silently fetch the next chapter at [progress] (0 to 1). */
    fun shouldPrefetchNext(
        progress: Double,
        nav: ChapterNavigationSettings,
        alreadyRequested: Boolean,
        hasNext: Boolean,
    ): Boolean = !alreadyRequested && hasNext && nav.preloadNextChapter && progress >= PREFETCH_FRACTION

    /**
     * The novel reader's lookahead: within [NOVEL_PREFETCH_PAGES] of the last page when paged, past [PREFETCH_FRACTION] of the
     * scroll otherwise. Infinite Scroll runs on as Auto Advance there and needs the lead whatever the preload toggle says.
     */
    fun shouldPrefetchNovel(
        nav: ChapterNavigationSettings,
        paged: Boolean,
        page: Double,
        pageCount: Int,
        scrollProgress: Double,
        alreadyRequested: Boolean,
        hasNext: Boolean,
    ): Boolean {
        if (!nav.preloadNextChapter && !nav.isInfinite) return false
        if (alreadyRequested || !hasNext) return false
        return if (paged) pageCount - page <= NOVEL_PREFETCH_PAGES else scrollProgress >= PREFETCH_FRACTION
    }

    /** The novel edge pull that opens a chapter: light when the mode advances by itself and going forward, firm otherwise. */
    fun novelEdgeThreshold(
        nav: ChapterNavigationSettings,
        forward: Boolean,
    ): Double = if (forward && nav.advancesByItself) NOVEL_AUTO_EDGE_PULL else NOVEL_FIRM_EDGE_PULL

    /**
     * Infinite scroll: a chapter that scrolled past counts as read only if it was laid out and shown at some point and its last
     * page decoded, so a fling over a short chapter never credits one the reader did not see.
     */
    fun countsAsRead(
        everShown: Boolean,
        lastPageDecoded: Boolean,
    ): Boolean = everShown && lastPageDecoded
}
