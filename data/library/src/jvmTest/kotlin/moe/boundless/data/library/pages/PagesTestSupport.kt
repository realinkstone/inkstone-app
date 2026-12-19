package moe.boundless.data.library.pages

import app.cash.sqldelight.Query
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import moe.boundless.core.common.Outcome
import moe.boundless.core.database.createInMemoryDriver
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.library.LibraryCursor
import moe.boundless.core.model.library.LibraryPage
import moe.boundless.core.model.library.LibraryQuery
import moe.boundless.core.model.library.LibraryRow
import moe.boundless.core.model.library.LibraryVisibility
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.library.testDispatchers
import moe.boundless.data.testing.FakeTitleMarks
import kotlin.test.assertIs

/** One statement the driver was asked to run, as the generated or hand built code sent it. */
internal class RecordedStatement(
    val identifier: Int?,
    val sql: String,
    val parameters: Int,
    val binders: (SqlPreparedStatement.() -> Unit)?,
)

/**
 * Wraps a driver and remembers every query. A plan test explains the statement the pages really sent, with the values they
 * really bound, so editing the builder cannot leave a copied string green. [planOverride] answers `EXPLAIN QUERY PLAN` with a
 * given text, which is how a test shows the keyset probe a plan that sorts.
 */
internal class RecordingDriver(
    private val delegate: SqlDriver,
) : SqlDriver by delegate {
    val statements = mutableListOf<RecordedStatement>()
    var planOverride: String? = null

    /** How many listeners are registered through this driver now, to show that a collector lets go. */
    var activeListeners: Int = 0
        private set

    override fun addListener(
        vararg queryKeys: String,
        listener: Query.Listener,
    ) {
        activeListeners += 1
        delegate.addListener(*queryKeys, listener = listener)
    }

    override fun removeListener(
        vararg queryKeys: String,
        listener: Query.Listener,
    ) {
        activeListeners -= 1
        delegate.removeListener(*queryKeys, listener = listener)
    }

    override fun <R> executeQuery(
        identifier: Int?,
        sql: String,
        mapper: (SqlCursor) -> QueryResult<R>,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<R> {
        statements += RecordedStatement(identifier, sql, parameters, binders)
        val override = planOverride
        if (override != null && sql.startsWith(EXPLAIN)) return mapper(OnePlanRow(override))
        return delegate.executeQuery(identifier, sql, mapper, parameters, binders)
    }

    /** `EXPLAIN QUERY PLAN` of [statement], one line per step. */
    fun plan(statement: RecordedStatement): String {
        val steps = mutableListOf<String>()
        delegate.executeQuery(
            null,
            "$EXPLAIN ${statement.sql}",
            { cursor ->
                while (cursor.next().value) steps += cursor.getString(PLAN_DETAIL).orEmpty()
                QueryResult.Unit
            },
            statement.parameters,
            statement.binders,
        )
        return steps.joinToString("\n")
    }

    /** `EXPLAIN QUERY PLAN` of a built [statement] with its values bound. */
    fun plan(statement: PageStatement): String =
        plan(RecordedStatement(null, statement.sql, statement.binds.size, bindAll(statement.binds)))

    /** The statements that read the page tables, leaving out the plan probes. */
    fun pageStatements(): List<RecordedStatement> = statements.filter { !it.sql.startsWith(EXPLAIN) }

    private class OnePlanRow(
        private val detail: String,
    ) : SqlCursor {
        private var served = false

        override fun next(): QueryResult<Boolean> {
            val has = !served
            served = true
            return QueryResult.Value(has)
        }

        override fun getString(index: Int): String? = detail.takeIf { index == PLAN_DETAIL }

        override fun getLong(index: Int): Long? = null

        override fun getBytes(index: Int): ByteArray? = null

        override fun getDouble(index: Int): Double? = null

        override fun getBoolean(index: Int): Boolean? = null
    }

    private companion object {
        const val EXPLAIN = "EXPLAIN QUERY PLAN"
        const val PLAN_DETAIL = 3
    }
}

/** The pages over a real in-memory database with the production schema, a recording driver and an error log a test can read. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class PagesEnv(
    dispatcher: CoroutineDispatcher,
    probeDriver: ((SqlDriver) -> SqlDriver)? = null,
) {
    val sqlite: SqlDriver = createInMemoryDriver()
    val driver = RecordingDriver(sqlite)
    val database = BoundlessDatabase(driver)
    val log = InMemoryErrorLog()
    val marks = FakeTitleMarks()
    val dispatchers = testDispatchers(dispatcher)
    val ids = StatementIds()
    val pages =
        SqlLibraryPages(
            driver = driver,
            database = database,
            dispatchers = dispatchers,
            errorLog = log,
            titleMarks = marks,
            probe = KeysetProbe(probeDriver?.invoke(sqlite) ?: driver),
            ids = ids,
        )

    fun close() = sqlite.close()
}

/** Runs [block] against a fresh [PagesEnv] on the scheduler of this test and closes the database after it. */
@OptIn(ExperimentalCoroutinesApi::class)
internal suspend fun TestScope.withPages(
    probeDriver: ((SqlDriver) -> SqlDriver)? = null,
    block: suspend PagesEnv.() -> Unit,
) {
    val env = PagesEnv(UnconfinedTestDispatcher(testScheduler), probeDriver)
    try {
        env.block()
    } finally {
        env.close()
    }
}

/** The value of a success. */
internal fun <T> Outcome<T>.ok(): T = assertIs<Outcome.Success<T>>(this).value

/** Every page of [query] by calls of [size] rows, in order, until the cursor ends. */
internal suspend fun PagesEnv.allPages(
    query: LibraryQuery,
    size: Int,
    visibility: LibraryVisibility = LibraryVisibility.All,
): List<LibraryPage> {
    val pages = mutableListOf<LibraryPage>()
    var cursor: LibraryCursor? = null
    do {
        val page = this.pages.page(query, cursor, size, visibility).ok()
        pages += page
        check(page.next == null || page.next != cursor) { "the cursor did not move past $cursor" }
        cursor = page.next
        check(pages.size < MAX_PAGES) { "paging did not end" }
    } while (cursor != null)
    return pages
}

private const val MAX_PAGES: Int = 20_000

/** The keys of every row of [pages], in order. */
internal fun List<LibraryPage>.keys(): List<String> = flatMap { page -> page.rows.map(LibraryRow::key) }

/**
 * Saves [count] titles with scrambled sort keys, so no index order equals the insert order, straight with SQL. A tenth are
 * novels and a tenth publish both, a thousandth are cancelled (a rare status) and the rest cycle through three statuses, a
 * quarter with none. Very few have nothing read (a selective Unread chip) and few have read it all (Completed). Every five
 * hundredth title is pinned and every one has a reading progress, so each ordering has something to order.
 */
internal fun SqlDriver.seedBulkTitles(
    count: Int,
    sources: Int = 8,
) {
    execute(
        null,
        """
        WITH RECURSIVE n(i) AS (SELECT 0 UNION ALL SELECT i + 1 FROM n WHERE i < ${count - 1})
        INSERT INTO libraryEntryEntity (
            sourceId, mangaId, sourceLabel, title, titleKey, addedAtEpochMillis, updatedAtEpochMillis, knownChapterCount,
            newChapterCount, unreadCount, readCount, lastReadAtEpochMillis, latestChapterAtEpochMillis, trackerScore, pinned,
            status, medium, progressPermille
        )
        SELECT 'src' || (i % $sources), 'm' || i, 'Source ' || (i % $sources), 'Title ' || printf('%05d', (i * 7919) % $count),
               'title ' || printf('%05d', (i * 7919) % $count), (i * 104729) % 1000003, 1, (i * 31) % 700,
               (i * 17) % 9, (i * 31) % 700 - (i * 13) % 300, (i * 13) % 300, (i * 15485863) % 10007, (i * 32452843) % 20011,
               (i % 100) / 10.0, CASE WHEN i % 500 = 0 THEN 1 ELSE 0 END,
               CASE WHEN i % 1000 = 7 THEN 'Cancelled' WHEN i % 4 = 0 THEN 'Ongoing' WHEN i % 4 = 1 THEN 'Completed'
                    WHEN i % 4 = 2 THEN 'Hiatus' END,
               CASE WHEN i % 10 = 0 THEN 'novel' WHEN i % 10 = 1 THEN 'both' WHEN i % 10 < 9 THEN 'comics' END,
               (i * 37) % 1001
        FROM n
        """.trimIndent(),
        0,
        null,
    )
}

/** Puts every fifth title of a [seedBulkTitles] library on one shelf. */
internal fun SqlDriver.seedBulkShelf(id: String) {
    execute(
        null,
        "INSERT INTO libraryCategoryEntity (id, name, nameKey, sortOrder, updatedAtEpochMillis) VALUES ('$id', '$id', '$id', 0, 1)",
        0,
        null,
    )
    execute(
        null,
        """
        INSERT INTO libraryEntryCategoryEntity (categoryId, sourceId, mangaId, position)
        SELECT '$id', sourceId, mangaId, CAST(substr(mangaId, 2) AS INTEGER) FROM libraryEntryEntity
        WHERE CAST(substr(mangaId, 2) AS INTEGER) % 5 = 0
        """.trimIndent(),
        0,
        null,
    )
}
