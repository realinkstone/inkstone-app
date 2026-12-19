package moe.boundless.data.library.backup.library

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement
import moe.boundless.core.database.createInMemoryDriver
import moe.boundless.core.database.sql.BoundlessDatabase
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * ADR 0008: every query of the backup has an index. Each is run through the generated code and the statement SQLDelight really
 * sent is explained, so editing the `.sq` file cannot leave a copied string green. The pages and the key probes use the primary
 * key of the titles; the shelves of a page use the index of the memberships by title.
 */
class LibraryBackupQueryPlanTest {
    private val sqlite = createInMemoryDriver()
    private val recording = RecordingDriver(sqlite)
    private val database = BoundlessDatabase(recording)
    private val queries = database.libraryBackupQueries

    @AfterTest
    fun close() = sqlite.close()

    private fun planOfLast(): String = recording.planOfLast()

    private fun assertPrimaryKey(plan: String) {
        assertTrue("sqlite_autoindex_libraryEntryEntity_1" in plan || "PRIMARY KEY" in plan, plan)
        assertTrue("TEMP B-TREE" !in plan, plan)
    }

    @Test
    fun `the first page walks the primary key and sorts nothing`() {
        queries.firstTitlePage(500L).executeAsList()

        assertPrimaryKey(planOfLast())
    }

    @Test
    fun `a later page is a range of the primary key and sorts nothing`() {
        queries.titlePageAfter(afterSourceId = "s", afterMangaId = "m", limit = 500L).executeAsList()

        val plan = planOfLast()
        assertPrimaryKey(plan)
        assertTrue("SEARCH" in plan && "SCAN" !in plan, plan)
    }

    @Test
    fun `the shelves of the first page are a range of the title index`() {
        queries.firstPageShelves(lastSourceId = "s", lastMangaId = "m").executeAsList()

        val plan = planOfLast()
        assertTrue("libraryMembershipByTitle" in plan, plan)
        assertTrue("SEARCH" in plan && "SCAN" !in plan, plan)
    }

    @Test
    fun `the shelves of a later page are a range of the title index`() {
        queries.pageShelvesAfter(afterSourceId = "a", lastSourceId = "s", afterMangaId = "x", lastMangaId = "m").executeAsList()

        val plan = planOfLast()
        assertTrue("libraryMembershipByTitle" in plan, plan)
        assertTrue("SEARCH" in plan && "SCAN" !in plan, plan)
    }

    @Test
    fun `the placed members come out of the position index in order`() {
        queries.selectPlacedMembers().executeAsList()

        val plan = planOfLast()
        assertTrue("libraryMembershipByPosition" in plan, plan)
        assertTrue("TEMP B-TREE" !in plan, plan)
    }

    @Test
    fun `the membership probe is a key lookup`() {
        queries.isMember("c", "s", "m").executeAsOne()

        val plan = planOfLast()
        assertTrue("SEARCH" in plan && "SCAN" !in plan, plan)
    }

    @Test
    fun `the medium fill of a title is a key lookup`() {
        queries.fillTitleMedium("novel", "s", "m")

        assertPrimaryKey(planOfLast())
        assertTrue("SCAN" !in planOfLast(), planOfLast())
    }

    @Test
    fun `the medium fill of a source is a range of an index`() {
        queries.fillSourceMedium("novel", "s")

        val plan = planOfLast()
        assertTrue("SEARCH" in plan && "SCAN" !in plan, plan)
    }
}

/** A driver that remembers the statements that ran through it, so a test can explain exactly the one that was sent. */
private class RecordingDriver(
    private val delegate: SqlDriver,
) : SqlDriver by delegate {
    private class Recorded(
        val sql: String,
        val parameters: Int,
        val binders: (SqlPreparedStatement.() -> Unit)?,
    )

    private val statements = mutableListOf<Recorded>()

    override fun <R> executeQuery(
        identifier: Int?,
        sql: String,
        mapper: (SqlCursor) -> QueryResult<R>,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<R> {
        statements += Recorded(sql, parameters, binders)
        return delegate.executeQuery(identifier, sql, mapper, parameters, binders)
    }

    override fun execute(
        identifier: Int?,
        sql: String,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<Long> {
        statements += Recorded(sql, parameters, binders)
        return delegate.execute(identifier, sql, parameters, binders)
    }

    /** `EXPLAIN QUERY PLAN` of the most recent statement, one line per step, bound as the generated code bound it. */
    fun planOfLast(): String {
        val last = statements.last()
        val steps = mutableListOf<String>()
        delegate.executeQuery(
            null,
            "EXPLAIN QUERY PLAN ${last.sql}",
            { cursor ->
                while (cursor.next().value) steps += cursor.getString(3).orEmpty()
                QueryResult.Unit
            },
            last.parameters,
            last.binders,
        )
        return steps.joinToString("\n")
    }
}
