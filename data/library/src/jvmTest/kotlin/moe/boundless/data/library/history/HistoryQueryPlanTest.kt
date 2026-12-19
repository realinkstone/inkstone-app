package moe.boundless.data.library.history

import moe.boundless.core.database.createInMemoryDriver
import moe.boundless.core.database.sql.BoundlessDatabase
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * ADR 0008: a query that filters or sorts has an index. The queries this task added or leans on for the cap are run through the
 * generated code and the statement SQLDelight really sent is explained, so editing a `.sq` file cannot leave a copied string green.
 */
class HistoryQueryPlanTest {
    private val sqlite = createInMemoryDriver()
    private val recording = RecordingDriver(sqlite)
    private val queries = BoundlessDatabase(recording).readingHistoryEntityQueries

    @AfterTest
    fun close() = sqlite.close()

    @Test
    fun `the rows read since a cutoff are a range of the recent index and sort nothing`() {
        queries.selectSince(5L).executeAsList()

        val plan = recording.planOfLastQuery()
        assertTrue("readingHistoryRecent" in plan, plan)
        assertTrue("SEARCH" in plan, plan)
        assertTrue("TEMP B-TREE" !in plan, plan)
    }

    @Test
    fun `the newest row is the first of the recent index`() {
        queries.selectNewest().executeAsOneOrNull()

        val plan = recording.planOfLastQuery()
        assertTrue("readingHistoryRecent" in plan, plan)
    }

    @Test
    fun `deleting since a cutoff is a range of the recent index`() {
        queries.deleteSince(5L)

        val plan = recording.planOfLastQuery()
        assertTrue("SEARCH" in plan, plan)
        assertTrue("SCAN" !in plan, plan)
    }

    @Test
    fun `the rows of titles that are not saved probe the library by its primary key once per row`() {
        queries.selectNotInLibrary().executeAsList()

        val plan = recording.planOfLastQuery()
        assertTrue("SEARCH e" in plan, plan)
        assertTrue("SCAN e" !in plan, plan)
        assertTrue("TEMP B-TREE" !in plan, plan)
    }

    @Test
    fun `deleting the rows of titles that are not saved probes the library by its primary key`() {
        queries.deleteNotInLibrary()

        val plan = recording.planOfLastQuery()
        assertTrue("SEARCH e" in plan, plan)
        assertTrue("SCAN e" !in plan, plan)
    }

    @Test
    fun `the rows beyond the cap walk the recent index and sort nothing`() {
        queries.selectOldestBeyond(3000L).executeAsList()

        val plan = recording.planOfLastQuery()
        assertTrue("readingHistoryRecent" in plan, plan)
        assertTrue("TEMP B-TREE" !in plan, plan)
    }
}
