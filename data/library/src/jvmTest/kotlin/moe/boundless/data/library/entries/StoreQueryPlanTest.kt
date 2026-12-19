package moe.boundless.data.library.entries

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
 * ADR 0008: a query that filters or sorts has an index. The queries this task added are run through the generated code and the
 * statement SQLDelight really sent is explained, so editing a `.sq` file cannot leave a copied string green.
 */
class StoreQueryPlanTest {
    private val sqlite = createInMemoryDriver()
    private val recording = RecordingDriver(sqlite)
    private val database = BoundlessDatabase(recording)

    @AfterTest
    fun close() = sqlite.close()

    private fun planOfLast(): String = recording.planOfLastQuery()

    private fun assertKeyLookup(plan: String) {
        assertTrue(("SEARCH" in plan && "USING INDEX" in plan) || "PRIMARY KEY" in plan, plan)
        assertTrue("SCAN" !in plan, plan)
    }

    @Test
    fun `the update candidates walk the checked index and probe the estimate by its key`() {
        database.libraryEntryEntityQueries.selectUpdateCandidates().executeAsList()

        val plan = planOfLast()
        assertTrue("libraryByChecked" in plan, plan)
        assertTrue("TEMP B-TREE" !in plan, plan)
        assertTrue("SCAN r" !in plan && "SEARCH r" in plan, plan)
    }

    @Test
    fun `all memberships are read in one pass that sorts nothing`() {
        database.libraryEntryCategoryEntityQueries.selectAllMemberships().executeAsList()

        val plan = planOfLast()
        assertTrue("TEMP B-TREE" !in plan, plan)
    }

    @Test
    fun `the members of a shelf are a range of the primary key`() {
        database.libraryEntryCategoryEntityQueries.selectMembersOf("c").executeAsList()

        val plan = planOfLast()
        assertTrue("SEARCH" in plan, plan)
        assertTrue("SCAN" !in plan, plan)
    }

    @Test
    fun `the pin flag and the observation state of a title are key lookups`() {
        database.libraryEntryEntityQueries.selectPinned("s", "m").executeAsOneOrNull()
        assertKeyLookup(planOfLast())

        database.libraryEntryEntityQueries.selectObservationState("s", "m").executeAsOneOrNull()
        assertKeyLookup(planOfLast())
    }

    @Test
    fun `the name check of a shelf uses the unique name index`() {
        database.libraryCategoryEntityQueries.selectByNameKey("action").executeAsOneOrNull()

        assertTrue("libraryCategoryByName" in planOfLast(), planOfLast())
    }
}

/** A driver that remembers the queries that ran through it, so a test can explain exactly the statement that was sent. */
private class RecordingDriver(
    private val delegate: SqlDriver,
) : SqlDriver by delegate {
    private class Recorded(
        val sql: String,
        val parameters: Int,
        val binders: (SqlPreparedStatement.() -> Unit)?,
    )

    private val queries = mutableListOf<Recorded>()

    override fun <R> executeQuery(
        identifier: Int?,
        sql: String,
        mapper: (SqlCursor) -> QueryResult<R>,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<R> {
        queries += Recorded(sql, parameters, binders)
        return delegate.executeQuery(identifier, sql, mapper, parameters, binders)
    }

    /** `EXPLAIN QUERY PLAN` of the most recent query, one line per step, bound as the generated code bound it. */
    fun planOfLastQuery(): String {
        val last = queries.last()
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
