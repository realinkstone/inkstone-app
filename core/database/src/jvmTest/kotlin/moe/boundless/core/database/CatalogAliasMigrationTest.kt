package moe.boundless.core.database

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import moe.boundless.core.database.sql.BoundlessDatabase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Migration 20 adds the alternate titles and what was asked, on a new install and an upgrade. */
class CatalogAliasMigrationTest {
    @Test
    fun `an upgrade keeps the titles and adds empty alias tables`() {
        val old = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        BoundlessDatabase.Schema.migrate(old, 1, 20)
        old.run(
            "INSERT INTO catalogTitleEntity (sourceId, mangaId, title, tagsJson, groupKey, sortKey, seenAtEpochMillis) " +
                "VALUES ('ext', 'm1', 'T', '[]', 'k', 't', 1)",
        )

        BoundlessDatabase.Schema.migrate(old, 20, BoundlessDatabase.Schema.version)

        assertEquals(listOf("1"), old.column("SELECT COUNT(*) FROM catalogTitleEntity"))
        assertEquals(listOf("0"), old.column("SELECT COUNT(*) FROM catalogAliasEntity"))
        assertEquals(listOf("0"), old.column("SELECT COUNT(*) FROM catalogAskedEntity"))
    }

    @Test
    fun `a new install has both tables`() {
        val names = createInMemoryDriver().column("SELECT name FROM sqlite_master")

        for (name in listOf("catalogAliasEntity", "catalogAskedEntity")) assertTrue(name in names, "missing $name")
    }

    @Test
    fun `an alias is one per name and kind and the first one stays`() {
        val queries = BoundlessDatabase(createInMemoryDriver()).catalogAliasEntityQueries

        queries.insertAlias("omniscientreader", 0, "omniscientreadersviewpoint", "AniList:1", 5)
        queries.insertAlias("omniscientreader", 0, "somethingelse", "AniList:2", 6)
        queries.insertAlias("omniscientreader", 1, "novelname", "AniList:3", 7)

        assertEquals("omniscientreadersviewpoint", queries.aliasOf("omniscientreader", 0).executeAsOne().canonical)
        assertEquals("novelname", queries.aliasOf("omniscientreader", 1).executeAsOne().canonical)
        assertEquals(2L, queries.aliasCount().executeAsOne())
    }

    @Test
    fun `renaming a key keeps everything after the first bar`() {
        val driver = createInMemoryDriver()
        val database = BoundlessDatabase(driver)
        for ((id, key) in listOf(
            "1" to "omniscientreader|1|||",
            "2" to "omniscientreader|1||colored|",
            "3" to "omniscientreaderx|1|||",
            "4" to "other|1|||",
        )) {
            driver.run(
                "INSERT INTO catalogTitleEntity (sourceId, mangaId, title, tagsJson, groupKey, sortKey, seenAtEpochMillis) " +
                    "VALUES ('s', '$id', 'T', '[]', '$key', 't', 1)",
            )
        }

        database.catalogTitleEntityQueries.regroup("omniscientreadersviewpoint", "omniscientreader", 0)

        assertEquals(
            listOf("omniscientreadersviewpoint|1|||", "omniscientreadersviewpoint|1||colored|", "omniscientreaderx|1|||", "other|1|||"),
            driver.column("SELECT groupKey FROM catalogTitleEntity ORDER BY mangaId"),
        )
    }
}
