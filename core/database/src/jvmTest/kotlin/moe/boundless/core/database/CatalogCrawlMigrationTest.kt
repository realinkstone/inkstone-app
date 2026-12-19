package moe.boundless.core.database

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import moe.boundless.core.database.sql.BoundlessDatabase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Migration 19 adds the crawl state, the tag table and the source index to the merged catalogue, on a new install and an upgrade. */
class CatalogCrawlMigrationTest {
    private fun JdbcSqliteDriver.title(mangaId: String) =
        run(
            "INSERT INTO catalogTitleEntity (sourceId, mangaId, title, tagsJson, groupKey, sortKey, seenAtEpochMillis) " +
                "VALUES ('ext', ?, 'T', '[\"Action\"]', 'k', 't', 1)",
            mangaId,
        )

    @Test
    fun `an upgrade keeps the titles and adds empty crawl and tag tables`() {
        val old = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        BoundlessDatabase.Schema.migrate(old, 1, 19)
        old.title("m1")

        BoundlessDatabase.Schema.migrate(old, 19, BoundlessDatabase.Schema.version)

        assertEquals(listOf("1"), old.column("SELECT COUNT(*) FROM catalogTitleEntity"))
        assertEquals(listOf("0"), old.column("SELECT COUNT(*) FROM catalogCrawlEntity"))
        assertEquals(listOf("0"), old.column("SELECT COUNT(*) FROM catalogTagEntity"))
    }

    @Test
    fun `a new install has the tables and the indexes of migration nineteen`() {
        val names = createInMemoryDriver().column("SELECT name FROM sqlite_master")

        for (name in listOf("catalogCrawlEntity", "catalogTagEntity", "catalogTagByTag", "catalogTitleSource")) {
            assertTrue(name in names, "missing $name")
        }
    }

    @Test
    fun `a crawl row is one per source and feed`() {
        val driver = createInMemoryDriver()
        val crawl = BoundlessDatabase(driver).catalogCrawlEntityQueries

        crawl.save("a", "all", "{\"p\":2}", 2, 0, 5, 6, 0, 0)
        crawl.save("a", "all", "{\"p\":3}", 3, 0, 5, 7, 0, 0)

        val row = crawl.all().executeAsList().single()
        assertEquals(3L, row.pages)
        assertEquals("{\"p\":3}", row.cursor)
    }
}
