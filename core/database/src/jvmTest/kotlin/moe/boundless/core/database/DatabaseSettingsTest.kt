package moe.boundless.core.database

import app.cash.sqldelight.TransacterImpl
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import moe.boundless.core.database.sql.BoundlessDatabase
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CancellationException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The three settings of ADR 0003 and 0008 on a database file, and the pure part of the Android and Apple drivers that applies
 * them: the statements, the read back and the rule that a setting which cannot be set never fails the open.
 */
class DatabaseSettingsTest {
    private val directory = Files.createTempDirectory("boundless-settings").toFile()
    private val file = File(directory, "boundless.db")
    private val drivers = mutableListOf<SqlDriver>()

    private fun open(): SqlDriver = createFileDriver(file.absolutePath).also { drivers += it }

    @AfterTest
    fun close() {
        drivers.forEach { it.close() }
        directory.deleteRecursively()
    }

    private fun save(
        database: BoundlessDatabase,
        manga: String,
    ) = database.libraryEntryEntityQueries.insertEntry(
        sourceId = "src",
        mangaId = manga,
        sourceLabel = "Source",
        title = "Title $manga",
        titleKey = "title $manga",
        subtitle = null,
        coverUrl = null,
        imageHeadersJson = null,
        genresJson = "[]",
        contentRating = null,
        status = null,
        medium = null,
        knownChapterCount = -1L,
        newChapterCount = 0L,
        pinned = 0L,
        trackerScore = -1.0,
        latestChapterAtEpochMillis = 0L,
        addedAtEpochMillis = 10L,
        updatedAtEpochMillis = 10L,
        readCount = 0L,
        unreadCount = 0L,
        lastReadAtEpochMillis = 0L,
        progressPermille = null,
        lastCheckedAtEpochMillis = 0L,
    )

    private fun shelf(
        database: BoundlessDatabase,
        id: String,
    ) = database.libraryCategoryEntityQueries.insertCategory(id, id, id, 0L, 1L, 1L, "libraryDefault", 0L, 1L)

    @Test
    fun `a file driver reports write ahead logging normal sync and foreign keys on`() {
        val driver = open()

        assertEquals("wal", driver.column("PRAGMA journal_mode").single())
        assertEquals("1", driver.column("PRAGMA synchronous").single())
        assertEquals("1", driver.column("PRAGMA foreign_keys").single())
        assertEquals(DatabaseConfig.expected, driver.readSettings())
        assertTrue(driver.readSettings().isAsConfigured)
    }

    @Test
    fun `a second thread gets the settings too because every connection gets them`() {
        val driver = open()
        var seen: DatabaseSettings? = null

        thread { seen = driver.readSettings() }.join()

        assertEquals(DatabaseConfig.expected, seen)
    }

    @Test
    fun `the settings hold inside a transaction`() {
        val driver = open()
        var inside: DatabaseSettings? = null

        object : TransacterImpl(driver) {}.transaction { inside = driver.readSettings() }

        assertEquals(DatabaseConfig.expected, inside)
    }

    @Test
    fun `the in memory driver still works with the real schema`() {
        val driver = createInMemoryDriver()
        val database = BoundlessDatabase(driver)

        save(database, "m1")

        assertEquals(1L, database.libraryEntryEntityQueries.countAll().executeAsOne())
        driver.close()
    }

    @Test
    fun `with foreign keys on deleting a shelf leaves no membership`() {
        val database = BoundlessDatabase(open())
        save(database, "m1")
        shelf(database, "c1")
        database.libraryEntryCategoryEntityQueries.insertMembership("c1", "src", "m1", null)

        database.libraryCategoryEntityQueries.deleteById("c1")

        assertTrue(
            database.libraryEntryCategoryEntityQueries
                .selectCategoryIdsFor("src", "m1")
                .executeAsList()
                .isEmpty(),
        )
        assertEquals(1L, database.libraryEntryEntityQueries.countAll().executeAsOne())
    }

    @Test
    fun `with foreign keys on deleting a title leaves no membership and no estimate`() {
        val database = BoundlessDatabase(open())
        save(database, "m1")
        save(database, "m2")
        shelf(database, "c1")
        database.libraryEntryCategoryEntityQueries.insertMembership("c1", "src", "m1", null)
        database.libraryEntryCategoryEntityQueries.insertMembership("c1", "src", "m2", null)
        database.releaseEstimateEntityQueries.upsert("src", "m1", 1L, 2L, 3L, "High", 0L, 0L)

        database.libraryEntryEntityQueries.deleteByKey("src", "m1")

        assertEquals(
            listOf("m2"),
            database.libraryEntryCategoryEntityQueries
                .selectOrderedKeys("c1")
                .executeAsList()
                .map { it.mangaId },
        )
        assertTrue(
            database.releaseEstimateEntityQueries
                .selectAll()
                .executeAsList()
                .isEmpty(),
        )
    }

    @Test
    fun `with foreign keys on a membership of a title that is not saved is refused`() {
        val database = BoundlessDatabase(open())
        shelf(database, "c1")

        assertFailsWith<Exception> {
            database.libraryEntryCategoryEntityQueries.insertMembership("c1", "src", "ghost", null)
        }
    }

    @Test
    fun `the statements are exactly the three settings`() {
        assertEquals(
            listOf("PRAGMA journal_mode=WAL", "PRAGMA synchronous=NORMAL", "PRAGMA foreign_keys=ON"),
            DatabaseConfig.statements(),
        )
    }

