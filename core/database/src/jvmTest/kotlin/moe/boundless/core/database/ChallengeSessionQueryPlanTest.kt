package moe.boundless.core.database

import moe.boundless.core.database.sql.BoundlessDatabase
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * ADR 0008: a query that filters has an index for it. Every request to a site reads its session by origin, so the lookup
 * must search the primary key and never scan the table. The test runs the query SQLDelight generated from the `.sq` file
 * and explains the SQL it really sent, so a change to the query or the schema cannot lose the index quietly.
 */
class ChallengeSessionQueryPlanTest {
    private val driver = RecordingSqlDriver(createInMemoryDriver())
    private val sessions = BoundlessDatabase(driver).challengeSessionEntityQueries

    @Test
    fun `finding the session of one origin searches the primary key`() {
        sessions.selectByOrigin("https://a.example").executeAsOneOrNull()

        val plan = driver.planOfLastQuery()

        assertTrue("SEARCH" in plan && "USING INDEX" in plan, plan)
        assertTrue("SCAN" !in plan, plan)
    }

    @Test
    fun `finding the session of one origin never sorts`() {
        sessions.selectByOrigin("https://a.example").executeAsOneOrNull()

        assertTrue("TEMP B-TREE" !in driver.planOfLastQuery())
    }

    @Test
    fun `the lookup that went to the driver is the one for an origin`() {
        sessions.selectByOrigin("https://a.example").executeAsOneOrNull()

        val sent = driver.queries.last().sql
        assertTrue("challengeSessionEntity" in sent && "origin" in sent, sent)
    }
}
