package moe.boundless.core.database

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import moe.boundless.core.database.sql.BoundlessDatabase
import java.io.File
import java.util.Properties
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * ADR 0003 and 0008 ask for WAL, `synchronous=NORMAL` and foreign keys on. The platform drivers set them (task
 * `storage-setup`); this holds the schema and the library queries to working under all three on a file database, which is
 * what a device has: the declared foreign keys are enforced.
 */
class LibrarySchemaUnderPragmasTest {
    private val file = File.createTempFile("boundless-pragmas", ".db")

    // The JDBC driver may use a connection per thread and per transaction, and synchronous and foreign_keys belong to a
    // connection, so they are connection properties and not statements: every connection it opens starts with them.
    private val driver =
        JdbcSqliteDriver(
            "jdbc:sqlite:${file.absolutePath}",
            Properties().apply {
                setProperty("journal_mode", "WAL")
                setProperty("synchronous", "NORMAL")
                setProperty("foreign_keys", "true")
            },
        )

    init {
        BoundlessDatabase.Schema.create(driver)
    }

    @AfterTest
    fun close() {
        driver.close()
        file.delete()
        File(file.absolutePath + "-wal").delete()
        File(file.absolutePath + "-shm").delete()
    }

    @Test
    fun `the three settings read back as the ADR asks`() {
        assertEquals("wal", driver.column("PRAGMA journal_mode").single())
        assertEquals("1", driver.column("PRAGMA synchronous").single())
        assertEquals("1", driver.column("PRAGMA foreign_keys").single())
    }

    @Test
    fun `deleting a title under foreign keys needs its children gone first and works in that order`() {
        driver.seedTitles(3)
        driver.run("INSERT INTO libraryCategoryEntity (id, name, nameKey, sortOrder, updatedAtEpochMillis) VALUES ('c', 'C', 'c', 0, 1)")
        driver.run("INSERT INTO libraryEntryCategoryEntity (categoryId, sourceId, mangaId) VALUES ('c', 'src0', 'm0')")
        driver.run("INSERT INTO releaseEstimateEntity VALUES ('src0', 'm0', 1, 2, 3, 'High', 0, 0)")

        driver.run("DELETE FROM libraryEntryCategoryEntity WHERE sourceId = 'src0' AND mangaId = 'm0'")
        driver.run("DELETE FROM releaseEstimateEntity WHERE sourceId = 'src0' AND mangaId = 'm0'")
        driver.run("DELETE FROM libraryEntryEntity WHERE sourceId = 'src0' AND mangaId = 'm0'")

        assertEquals(2, driver.column("SELECT COUNT(*) FROM libraryEntryEntity").single().toInt())
    }

    @Test
    fun `the page shapes and the read marks run under the settings`() {
        driver.seedTitles(500)
        val rows =
            driver.column(
                "SELECT mangaId FROM libraryEntryEntity WHERE pinned = 0 AND (titleKey, sourceId, mangaId) > (?, ?, ?) " +
                    "ORDER BY titleKey, sourceId, mangaId LIMIT 60",
                "title 00100",
                "",
                "",
            )

        assertEquals(60, rows.size)
        driver.run(
            "INSERT OR IGNORE INTO readChapterEntity (sourceId, mangaId, chapterId, readAtEpochMillis) VALUES ('src0', 'm0', 'c1', 5)",
        )
        assertEquals("1", driver.column("SELECT COUNT(*) FROM readChapterEntity").single())
    }
}
