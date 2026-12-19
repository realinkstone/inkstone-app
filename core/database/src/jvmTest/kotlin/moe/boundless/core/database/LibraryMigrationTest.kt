package moe.boundless.core.database

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import moe.boundless.core.database.sql.BoundlessDatabase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Migration 3 on an install that already has data. A device at version 3 holds the tables of migrations 1 and 2; the app
 * upgrades it with `Schema.migrate(3, 4)` and a new install runs `Schema.create`. Both must end with the same schema, and the
 * old rows must survive.
 */
class LibraryMigrationTest {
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

    private fun upgradedFromVersionThree(): SqlDriver {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        BoundlessDatabase.Schema.migrate(driver, 1, 3)
        driver.run("INSERT INTO savedRepoEntity (url, name, addedAtEpochMillis) VALUES ('https://repo', 'Repo', 5)")
        BoundlessDatabase.Schema.migrate(driver, 3, BoundlessDatabase.Schema.version)
        return driver
    }

    @Test
    fun `the schema version is the next after the newest migration`() {
        // Migration 4 (the novel marks) made it 5, migration 5 (the backup tables) 6, migration 6 (the removed titles) 7,
        // migration 7 (the release estimate columns) 8, migration 8 (the download queue) 9, migration 9 (the imported files) 10, migration 11 (the linked sources) 12 and
        // migration 12 (the merge ledger) 13 and migration 13 (the kept chapters) 14 and migration 14 (the kept titles) 15 and
        // migration 15 (the image agents) 16 and migration 16 (the download retries) 17 and migration 17 (the tracker status) 18 and
        // migration 18 (the merged catalogue) 19 and migration 19 (the catalogue crawl) 20 and migration 20 (the alternate titles) 21.
        assertEquals(22L, BoundlessDatabase.Schema.version)
    }

    @Test
    fun `an upgraded install has exactly the schema of a fresh install`() {
        val upgraded = upgradedFromVersionThree()
        val fresh = createInMemoryDriver()

        assertEquals(schemaOf(fresh), schemaOf(upgraded))
        upgraded.close()
        fresh.close()
    }

    @Test
    fun `an upgrade keeps the rows of the earlier migrations`() {
        val upgraded = upgradedFromVersionThree()

        assertEquals(listOf("https://repo"), upgraded.column("SELECT url FROM savedRepoEntity"))
        upgraded.close()
    }

    @Test
    fun `migration three creates the library tables and every index of the design`() {
        val schema = schemaOf(createInMemoryDriver())

        val tables =
            listOf(
                "libraryEntryEntity",
                "libraryCategoryEntity",
                "libraryEntryCategoryEntity",
                "readChapterEntity",
                "readingHistoryEntity",
                "historyBankEntity",
                "releaseEstimateEntity",
                "libraryUpdateStatusEntity",
            )
        val indexes =
            listOf(
                "libraryByTitle",
                "libraryByAdded",
                "libraryByLastRead",
                "libraryByUpdated",
                "libraryByUnread",
                "libraryByNew",
                "libraryByChapters",
                "libraryByScore",
                "libraryPinnedOnly",
                "libraryBySource",
                "libraryByChecked",
                "libraryCategoryByName",
                "libraryCategoryByOrder",
                "libraryMembershipByTitle",
                "libraryMembershipByPosition",
                "readingHistoryRecent",
                "readingHistoryBySeries",
            )
        for (name in tables + indexes) assertTrue(name in schema, "missing $name")
    }
}
