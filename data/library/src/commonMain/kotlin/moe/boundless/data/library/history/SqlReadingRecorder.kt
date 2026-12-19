package moe.boundless.data.library.history

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.ReadingSession
import moe.boundless.core.model.library.shouldRecordHistory
import moe.boundless.data.library.IncognitoSession
import moe.boundless.data.library.ReadingRecorder
import moe.boundless.data.library.RecordResult
import moe.boundless.data.library.entries.StoreAccess
import kotlin.time.Clock

/**
 * [ReadingRecorder] over `readingHistoryEntity`: one row per chapter, the reading time of a replaced row carried forward, the
 * table trimmed to its cap into the bank, and the last read time and progress of a saved title kept in step, all in one
 * transaction (design sections 5.3 and 10).
 */
internal class SqlReadingRecorder(
    private val access: StoreAccess,
    private val table: HistoryTable,
    private val incognito: IncognitoSession,
    private val clock: Clock,
) : ReadingRecorder {
    override suspend fun record(session: ReadingSession): Outcome<RecordResult> {
        if (!shouldRecordHistory(incognito.active.value, session.sourceAlwaysIncognito)) return Outcome.Success(RecordResult.Incognito)
        val now = clock.now().toEpochMilliseconds()
        return access.outcome("recording a chapter in history") {
            val series = session.series
            // The write replaces the row, so the time it holds is read first: a rewrite used to reset it to zero in the Flutter app.
            val carried =
                table.rows
                    .selectOne(series.sourceId, series.mangaId, session.chapterId)
                    .executeAsOneOrNull()
                    ?.timeReadMs ?: 0L
            table.rows.insertRecord(session.toRecord(carried, now))
            table.moments.openHour(now / HOUR_MS)
            val trimmed = table.trim()
            table.refresh(trimmed + series)
            RecordResult.Recorded
        }
    }

    override suspend fun addReadingTime(
        chapter: ChapterRef,
        deltaMs: Long,
        sourceAlwaysIncognito: Boolean,
    ): Outcome<Long?> {
        if (deltaMs <= 0L || !shouldRecordHistory(incognito.active.value, sourceAlwaysIncognito)) return Outcome.Success(null)
        return access.outcome("adding reading time") {
            val series = chapter.series
            // A trimmed row is not revived: the time of a chapter that has aged out is dropped.
            val row = table.rows.selectOne(series.sourceId, series.mangaId, chapter.chapterId).executeAsOneOrNull() ?: return@outcome null
            table.rows.addReadingTime(deltaMs, series.sourceId, series.mangaId, chapter.chapterId)
            val hour = clock.now().toEpochMilliseconds() / HOUR_MS
            table.moments.openHour(hour)
            table.moments.addTime(deltaMs, hour)
            row.timeReadMs + deltaMs
        }
    }
}

private const val HOUR_MS = 3_600_000L

private fun ReadingSession.toRecord(
    timeReadMs: Long,
    now: Long,
): HistoryRecord =
    HistoryRecord(
        series = series,
        chapterId = chapterId,
        sourceLabel = sourceLabel,
        title = title,
        chapterLabel = chapterLabel,
        chapterIndex = chapterIndex,
        chapterNumber = chapterNumber,
        progressFraction = progressFraction,
        timeReadMs = timeReadMs,
        isNovel = isNovel,
        timestampEpochMillis = now,
        updatedAtEpochMillis = now,
        coverUrl = coverUrl,
        contentRating = contentRating,
    )
