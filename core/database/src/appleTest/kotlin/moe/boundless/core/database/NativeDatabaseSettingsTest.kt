package moe.boundless.core.database

import app.cash.sqldelight.TransacterImpl
import app.cash.sqldelight.db.SqlDriver
import kotlinx.cinterop.ExperimentalForeignApi
import moe.boundless.core.database.sql.BoundlessDatabase
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * The database file under the settings of ADR 0003 and 0008, opened the way the app opens it (`createNativeDriver`, the
 * function the Koin module calls) in a temporary folder. Run on macOS by `:core:database:macosArm64Test`.
 */
@OptIn(ExperimentalForeignApi::class)
class NativeDatabaseSettingsTest {
    private val directory = NSTemporaryDirectory() + "boundless-settings-" + NSUUID().UUIDString
    private val drivers = mutableListOf<SqlDriver>()

    init {
        check(NSFileManager.defaultManager.createDirectoryAtPath(directory, true, null, null)) { "no temporary folder" }
    }

    @AfterTest
    fun cleanUp() {
        drivers.forEach { it.close() }
        NSFileManager.defaultManager.removeItemAtPath(directory, null)
    }

    private fun open(logSettings: Boolean = false): SqlDriver =
        createNativeDriver(name = "boundless.db", basePath = directory, logSettings = logSettings).also {
            drivers +=
                it
        }

    private fun BoundlessDatabase.shelf(id: String) =
        libraryCategoryEntityQueries.insertCategory(id, id, id, 0L, 1L, 1L, "libraryDefault", 0L, 1L)

    private fun BoundlessDatabase.save(manga: String) =
        libraryEntryEntityQueries.insertEntry(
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

    @Test
    fun `a file driver built like the app builds it reports write ahead logging normal sync and foreign keys on`() {
        val settings = open().readSettings()

        assertEquals("journal_mode=wal synchronous=1 foreign_keys=1", settings.describe())
        assertEquals(DatabaseConfig.expected, settings)
    }

    @Test
    fun `the connection that writes has the settings too`() {
        val driver = open()
        var inside: DatabaseSettings? = null

        object : TransacterImpl(driver) {}.transaction { inside = driver.readSettings() }

        assertEquals(DatabaseConfig.expected, inside)
    }

    @Test
    fun `the settings hold after the first write`() {
        val driver = open()
        BoundlessDatabase(driver).save("m1")

        assertEquals(DatabaseConfig.expected, driver.readSettings())
    }

    @Test
    fun `a debug open that logs the settings still opens`() {
        val driver = open(logSettings = true)

        assertEquals(0L, BoundlessDatabase(driver).libraryEntryEntityQueries.countAll().executeAsOne())
    }

    @Test
    fun `with foreign keys on deleting a shelf leaves no membership`() {
        val database = BoundlessDatabase(open())
        database.save("m1")
        database.shelf("c1")
        database.libraryEntryCategoryEntityQueries.insertMembership("c1", "src", "m1", null)

        database.libraryCategoryEntityQueries.deleteById("c1")

        assertTrue(
            database.libraryEntryCategoryEntityQueries
                .selectCategoryIdsFor("src", "m1")
                .executeAsList()
                .isEmpty(),
        )
    }

    @Test
    fun `with foreign keys on a membership of a title that is not saved is refused`() {
        val database = BoundlessDatabase(open())
        database.shelf("c1")

        assertFailsWith<Exception> {
            database.libraryEntryCategoryEntityQueries.insertMembership("c1", "src", "ghost", null)
        }
    }

    @Test
    fun `a file driver keeps what an earlier one wrote`() {
        val first = open()
        BoundlessDatabase(first).save("m1")
        first.close()
        drivers.remove(first)

        val second = BoundlessDatabase(open())

        assertEquals(1L, second.libraryEntryEntityQueries.countAll().executeAsOne())
    }
}
