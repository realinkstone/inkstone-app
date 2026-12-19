package moe.boundless.feature.reader.session.progress

import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.ReadingSession
import moe.boundless.feature.reader.open.OpenResult
import moe.boundless.feature.reader.rules.ReaderKind

/** What the reader tells the history about a chapter. Pure. */
internal object HistoryRows {
    /**
     * The row for chapter [index] of the reader's list at [fraction], with every field the merged [ReadingSession] has. The index
     * the history stores is the chapter's place in the source's own list, because a resume reads it back against that list; the
     * label is the one the dock shows. The rating is the title's, so History hides what the Library hides for a rated title that
     * was read and never saved.
     */
    fun sessionOf(
        series: SeriesRef,
        ready: OpenResult.Ready,
        index: Int,
        fraction: Double,
        page: Int? = null,
        pageCount: Int? = null,
    ): ReadingSession {
        val chapter = ready.list.chapters[index]
        val raw = ready.list.rawIndexOf(chapter.id)
        val place = if (raw >= 0) raw else index
        return ReadingSession(
            series = series,
            chapterId = chapter.id,
            sourceLabel = ready.source.name,
            title = ready.details.title,
            chapterLabel = chapter.labelAt(place),
            chapterIndex = place,
            chapterNumber = chapter.number,
            progressFraction = fraction.coerceIn(0.0, 1.0),
            isNovel = ready.kind == ReaderKind.Novel,
            coverUrl = ready.details.image,
            sourceAlwaysIncognito = ready.source.alwaysIncognito,
            contentRating = ready.details.contentRating,
            page = page,
            pageCount = pageCount,
        )
    }
}
