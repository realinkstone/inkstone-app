package moe.boundless.core.database

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import moe.boundless.core.database.sql.BoundlessDatabase
import kotlin.test.Test
import kotlin.test.assertEquals

/** Migration 15 builds the table of the agents a source declared for its image hosts, on a new install and on an upgrade. */
class SourceImageAgentTableTest {
    private fun queriesOf(database: BoundlessDatabase) = database.sourceImageAgentEntityQueries

    @Test
    fun `a new install has the table and its queries behave`() {
        val queries = queriesOf(BoundlessDatabase(createInMemoryDriver()))

        queries.upsert("md", "https://uploads.example", "A/1.0")
        queries.upsert("md", "https://uploads.example", "B/1.0")
        queries.upsert("md", "https://other.example", "C/1.0")
        queries.upsert("keep", "https://uploads.example", "D/1.0")

        assertEquals(3, queries.selectAll().executeAsList().size)
        queries.deleteOne("md", "https://other.example")
        assertEquals(
            listOf("B/1.0", "D/1.0"),
            queries
                .selectAll()
                .executeAsList()
                .map { it.userAgent }
                .sorted(),
        )
        queries.deleteForSource("md")
        assertEquals(listOf("keep"), queries.selectAll().executeAsList().map { it.sourceId })
    }

    @Test
    fun `an upgrade from migration 14 creates the table`() {
        val old = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        BoundlessDatabase.Schema.migrate(old, 1, 15)
        BoundlessDatabase.Schema.migrate(old, 15, BoundlessDatabase.Schema.version)

        val queries = queriesOf(BoundlessDatabase(old))
        queries.upsert("md", "https://uploads.example", "Plain/1.0")

        assertEquals(1, queries.selectAll().executeAsList().size)
    }
}
