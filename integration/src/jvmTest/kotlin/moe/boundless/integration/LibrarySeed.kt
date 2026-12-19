package moe.boundless.integration

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import moe.boundless.core.model.ContentRating

/** What a seeded library looks like. Every title is saved, none is pinned and none sits on a shelf. */
internal data class LibrarySeed(
    /** How many titles. */
    val titles: Int,
    /** The titles go to sources `s0` to `s<sources - 1>` in turn. */
    val sources: Int = 10,
    /** The rating every title is stored with, or null for none. */
    val rating: ContentRating? = null,
    /** The first titles of each hundred that are read to the end, as many of every [READ_BLOCK] titles. 0 reads none. */
    val readToEndPerBlock: Int = 0,
    /** The chapters of a title read to the end, each a mark. */
    val chaptersWhenRead: Int = 500,
    /** Titles are spread over the title order by a prime stride, so the title sort differs from the order they were written in. */
    val scatterTitles: Boolean = true,
) {
    internal companion object {
        /** The size of the block the read to end titles are counted in: the first of every hundred. */
        const val READ_BLOCK: Int = 100
    }
}

/**
 * Writes [seed] into the library tables with set based SQL, the way `scripts/seed-library-db.sh` does, so ten thousand titles
 * and half a million marks cost seconds. The maintained columns are written already consistent with the marks, which
 * [LibrarySeedChecks] proves by recomputing them. The statuses spread as `Hiatus` for one title in fifty (the rare status),
 * `Completed` for one in seven and `Ongoing` for the rest, and one title in ten is a novel.
 */
internal fun SqlDriver.seedLibrary(seed: LibrarySeed) {
    val scatter = if (seed.scatterTitles) "(i * 7919) % ${seed.titles}" else "i"
    val rating =
        seed.rating
            ?.name
            ?.lowercase()
            ?.let { "'$it'" } ?: "NULL"
    val read = "(i % ${LibrarySeed.READ_BLOCK}) < ${seed.readToEndPerBlock}"
    val chapters = seed.chaptersWhenRead
    run(
        """
        WITH RECURSIVE n(i) AS (SELECT 0 UNION ALL SELECT i + 1 FROM n WHERE i < ${seed.titles - 1})
        INSERT INTO libraryEntryEntity (
            sourceId, mangaId, sourceLabel, title, titleKey, coverUrl, genresJson, contentRating, status, medium,
            knownChapterCount, newChapterCount, pinned, trackerScore, latestChapterAtEpochMillis, addedAtEpochMillis,
            updatedAtEpochMillis, readCount, unreadCount, lastReadAtEpochMillis, progressPermille, lastCheckedAtEpochMillis)
        SELECT
            's' || (i % ${seed.sources}), printf('m%05d', i), 'Source ' || (i % ${seed.sources}),
            printf('Title %05d', $scatter), lower(printf('Title %05d', $scatter)),
            'https://cdn.example/c/' || printf('m%05d', i) || '.jpg', '[]', $rating,
            CASE WHEN i % 50 = 0 THEN 'Hiatus' WHEN i % 7 = 0 THEN 'Completed' ELSE 'Ongoing' END,
            CASE WHEN i % 10 = 9 THEN 'novel' ELSE 'comics' END,
            CASE WHEN $read THEN $chapters ELSE 20 + (i % 180) END, 0, 0, -1, 1700000000000 + i * 1000,
            1600000000000 + i * 1000, 1600000000000 + i * 1000,
            CASE WHEN $read THEN $chapters ELSE 0 END,
            CASE WHEN $read THEN 0 ELSE 20 + (i % 180) END, 0, CASE WHEN $read THEN 1000 ELSE 0 END, 0
        FROM n
        """.trimIndent(),
    )
    if (seed.readToEndPerBlock > 0) {
        run(
            """
            WITH RECURSIVE k(k) AS (SELECT 1 UNION ALL SELECT k + 1 FROM k WHERE k < $chapters)
            INSERT INTO readChapterEntity (sourceId, mangaId, chapterId, readAtEpochMillis)
            SELECT e.sourceId, e.mangaId, printf('c%03d', k.k), 1650000000000 + k.k
            FROM libraryEntryEntity e, k
            WHERE e.readCount = $chapters
            """.trimIndent(),
        )
    }
}

private fun SqlDriver.run(sql: String) {
    execute(null, sql, 0, null)
}

/** The first column of the first row of [sql] as a number, for a test that counts rows in a table the contracts do not expose. */
internal fun SqlDriver.scalar(sql: String): Long =
    executeQuery(
        identifier = null,
        sql = sql,
        mapper = { cursor -> QueryResult.Value(if (cursor.next().value) cursor.getLong(0) ?: 0L else 0L) },
        parameters = 0,
        binders = null,
    ).value

/** Every row of [sql] as text, [columns] wide, for a comparison of two databases row by row. */
internal fun SqlDriver.rows(
    sql: String,
    columns: Int,
): List<List<String?>> =
    executeQuery(
        identifier = null,
        sql = sql,
        mapper = { cursor ->
            val out = ArrayList<List<String?>>()
            while (cursor.next().value) out += List(columns) { cursor.getString(it) }
            QueryResult.Value(out)
        },
        parameters = 0,
        binders = null,
    ).value
