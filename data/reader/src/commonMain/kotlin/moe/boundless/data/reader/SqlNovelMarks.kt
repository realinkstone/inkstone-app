package moe.boundless.data.reader

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import migrations.NovelMarkEntity
import moe.boundless.core.common.AppError
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.Outcome
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.reader.MarkColor
import moe.boundless.core.model.reader.MarkStyle
import moe.boundless.core.model.reader.novel.MarkKind
import moe.boundless.core.model.reader.novel.NovelMark
import moe.boundless.core.model.reader.storedEnum
import moe.boundless.core.model.reader.storedName
import kotlin.random.Random
import kotlin.time.Clock

/**
 * [NovelMarks] over `novelMarkEntity`. Ids are minted as the Flutter store minted them (the time and a random number in base
 * 36), so a mark imported from a backup and a new one never share a form. Every write runs inside the database lock of one
 * transaction on the injected IO dispatcher.
 */
internal class SqlNovelMarks(
    private val database: BoundlessDatabase,
    private val dispatchers: DispatcherProvider,
    private val clock: Clock,
    private val random: Random = Random.Default,
) : NovelMarks {
    private val queries = database.novelMarkEntityQueries

    override fun observeTitle(series: SeriesRef): Flow<List<NovelMark>> =
        queries
            .selectForTitle(series.sourceId, series.mangaId)
            .asFlow()
            .mapToList(dispatchers.io)
            .distinctUntilChangedMarks()

    override fun observeChapter(chapter: ChapterRef): Flow<List<NovelMark>> =
        queries
            .selectForChapter(chapter.series.sourceId, chapter.series.mangaId, chapter.chapterId)
            .asFlow()
            .mapToList(dispatchers.io)
            .distinctUntilChangedMarks()

    private fun Flow<List<NovelMarkEntity>>.distinctUntilChangedMarks(): Flow<List<NovelMark>> =
        map { rows ->
            rows.map {
                it.toMark()
            }
        }.distinctUntilChanged()

    override suspend fun markById(id: String): NovelMark? =
        withContext(dispatchers.io) {
            try {
                queries.selectById(id).executeAsOneOrNull()?.toMark()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (
                @Suppress("TooGenericExceptionCaught") failure: Exception,
            ) {
                null
            }
        }

    override suspend fun add(
        series: SeriesRef,
        draft: NovelMarkDraft,
    ): Outcome<NovelMark> =
        write {
            if (queries.countForTitle(series.sourceId, series.mangaId).executeAsOne() >= NovelMark.MAX_PER_TITLE) {
                return@write Outcome.Failure(AppError.InvalidInput("This title has as many notes and highlights as it can keep."))
            }
            val note = draft.note.take(NovelMark.NOTE_MAX)
            val now = clock.now().toEpochMilliseconds()
            val mark =
                NovelMark(
                    id = newId(now),
                    chapterId = draft.chapterId,
                    kind =
                        when {
                            draft.kind == MarkKind.Bookmark -> MarkKind.Bookmark
                            note.isBlank() -> MarkKind.Highlight
                            else -> MarkKind.Note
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
            queries.insertMark(
                series.sourceId,
                series.mangaId,
                mark.id,
                mark.chapterId,
                mark.kind.storedName,
                mark.quote,
                mark.prefix,
                mark.occurrence.toLong(),
                mark.paragraph.toLong(),
                mark.progress,
                mark.color.storedName,
                mark.style.storedName,
                mark.note,
                mark.createdAtEpochMillis,
                mark.updatedAtEpochMillis,
            )
            Outcome.Success(mark)
        }

    override suspend fun edit(
        id: String,
        change: NovelMarkChange,
    ): Outcome<NovelMark?> =
        write {
            val current = queries.selectById(id).executeAsOneOrNull()?.toMark() ?: return@write Outcome.Success(null)
            val note = change.note?.take(NovelMark.NOTE_MAX)
            val kind =
                when {
                    note == null || current.kind == MarkKind.Bookmark -> current.kind
                    note.isBlank() -> MarkKind.Highlight
                    else -> MarkKind.Note
                }
            // The clock can stand still or step back between two edits; the update time must always move forward.
            val updated = maxOf(clock.now().toEpochMilliseconds(), current.updatedAtEpochMillis + 1)
            val next =
                current.copy(
                    kind = kind,
                    color = change.color ?: current.color,
                    style = change.style ?: current.style,
                    note = note ?: current.note,
                    updatedAtEpochMillis = updated,
                )
            queries.updateContent(next.kind.storedName, next.color.storedName, next.style.storedName, next.note, updated, id)
            Outcome.Success(next)
        }

    override suspend fun remove(id: String): Outcome<Boolean> =
        write {
            val existed = queries.idExists(id).executeAsOne() > 0
            if (existed) queries.deleteById(id)
            Outcome.Success(existed)
        }

    override suspend fun removeTitle(series: SeriesRef): Outcome<Int> =
        write {
            val count = queries.countForTitle(series.sourceId, series.mangaId).executeAsOne().toInt()
            queries.deleteForTitle(series.sourceId, series.mangaId)
            Outcome.Success(count)
        }

    override suspend fun titlesWithMarks(): List<SeriesRef> =
        withContext(dispatchers.io) {
            try {
                queries.selectTitlesWithMarks().executeAsList().map { SeriesRef(it.sourceId, it.mangaId) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (
                @Suppress("TooGenericExceptionCaught") failure: Exception,
            ) {
                emptyList()
            }
        }

    private suspend fun <T> write(block: () -> Outcome<T>): Outcome<T> =
        withContext(dispatchers.io) {
            try {
                database.transactionWithResult { block() }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (
                @Suppress("TooGenericExceptionCaught") failure: Exception,
            ) {
                Outcome.Failure(AppError.Storage(STORAGE_FAILURE))
            }
        }

    private fun newId(now: Long): String {
        var id: String
        do {
            id = "${now.toString(BASE)}-${random.nextLong(0, ID_RANGE).toString(BASE)}"
        } while (queries.idExists(id).executeAsOne() > 0)
        return id
    }

    private fun NovelMarkEntity.toMark(): NovelMark =
        NovelMark(
            id = id,
            chapterId = chapterId,
            kind = storedEnum(kind, MarkKind.Highlight),
            quote = quote,
            prefix = prefix,
            occurrence = occurrence.toInt().coerceAtLeast(0),
            paragraph = paragraph.toInt().coerceAtLeast(0),
            progress = progress.coerceIn(0.0, 1.0),
            color = storedEnum(color, MarkColor.Yellow),
            style = storedEnum(style, MarkStyle.Highlighter),
            note = note,
            createdAtEpochMillis = createdAtEpochMillis,
            updatedAtEpochMillis = updatedAtEpochMillis,
        )

    private companion object {
        const val BASE = 36
        const val ID_RANGE = 1L shl 32
        const val STORAGE_FAILURE = "Your notes could not be saved. Try again."
    }
}
