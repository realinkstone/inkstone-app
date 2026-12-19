package moe.boundless.data.library.history

import migrations.ReadingHistoryEntity
import moe.boundless.core.database.sql.ReadingHistoryEntityQueries
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.ReadingAnchor
import moe.boundless.core.model.library.StoredNames

/** The most rows the table keeps. The oldest beyond it move their reading time into the bank (the Flutter `maxEntries`). */
internal const val MAX_HISTORY_ROWS: Long = 3000L

internal fun ReadingHistoryEntity.series(): SeriesRef = SeriesRef(sourceId, mangaId)

/** A stored row as the domain reads it. A rating text this build does not know reads as none. */
internal fun ReadingHistoryEntity.toRecord(): HistoryRecord =
    HistoryRecord(
        series = series(),
        chapterId = chapterId,
        sourceLabel = sourceLabel,
        title = title,
        chapterLabel = subtitle,
        chapterIndex = chapterIndex.toInt(),
        chapterNumber = chapterNumber,
        progressFraction = progressFraction,
        timeReadMs = timeReadMs,
        isNovel = isNovel != 0L,
        timestampEpochMillis = timestampEpochMillis,
        updatedAtEpochMillis = updatedAtEpochMillis,
        coverUrl = coverUrl,
        contentRating = StoredNames.ratingOf(contentRating),
    )

/** The row Continue resumes from, with the place the reader stopped as it was saved. */
internal fun ReadingHistoryEntity.toAnchor(): ReadingAnchor =
    ReadingAnchor(
        chapterId = chapterId,
        chapterNumber = chapterNumber,
        chapterLabel = subtitle,
        chapterIndex = chapterIndex.toInt(),
        progressFraction = progressFraction,
        timestampEpochMillis = timestampEpochMillis,
    )

/** Writes [record] as one row, replacing the row of the same chapter. The rating goes through [StoredNames] like every writer. */
internal fun ReadingHistoryEntityQueries.insertRecord(record: HistoryRecord) {
    insertEntry(
        sourceId = record.series.sourceId,
        mangaId = record.series.mangaId,
        chapterId = record.chapterId,
        sourceLabel = record.sourceLabel,
        title = record.title,
        subtitle = record.chapterLabel,
        chapterIndex = record.chapterIndex.toLong(),
        chapterNumber = record.chapterNumber,
        progressFraction = record.progressFraction.toStoredFraction(),
        timeReadMs = record.timeReadMs,
        isNovel = if (record.isNovel) 1L else 0L,
        timestampEpochMillis = record.timestampEpochMillis,
        updatedAtEpochMillis = record.updatedAtEpochMillis,
        coverUrl = record.coverUrl,
        contentRating = StoredNames.of(record.contentRating),
    )
}

/** A reader can overshoot by a rounding error and a broken one can send NaN, and the column is never null. */
private fun Double.toStoredFraction(): Double = if (isNaN()) 0.0 else coerceIn(0.0, 1.0)