    @Test
    fun `the connection properties are exactly the three settings`() {
        val properties = connectionProperties()

        assertEquals(setOf("journal_mode", "synchronous", "foreign_keys"), properties.stringPropertyNames())
        assertEquals("WAL", properties.getProperty("journal_mode"))
        assertEquals("NORMAL", properties.getProperty("synchronous"))
        assertEquals("true", properties.getProperty("foreign_keys"))
    }

    @Test
    fun `a transaction that reads first still saves after another connection wrote`() {
        val reader = BoundlessDatabase(open())
        val other = BoundlessDatabase(open())
        save(reader, "m0")
        val readDone = CountDownLatch(1)
        val otherStarted = CountDownLatch(1)
        var failure: Throwable? = null
        val first =
            thread {
                try {
                    reader.transaction {
                        reader.libraryEntryEntityQueries.countAll().executeAsOne()
                        readDone.countDown()
                        // The other connection writes now. A deferred transaction lets it and then cannot upgrade its own read.
                        otherStarted.await(5, TimeUnit.SECONDS)
                        Thread.sleep(300)
                        save(reader, "m1")
                    }
                } catch (e: Throwable) {
                    failure = e
                }
            }
        val second =
            thread {
                readDone.await(5, TimeUnit.SECONDS)
                otherStarted.countDown()
                save(other, "m2")
            }
        first.join(15_000)
        second.join(15_000)

        assertNull(failure, "the transaction that read first could not save: $failure")
        assertEquals(3L, reader.libraryEntryEntityQueries.countAll().executeAsOne())
    }

    @Test
    fun `a rolled back transaction leaves nothing and the next one works`() {
        val database = BoundlessDatabase(open())

        assertFailsWith<IllegalStateException> {
            database.transaction {
                save(database, "m1")
                error("refused")
            }
        }
        assertEquals(0L, database.libraryEntryEntityQueries.countAll().executeAsOne())

        database.transaction { save(database, "m2") }
        assertEquals(1L, database.libraryEntryEntityQueries.countAll().executeAsOne())
    }

    @Test
    fun `a file driver keeps what an earlier one wrote`() {
        val first = open()
        save(BoundlessDatabase(first), "m1")
        first.close()
        drivers.remove(first)

        val second = BoundlessDatabase(open())

        assertEquals(1L, second.libraryEntryEntityQueries.countAll().executeAsOne())
    }

    @Test
    fun `a file at an older version is migrated when it opens`() {
        val old = JdbcSqliteDriver("jdbc:sqlite:${file.absolutePath}")
        BoundlessDatabase.Schema.migrate(old, 1, 3)
        old.run("PRAGMA user_version = 3")
        old.run("INSERT INTO savedRepoEntity (url, name, addedAtEpochMillis) VALUES ('https://repo', 'Repo', 5)")
        old.close()

        val driver = open()

        assertEquals(listOf("https://repo"), driver.column("SELECT url FROM savedRepoEntity"))
        assertEquals(0L, BoundlessDatabase(driver).libraryEntryEntityQueries.countAll().executeAsOne())
        assertEquals(BoundlessDatabase.Schema.version.toString(), driver.column("PRAGMA user_version").single())
        assertEquals(DatabaseConfig.expected, driver.readSettings())
    }

    @Test
    fun `reading the settings names each value and lowercases the mode`() {
        val answers = mapOf("PRAGMA journal_mode" to "WAL", "PRAGMA synchronous" to "1", "PRAGMA foreign_keys" to "1")

        val settings = readDatabaseSettings { answers[it] }

        assertEquals(DatabaseSettings(journalMode = "wal", synchronous = 1L, foreignKeys = 1L), settings)
        assertEquals("journal_mode=wal synchronous=1 foreign_keys=1", settings.describe())
        assertTrue(settings.isAsConfigured)
    }

    @Test
    fun `a value that cannot be read shows as unset and not as configured`() {
        val settings = readDatabaseSettings { null }

        assertEquals(DatabaseSettings(journalMode = "", synchronous = -1L, foreignKeys = -1L), settings)
        assertFalse(settings.isAsConfigured)
    }

    @Test
    fun `a setting that did not stick is told apart from one that did`() {
        val full =
            readDatabaseSettings {
                if (it == "PRAGMA synchronous") {
                    "2"
                } else if (it == "PRAGMA journal_mode") {
                    "wal"
                } else {
                    "1"
                }
            }
        val delete = readDatabaseSettings { if (it == "PRAGMA journal_mode") "delete" else "1" }

        assertFalse(full.isAsConfigured)
        assertEquals(2L, full.synchronous)
        assertFalse(delete.isAsConfigured)
    }

    @Test
    fun `a step that fails is reported and the next one still runs`() {
        val reports = mutableListOf<String>()
        var ran = false

        applySetting("foreign keys", { reports += it }) { error("no such pragma") }
        applySetting("synchronous", { reports += it }) { ran = true }

        assertEquals(listOf("Could not set foreign keys: no such pragma"), reports)
        assertTrue(ran)
    }

    @Test
    fun `a step that succeeds reports nothing`() {
        val reports = mutableListOf<String>()

        applySetting("synchronous", { reports += it }) {}

        assertTrue(reports.isEmpty())
    }

    @Test
    fun `cancellation is not swallowed by a step`() {
        val reports = mutableListOf<String>()

        assertFailsWith<CancellationException> {
            applySetting("synchronous", { reports += it }) { throw CancellationException("stop") }
        }

        assertTrue(reports.isEmpty())
    }
}
