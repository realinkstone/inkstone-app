package moe.boundless.core.database

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import moe.boundless.core.database.sql.BoundlessDatabase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Migration 17 gives a saved title the tracker's word on its publication and when it was said, on a new install and an upgrade. */
class TrackerStatusColumnsTest {
    private fun SqlDriver.save(mangaId: String) =
        run(
            "INSERT INTO libraryEntryEntity (sourceId, mangaId, sourceLabel, title, titleKey, status, addedAtEpochMillis, " +
                "updatedAtEpochMillis) VALUES ('ext', ?, 'Ext', 'T', 't', 'Ongoing', 1, 1)",
            mangaId,
        )

    @Test
    fun `a saved title has no tracker word until one is written`() {
        val driver = createInMemoryDriver()
        driver.save("m1")

        val row = BoundlessDatabase(driver).libraryEntryEntityQueries.selectByKey("ext", "m1").executeAsOne()

        assertNull(row.trackerStatus)
        assertNull(row.trackerStatusAtEpochMillis)
    }

    @Test
    fun `the tracker word and its time go on the saved title and nowhere else`() {
        val driver = createInMemoryDriver()
        driver.save("m1")
        val database = BoundlessDatabase(driver)

        database.libraryEntryEntityQueries.setTrackerStatus("Hiatus", 42L, "ext", "m1")
        database.libraryEntryEntityQueries.setTrackerStatus("Hiatus", 42L, "ext", "missing")

        val row = database.libraryEntryEntityQueries.selectByKey("ext", "m1").executeAsOne()
        assertEquals("Hiatus", row.trackerStatus)
        assertEquals(42L, row.trackerStatusAtEpochMillis)
        assertEquals(listOf("1"), driver.column("SELECT COUNT(*) FROM libraryEntryEntity"))
    }

    @Test
    fun `an upgrade keeps a saved title and reads no tracker word`() {
        val old = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        BoundlessDatabase.Schema.migrate(old, 1, 17)
        old.save("old")

        BoundlessDatabase.Schema.migrate(old, 17, BoundlessDatabase.Schema.version)

        val row = BoundlessDatabase(old).libraryEntryEntityQueries.selectByKey("ext", "old").executeAsOne()
        assertEquals("Ongoing", row.status)
        assertNull(row.trackerStatus)
        assertNull(row.trackerStatusAtEpochMillis)
    }

    @Test
    fun `an upgrade ends with exactly the schema of a new install`() {
        val old = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        BoundlessDatabase.Schema.migrate(old, 1, 17)
        BoundlessDatabase.Schema.migrate(old, 17, BoundlessDatabase.Schema.version)

        val upgraded = old.column("SELECT name FROM pragma_table_info('libraryEntryEntity') ORDER BY cid")
        val fresh = createInMemoryDriver().column("SELECT name FROM pragma_table_info('libraryEntryEntity') ORDER BY cid")

        assertEquals(fresh, upgraded)
        assertEquals(listOf("trackerStatus", "trackerStatusAtEpochMillis"), upgraded.takeLast(2))
    }
}
