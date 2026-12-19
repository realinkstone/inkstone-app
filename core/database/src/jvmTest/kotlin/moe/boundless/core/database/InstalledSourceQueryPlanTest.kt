package moe.boundless.core.database

import moe.boundless.core.database.sql.BoundlessDatabase
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * ADR 0008: a query that sorts must have an index for it. Each test runs the query SQLDelight generated from the `.sq`
 * file and explains the SQL it really sent, so a change to the query or the schema cannot lose the index quietly.
 */
class InstalledSourceQueryPlanTest {
    private val driver = RecordingSqlDriver(createInMemoryDriver())
    private val sources = BoundlessDatabase(driver).installedSourceEntityQueries

    @Test
    fun `listing sources walks the list order index and never sorts`() {
        sources.selectAll().executeAsList()

        val plan = driver.planOfLastQuery()

        assertTrue("installedSourceListOrder" in plan, plan)
        assertTrue("TEMP B-TREE" !in plan, plan)
    }

    @Test
    fun `finding one source goes by its primary key`() {
        sources.selectById("a").executeAsOneOrNull()

        val plan = driver.planOfLastQuery()

        assertTrue("SEARCH" in plan, plan)
        assertTrue("SCAN" !in plan, plan)
    }

    @Test
    fun `reading a sources settings goes by the primary key and never sorts`() {
        val settings = BoundlessDatabase(driver).sourceSettingEntityQueries

        settings.selectForSource("a").executeAsList()

        val plan = driver.planOfLastQuery()
        assertTrue("SEARCH" in plan && "USING INDEX" in plan, plan)
        assertTrue("SCAN" !in plan, plan)
        assertTrue("TEMP B-TREE" !in plan, plan)
    }

    @Test
    fun `reading one setting goes by the primary key`() {
        val settings = BoundlessDatabase(driver).sourceSettingEntityQueries

        settings.selectOne("a", "k").executeAsOneOrNull()

        val plan = driver.planOfLastQuery()
        assertTrue("SEARCH" in plan && "USING INDEX" in plan, plan)
        assertTrue("SCAN" !in plan, plan)
    }

    @Test
    fun `reading a sources code goes by the primary key`() {
        val codes = BoundlessDatabase(driver).installedSourceCodeEntityQueries

        codes.selectCode("a").executeAsOneOrNull()

        val plan = driver.planOfLastQuery()
        assertTrue("SEARCH" in plan && "USING INDEX" in plan, plan)
        assertTrue("SCAN" !in plan, plan)
    }

    @Test
    fun `finding the next sort order reads the list order index and not the table`() {
        sources.nextSortOrder().executeAsOne()

        val plan = driver.planOfLastQuery()
        assertTrue("installedSourceListOrder" in plan, plan)
        assertTrue("COVERING INDEX" in plan, plan)
    }
}
