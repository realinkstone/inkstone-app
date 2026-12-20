package moe.boundless.feature.reader.rules

import moe.boundless.core.model.reader.PagedProgress
import moe.boundless.core.model.reader.StripGeometry
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderProgress
import kotlin.math.abs

/**
 * When a renderer reports where its viewport is. One rule for every renderer, so a chapter that never scrolls still reports: the
 * old rule "only when the page or the fraction changed" sent nothing for a one page chapter after its page decoded, and with
 * nothing sent Auto Advance, Infinite Scroll, the lookahead and the end of the series all stopped silently (the bug the Flutter
 * reader fixed in `_detectNonScrollableChapter`). A report is sent at most once per display frame, when this says it changed.
 */
public object ViewportReport {
    /** Distances in dp or points closer than this are the same place. */
    public const val DISTANCE_STEP: Double = 1.0

    /** Shares closer than this are the same place. */
    public const val FRACTION_STEP: Double = 1e-4

    /**
     * Whether [next] differs from the report before it, [last], in anything the holder decides on. The first report, and the
     * first of a chapter, always do. The offset counts as a change at a whole dp or point, because the true bottom is judged
     * within 40 of the extent and Infinite Scroll within a lead of the extent, and a share would skip over both on a long strip.
     */
    public fun comicChanged(
        last: ReaderEvent.ComicViewport?,
        next: ReaderEvent.ComicViewport,
    ): Boolean =
        last == null ||
            last.chapterId != next.chapterId ||
            last.page != next.page ||
            last.cell != next.cell ||
            last.cellCount != next.cellCount ||
            last.lastPageDecoded != next.lastPageDecoded ||
            apart(last.extent, next.extent) ||
            apart(last.offset, next.offset)

    /** While only the offset moves, a report is sent at most this often. A fling at 120 Hz would otherwise cross into the holder every frame. */
    public const val OFFSET_ONLY_INTERVAL_MILLIS: Long = 50L

    /**
     * Whether a renderer sends [next] now, the rule it follows once per display frame. A change of anything the holder decides on
     * but the offset (the chapter, the page, the cell, the extent, whether the last page decoded) is sent at once. A change of the
     * offset alone is sent when [sinceLastMillis], the time since the report before it, has reached [OFFSET_ONLY_INTERVAL_MILLIS],
     * or when [settled] says the scroll has come to rest: the trailing report, so the last offset is never dropped and the true
     * bottom is judged where the strip stopped. The decisions that read the offset use windows of 40 dp and more, not single frames.
     */
    public fun comicDue(
        last: ReaderEvent.ComicViewport?,
        next: ReaderEvent.ComicViewport,
        sinceLastMillis: Long,
        settled: Boolean = false,
    ): Boolean {
        if (!comicChanged(last, next)) return false
        if (last == null || last.chapterId != next.chapterId || last.page != next.page || last.cell != next.cell) return true
        if (last.cellCount != next.cellCount || last.lastPageDecoded != next.lastPageDecoded || apart(last.extent, next.extent)) return true
        return settled || sinceLastMillis >= OFFSET_ONLY_INTERVAL_MILLIS
    }

    /** The novel counterpart of [comicDue]: only the scroll offset and the share, which follows it, wait for the interval. */
    public fun novelDue(
        last: ReaderEvent.NovelViewport?,
        next: ReaderEvent.NovelViewport,
        sinceLastMillis: Long,
        settled: Boolean = false,
    ): Boolean {
        if (!novelChanged(last, next)) return false
        if (last == null || last.paragraph != next.paragraph || last.offset != next.offset) return true
        if (last.page != next.page || last.pageCount != next.pageCount || apart(last.extent, next.extent)) return true
        return settled || sinceLastMillis >= OFFSET_ONLY_INTERVAL_MILLIS
    }

    /** The novel counterpart of [comicChanged]: the place, the page, the extent, the scroll offset or the share moved. */
    public fun novelChanged(
        last: ReaderEvent.NovelViewport?,
        next: ReaderEvent.NovelViewport,
    ): Boolean =
        last == null ||
            last.paragraph != next.paragraph ||
            last.offset != next.offset ||
            last.page != next.page ||
            last.pageCount != next.pageCount ||
            abs(last.fraction - next.fraction) >= FRACTION_STEP ||
            apart(last.extent, next.extent) ||
            apart(last.scrollOffset, next.scrollOffset)

    private fun apart(
        a: Double,
        b: Double,
    ): Boolean = abs(a - b) >= DISTANCE_STEP
}

/** What a viewport report means for the progress the dock draws and the history stores. */
internal object ViewportProgress {
    /**
     * The progress of a comic report. A paged layout ([ReaderEvent.ComicViewport.cellCount] above 0) is its cell over the last
     * cell (`PagedProgress.fractionOf`), the same number on every platform; a strip is its scroll over its extent, and 1 when it
     * does not scroll (`StripGeometry.scrollFraction`), measured over the chapter in view alone in a stitched strip, so a chapter
     * just reached reads 0 and not where it sits in the whole strip. [pageCount] is the chapter's number of pages, which the report
     * does not carry.
     */
    fun comic(
        viewport: ReaderEvent.ComicViewport,
        pageCount: Int,
    ): ReaderProgress =
        if (viewport.cellCount > 0) {
            ReaderProgress(
                fraction = PagedProgress.fractionOf(viewport.cell, viewport.cellCount),
                page = viewport.page,
                pageCount = pageCount,
                cellCount = viewport.cellCount,
                pageSpan = viewport.pageSpan.coerceIn(1, 2),
            )
        } else {
            ReaderProgress(
                fraction =
                    if (viewport.pageFraction >= 0.0) {
                        viewport.pageFraction.coerceIn(0.0, 1.0)
                    } else if (viewport.chapterExtent >= 0.0) {
                        StripGeometry.scrollFraction(viewport.offset - viewport.chapterStart, viewport.chapterExtent)
                    } else {
                        StripGeometry.scrollFraction(viewport.offset, viewport.extent)
                    },
                page = -1,
                pageCount = 0,
                cellCount = 0,
            )
        }

    /** Whether the whole of the chapter's text is on screen: one page when paged, no scroll extent when scrolling. */
    fun novelFits(viewport: ReaderEvent.NovelViewport): Boolean =
        if (viewport.pageCount >
            0
        ) {
            viewport.pageCount <= 1
        } else {
            viewport.extent <= 0
        }

    /**
     * The share of a novel chapter a report stands for: the share of its characters before the first visible line, which does not
     * move with the layout, and 1 when the whole text is on screen (there is nothing left to read, and the Flutter reader read
     * such a chapter as complete).
     */
    fun novel(viewport: ReaderEvent.NovelViewport): Double = if (novelFits(viewport)) 1.0 else viewport.fraction.coerceIn(0.0, 1.0)
}
