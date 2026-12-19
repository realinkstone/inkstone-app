package moe.boundless.data.reader

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.reader.MarkColor
import moe.boundless.core.model.reader.MarkStyle
import moe.boundless.core.model.reader.novel.MarkKind
import moe.boundless.core.model.reader.novel.NovelMark

/** What the reader hands over to make a mark. The store mints the id and the times and decides the kind of a text mark. */
public data class NovelMarkDraft(
    val chapterId: String,
    val quote: String,
    val prefix: String = "",
    val occurrence: Int = 0,
    val paragraph: Int = 0,
    val progress: Double = 0.0,
    val color: MarkColor = MarkColor.Yellow,
    val style: MarkStyle = MarkStyle.Highlighter,
    val note: String = "",
    /** [MarkKind.Bookmark] to make a bookmark. Anything else becomes a highlight, or a note when [note] is not blank. */
    val kind: MarkKind = MarkKind.Highlight,
)

/** A change to a mark. A null field is left alone. */
public data class NovelMarkChange(
    val color: MarkColor? = null,
    val style: MarkStyle? = null,
    val note: String? = null,
)

/**
 * The notes, highlights and bookmarks of the novel reader (the Flutter `NovelMarksStore`). Writes return an [Outcome]; the
 * reads that return a flow or a plain value cannot, so a refused read gives an empty list or null and the detail goes to the
 * `ErrorLog`. A title keeps at most [NovelMark.MAX_PER_TITLE] marks and a note at most [NovelMark.NOTE_MAX] characters.
 */
public interface NovelMarks {
    /** Every mark of [series], oldest first, now and after every change. */
    public fun observeTitle(series: SeriesRef): Flow<List<NovelMark>>

    /** The marks of one chapter in reading order, now and after every change. */
    public fun observeChapter(chapter: ChapterRef): Flow<List<NovelMark>>

    /** One mark by id, or null. */
    public suspend fun markById(id: String): NovelMark?

    /** Adds a mark and returns it. A title that is full is [moe.boundless.core.common.AppError.InvalidInput]. */
    public suspend fun add(
        series: SeriesRef,
        draft: NovelMarkDraft,
    ): Outcome<NovelMark>

    /**
     * Changes the colour, style or note of a mark. A note edit turns a highlight into a note and an emptied note back into a
     * highlight; a bookmark stays a bookmark. The update time always moves forward. Success carries the mark, or null when
     * there is no such mark.
     */
    public suspend fun edit(
        id: String,
        change: NovelMarkChange,
    ): Outcome<NovelMark?>

    /** Removes a mark. Success carries whether there was one. */
    public suspend fun remove(id: String): Outcome<Boolean>

    /** Removes every mark of [series]. Success carries how many. */
    public suspend fun removeTitle(series: SeriesRef): Outcome<Int>

    /** The titles that have a mark, for a backup export. */
    public suspend fun titlesWithMarks(): List<SeriesRef>
}
