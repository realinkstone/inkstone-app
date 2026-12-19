package moe.boundless.feature.reader.rules

import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.library.ReadingPosition
import moe.boundless.core.model.library.ResumeResolver
import moe.boundless.core.model.reader.PagedProgress

/** Which reader a chapter needs. */
public enum class ReaderKind {
    Comic,
    Novel,
}

/** Where a chapter starts: the top of the chapter or a saved position, and whether the saved position is a seed to hold. */
internal data class StartPosition(
    /** 0 for the top. A value above 0 is a position to restore. */
    val fraction: Double,
    /** True when [fraction] came from the saved position: the writer holds it until the view has landed there. */
    val isSeed: Boolean,
)

/** Where a freshly shown chapter puts its viewport: a [page] for a paged comic, a [fraction] for a strip or a novel. */
internal data class LandingPlace(
    val page: Int?,
    val fraction: Double?,
)

/**
 * The rules of opening a chapter, shared by every entry (the series page, the Library Continue row, History, links): one route
 * carries a [moe.boundless.core.model.ChapterRef], and these rules decide the reader and where it lands.
 */
internal object ReaderOpening {
    /**
     * The reader a title needs: the novel reader for a title whose own medium (else its source's) is Novel, the comic reader
     * for everything else. A source that offers both says per title; a title that does not say is a comic.
     */
    fun kindOf(
        titleMedium: SourceMedium?,
        sourceMedium: SourceMedium?,
    ): ReaderKind = if ((titleMedium ?: sourceMedium) == SourceMedium.Novel) ReaderKind.Novel else ReaderKind.Comic

    /**
     * Where a chapter lands, from the saved [position] (null when the chapter was never opened) and whether it is marked read.
     * A finished chapter, or a read chapter left near its edge, opens from the top (a plain open of a chapter list row reads it
     * again); anything between resumes where the reader stopped. A resume that cannot be told from the top is not a seed.
     */
    fun landing(
        position: ReadingPosition?,
        markedRead: Boolean,
    ): StartPosition {
        if (position == null) return StartPosition(0.0, isSeed = false)
        val fraction = position.progressFraction.coerceIn(0.0, 1.0)
        if (ResumeResolver.isFinishedPosition(fraction, markedRead)) return StartPosition(0.0, isSeed = false)
        return StartPosition(fraction, isSeed = fraction > 0.0)
    }

    /**
     * Where the viewport lands for a saved share [fraction], or null for the top (nothing to restore). A paged comic opens on the
     * cell that share stands for, `PagedProgress.cellOf` over [pageCount] (a cell is a page until the spread slice), the inverse
     * of what it wrote; a strip and a novel land on the share itself. The session uses it for every chapter it shows, so an open, a
     * step, a reload and a jump land alike.
     */
    fun landingPlace(
        kind: ReaderKind,
        pagedComic: Boolean,
        pageCount: Int,
        fraction: Double,
    ): LandingPlace? {
        if (fraction <= 0.0) return null
        return if (kind == ReaderKind.Comic && pagedComic) {
            LandingPlace(page = PagedProgress.cellOf(fraction, pageCount), fraction = null)
        } else {
            LandingPlace(page = null, fraction = fraction)
        }
    }

    /**
     * The index of [chapterId] in the reader's list, or, when the id is gone (a source re-keyed its chapters) and [number] is
     * given, the chapter with that number or else the nearest one. Null when neither exists. The opener passes no number, since a
     * `ChapterRef` carries none, so for it a gone id is a missing chapter.
     */
    fun indexOf(
        chapters: List<SourceChapter>,
        chapterId: String,
        number: Double? = null,
    ): Int? {
        val byId = chapters.indexOfFirst { it.id == chapterId }
        if (byId >= 0) return byId
        val resolution = ResumeResolver.resolve(chapters, chapterId = chapterId, number = number)
        return resolution.index
    }
}
