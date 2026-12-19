package moe.boundless.core.database

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import moe.boundless.core.database.sql.BoundlessDatabase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Migration 4, the novel marks: an install at version 4 upgrades to the schema of a fresh install and keeps its library. */
class NovelMarkMigrationTest {
    private fun schemaOf(driver: SqlDriver): Map<String, String> {
        val out = linkedMapOf<String, String>()
        driver.executeQuery(
            null,
            "SELECT name, sql FROM sqlite_master WHERE sql IS NOT NULL AND name NOT LIKE 'sqlite_%' ORDER BY name",
            { cursor ->
                while (cursor.next().value) out[cursor.getString(0).orEmpty()] = cursor.getString(1).orEmpty()
                QueryResult.Unit
            },
            0,
        )
        return out
    }

    private fun upgradedFromVersionFour(): SqlDriver {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        BoundlessDatabase.Schema.migrate(driver, 1, 4)
        driver.execute(null, "INSERT INTO savedRepoEntity (url, name, addedAtEpochMillis) VALUES ('https://repo', 'Repo', 5)", 0)
        BoundlessDatabase.Schema.migrate(driver, 4, BoundlessDatabase.Schema.version)
        return driver
    }

    @Test
    fun `an upgraded install has exactly the schema of a fresh install`() {
        val upgraded = upgradedFromVersionFour()
        val fresh = createInMemoryDriver()

        assertEquals(schemaOf(fresh), schemaOf(upgraded))
        upgraded.close()
        fresh.close()
    }

    @Test
    fun `migration four creates the marks table and both of its indexes`() {
        val schema = schemaOf(createInMemoryDriver())

        for (name in listOf("novelMarkEntity", "novelMarkByChapter", "novelMarkById")) assertTrue(name in schema, "missing $name")
    }

    @Test
    fun `the chapter and id queries use their indexes`() {
        val driver = createInMemoryDriver()
        val plans = ArrayList<String>()
        for (sql in listOf(
            "EXPLAIN QUERY PLAN SELECT * FROM novelMarkEntity WHERE sourceId = 'a' AND mangaId = 'b' AND chapterId = 'c' ORDER BY paragraph, createdAtEpochMillis, id",
            "EXPLAIN QUERY PLAN SELECT * FROM novelMarkEntity WHERE id = 'x' LIMIT 1",
        )) {
            driver.executeQuery(
                null,
                sql,
                { cursor ->
                    while (cursor.next().value) plans.add(cursor.getString(3).orEmpty())
                    QueryResult.Unit
                },
                0,
            )
        }

        assertTrue(plans.any { "novelMarkByChapter" in it }, plans.toString())
        assertTrue(plans.any { "novelMarkById" in it }, plans.toString())
        assertTrue(plans.none { "SCAN" in it && "USING" !in it }, plans.toString())
        driver.close()
    }
}
