package moe.boundless.data.testing

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.reader.novel.MarkKind
import moe.boundless.core.model.reader.novel.NovelMark
import moe.boundless.data.reader.NovelMarkChange
import moe.boundless.data.reader.NovelMarkDraft
import moe.boundless.data.reader.NovelMarks

/** [NovelMarks] in memory with the rules of the database one: the cap, the note limit, the kind of a text mark and the clock that only moves forward. */
public class FakeNovelMarks(
    private val clock: () -> Long = { 1_000L },
) : NovelMarks {
    private val titles = MutableStateFlow<Map<SeriesRef, List<NovelMark>>>(emptyMap())
    private var next = 0

    /** When set, every write fails with this error and changes nothing. */
    public var failWith: AppError? = null

    /** The marks of [series] now. */
    public fun marksOf(series: SeriesRef): List<NovelMark> = titles.value[series].orEmpty()

    override fun observeTitle(series: SeriesRef): Flow<List<NovelMark>> = titles.map { it[series].orEmpty() }

    override fun observeChapter(chapter: ChapterRef): Flow<List<NovelMark>> =
        titles.map { all ->
            all[chapter.series]
                .orEmpty()
                .filter {
                    it.chapterId == chapter.chapterId
                }.sortedWith(compareBy({ it.paragraph }, { it.createdAtEpochMillis }, { it.id }))
        }

    override suspend fun markById(id: String): NovelMark? =
        titles.value.values
            .flatten()
            .firstOrNull { it.id == id }

    override suspend fun add(
        series: SeriesRef,
        draft: NovelMarkDraft,
    ): Outcome<NovelMark> {
        failWith?.let { return Outcome.Failure(it) }
        val list = titles.value[series].orEmpty()
        if (list.size >=
            NovelMark.MAX_PER_TITLE
        ) {
            return Outcome.Failure(AppError.InvalidInput("This title has as many notes and highlights as it can keep."))
        }
        val note = draft.note.take(NovelMark.NOTE_MAX)
        val now = clock()
        val mark =
            NovelMark(
                id = "fake-${next++}",
                chapterId = draft.chapterId,
                kind =
                    if (draft.kind ==
                        MarkKind.Bookmark
                    ) {
                        MarkKind.Bookmark
                    } else if (note.isBlank()) {
                        MarkKind.Highlight
                    } else {
                        MarkKind.Note
                    },
                quote = draft.quote,
                prefix = draft.prefix,
                occurrence = draft.occurrence.coerceAtLeast(0),
                paragraph = draft.paragraph.coerceAtLeast(0),
                progress = draft.progress.coerceIn(0.0, 1.0),
                color = draft.color,
                style = draft.style,
                note = note,
                createdAtEpochMillis = now,
                updatedAtEpochMillis = now,
            )
        titles.value = titles.value + (series to list + mark)
        return Outcome.Success(mark)
    }

    override suspend fun edit(
        id: String,
        change: NovelMarkChange,
    ): Outcome<NovelMark?> {
        failWith?.let { return Outcome.Failure(it) }
        val (series, current) =
            titles.value.entries.firstNotNullOfOrNull { (s, marks) -> marks.firstOrNull { it.id == id }?.let { s to it } }
                ?: return Outcome.Success(null)
        val note = change.note?.take(NovelMark.NOTE_MAX)
        val kind =
            when {
                note == null || current.kind == MarkKind.Bookmark -> current.kind
                note.isBlank() -> MarkKind.Highlight
                else -> MarkKind.Note
            }
        val edited =
            current.copy(
                kind = kind,
                color = change.color ?: current.color,
                style = change.style ?: current.style,
                note = note ?: current.note,
                updatedAtEpochMillis = maxOf(clock(), current.updatedAtEpochMillis + 1),
            )
        titles.value = titles.value + (series to titles.value.getValue(series).map { if (it.id == id) edited else it })
        return Outcome.Success(edited)
    }

    override suspend fun remove(id: String): Outcome<Boolean> {
        failWith?.let { return Outcome.Failure(it) }
        val (series, _) =
            titles.value.entries.firstNotNullOfOrNull { (s, marks) -> marks.firstOrNull { it.id == id }?.let { s to it } }
                ?: return Outcome.Success(false)
        titles.value = titles.value + (series to titles.value.getValue(series).filter { it.id != id })
        return Outcome.Success(true)
    }

    override suspend fun removeTitle(series: SeriesRef): Outcome<Int> {
        failWith?.let { return Outcome.Failure(it) }
        val count = titles.value[series].orEmpty().size
        titles.value = titles.value - series
        return Outcome.Success(count)
    }

    override suspend fun titlesWithMarks(): List<SeriesRef> =
        titles.value
            .filterValues { it.isNotEmpty() }
            .keys
            .toList()
}
