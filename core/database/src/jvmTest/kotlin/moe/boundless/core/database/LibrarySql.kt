package moe.boundless.core.database

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement

/** Raw SQL helpers of the library tests: the page shapes of design section 7 are text, so the tests run them as text. */
internal fun SqlDriver.run(
    sql: String,
    vararg args: Any?,
) {
    execute(null, sql, args.size) { bind(args) }
}

/** `EXPLAIN QUERY PLAN` of [sql] with [args] bound, one line per step. */
internal fun SqlDriver.plan(
    sql: String,
    vararg args: Any?,
): String {
    val steps = mutableListOf<String>()
    executeQuery(
        null,
        "EXPLAIN QUERY PLAN $sql",
        { cursor ->
            while (cursor.next().value) steps += cursor.getString(3).orEmpty()
            QueryResult.Unit
        },
        args.size,
    ) { bind(args) }
    return steps.joinToString("\n")
}

/** The first column of every row of [sql] as text, in the order the database returned them. */
internal fun SqlDriver.column(
    sql: String,
    vararg args: Any?,
): List<String> {
    val out = mutableListOf<String>()
    executeQuery(
        null,
        sql,
        { cursor ->
            while (cursor.next().value) out += cursor.getString(0).orEmpty()
            QueryResult.Unit
        },
        args.size,
    ) { bind(args) }
    return out
}

private fun SqlPreparedStatement.bind(args: Array<out Any?>) {
    args.forEachIndexed { index, value ->
        when (value) {
            null -> bindString(index, null)
            is String -> bindString(index, value)
            is Int -> bindLong(index, value.toLong())
            is Long -> bindLong(index, value)
            is Double -> bindDouble(index, value)
            else -> error("cannot bind ${value::class}")
        }
    }
}

/**
 * Saves [count] titles with scrambled sort keys, so no index order equals the insert order. A tenth are novels and a tenth
 * publish both, a thousandth are cancelled (a rare status for a selective filter) and the others cycle through three statuses,
 * a quarter with none. Very few have nothing read (a selective Unread chip) and few have read it all (Completed).
 */
internal fun SqlDriver.seedTitles(
    count: Int,
    sources: Int = 8,
) {
    run(
        """
        WITH RECURSIVE n(i) AS (SELECT 0 UNION ALL SELECT i + 1 FROM n WHERE i < ${count - 1})
        INSERT INTO libraryEntryEntity (
            sourceId, mangaId, sourceLabel, title, titleKey, addedAtEpochMillis, updatedAtEpochMillis, knownChapterCount,
            newChapterCount, unreadCount, readCount, lastReadAtEpochMillis, latestChapterAtEpochMillis, trackerScore, pinned,
            status, medium
        )
        SELECT 'src' || (i % $sources), 'm' || i, 'Source ' || (i % $sources), 'Title ' || printf('%05d', (i * 7919) % $count),
               'title ' || printf('%05d', (i * 7919) % $count), (i * 104729) % 1000003, 1, (i * 31) % 700,
               (i * 17) % 9, (i * 13) % 300, (i * 29) % 700, (i * 15485863) % 10007, (i * 32452843) % 20011, (i % 100) / 10.0,
               CASE WHEN i % 500 = 0 THEN 1 ELSE 0 END,
               CASE WHEN i % 1000 = 7 THEN 'Cancelled' WHEN i % 4 = 0 THEN 'Ongoing' WHEN i % 4 = 1 THEN 'Completed'
                    WHEN i % 4 = 2 THEN 'Hiatus' END,
               CASE WHEN i % 10 = 0 THEN 'novel' WHEN i % 10 = 1 THEN 'both' WHEN i % 10 < 9 THEN 'comics' END
        FROM n
        """.trimIndent(),
    )
}
