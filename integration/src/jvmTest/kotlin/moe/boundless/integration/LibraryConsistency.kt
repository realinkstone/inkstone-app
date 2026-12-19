package moe.boundless.integration

import app.cash.sqldelight.db.SqlDriver

/**
 * How many saved titles have a maintained column that differs from its recomputation from the read marks and the history rows
 * (design section 7.1): the read count, the unread count, the last read time and the progress. Zero means every count a list
 * reads is true. It recomputes in SQL, by its own text, so it does not share code with the writers it checks.
 *
 * The open chapter adds its share to the progress only while it is not read, and it is the chapter of the newest history row.
 */
internal fun SqlDriver.inconsistentTitles(): Long =
    scalar(
        """
        SELECT COUNT(*) FROM libraryEntryEntity e WHERE
            e.readCount != (SELECT COUNT(*) FROM readChapterEntity r WHERE r.sourceId = e.sourceId AND r.mangaId = e.mangaId)
            OR e.unreadCount != CASE WHEN e.knownChapterCount < 0 THEN 0 ELSE MAX(0, e.knownChapterCount - e.readCount) END
            OR e.lastReadAtEpochMillis != COALESCE(
                (SELECT MAX(h.timestampEpochMillis) FROM readingHistoryEntity h WHERE h.sourceId = e.sourceId AND h.mangaId = e.mangaId), 0)
            OR COALESCE(e.progressPermille, -1) != CASE WHEN e.knownChapterCount <= 0 THEN -1 ELSE CAST(
                MIN(1.0, MAX(0.0, (e.readCount + COALESCE(
                    (SELECT CASE WHEN EXISTS (
                            SELECT 1 FROM readChapterEntity r2
                            WHERE r2.sourceId = h.sourceId AND r2.mangaId = h.mangaId AND r2.chapterId = h.chapterId)
                        THEN 0.0 ELSE h.progressFraction END
                     FROM readingHistoryEntity h WHERE h.sourceId = e.sourceId AND h.mangaId = e.mangaId
                     ORDER BY h.timestampEpochMillis DESC LIMIT 1), 0.0)) / e.knownChapterCount)) * 1000 AS INTEGER) END
        """.trimIndent(),
    )
