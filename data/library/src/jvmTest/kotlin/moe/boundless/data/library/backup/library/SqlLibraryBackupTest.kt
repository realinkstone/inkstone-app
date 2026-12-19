package moe.boundless.data.library.backup.library

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.Outcome
import moe.boundless.core.database.createFileDriver
import moe.boundless.core.database.createInMemoryDriver
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.library.LibraryStats
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.library.FixedClock
import moe.boundless.data.library.LibraryDb
import moe.boundless.data.library.entries.FlakyDriver
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** What only the SQL port has to answer for: the stored columns, one transaction, the failures and the notifications. */
class SqlLibraryBackupTest {
    private val log = InMemoryErrorLog()
    private val clock = FixedClock(5_000L)
    private val dispatchers =
        object : DispatcherProvider {
            override val io = Dispatchers.Default
            override val default = Dispatchers.Default
            override val main = Dispatchers.Default
        }
    private val flaky = FlakyDriver(createInMemoryDriver())
    private val refusing = RefusingReadsDriver(flaky)
    private val db = LibraryDb(refusing)
    private val backup = SqlLibraryBackup(db.database, dispatchers, log, clock)
    private val a = SeriesRef("ext", "a")

    @AfterTest
    fun close() = db.close()

    private fun row(series: SeriesRef) =
        db.database.libraryEntryEntityQueries
            .selectByKey(series.sourceId, series.mangaId)
            .executeAsOne()

    @Test
    fun `the maintained columns of an inserted title come from what is here`() =
        runTest {
            db.database.readChapterEntityQueries.insertRead("ext", "a", "c1", 0L)
            db.database.readChapterEntityQueries.insertRead("ext", "a", "c2", 0L)
            db.opened(a, "c3", number = 3.0, at = 7_000L, progress = 0.5)

            backup.merge(emptyList(), sequenceOf(entry("a", known = 10))).ok()

            val stored = row(a)
            assertEquals(2L, stored.readCount)
            assertEquals(8L, stored.unreadCount)
            assertEquals(7_000L, stored.lastReadAtEpochMillis)
            assertEquals(LibraryStats.progressPermille(10, 2, 0.5)?.toLong(), stored.progressPermille)
        }

    @Test
    fun `a title without a chapter total has no progress and no unread count`() =
        runTest {
            backup.merge(emptyList(), sequenceOf(entry("a"))).ok()

            val stored = row(a)
            assertEquals(0L, stored.unreadCount)
            assertEquals(null, stored.progressPermille)
            assertEquals(0L, stored.lastReadAtEpochMillis)
        }

    @Test
    fun `the columns hold the stored names and the sentinels for none`() =
        runTest {
            backup
                .merge(
                    emptyList(),
                    sequenceOf(entry("a", title = "MiXed Case", rating = ContentRating.Mature, medium = SourceMedium.Novel), entry("b")),
                ).ok()

            val full = row(a)
            assertEquals("mature", full.contentRating)
            assertEquals("novel", full.medium)
            assertEquals("mixed case", full.titleKey)
            val bare = row(SeriesRef("ext", "b"))
            assertEquals(null, bare.contentRating)
            assertEquals(null, bare.medium)
            assertEquals(-1L, bare.knownChapterCount)
            assertEquals(-1.0, bare.trackerScore)
            assertEquals(0L, bare.latestChapterAtEpochMillis)
            assertEquals(0L, bare.lastCheckedAtEpochMillis)
        }

    @Test
    fun `a title that is here changes in no column but the shelves and the update time`() =
        runTest {
            backup.merge(emptyList(), sequenceOf(entry("a", known = 5, pinned = true, score = 7.0))).ok()
            val before = row(a)

            backup.merge(listOf(shelf(uuid(1), "New")), sequenceOf(entry("a", shelves = setOf(uuid(1)), title = "Other", known = 99))).ok()

            assertEquals(before.copy(updatedAtEpochMillis = 0L), row(a).copy(updatedAtEpochMillis = 0L))
            assertEquals(5_000L, row(a).updatedAtEpochMillis)
        }

    @Test
    fun `the positions of a new shelf are whole numbers from zero and unplaced members have none`() =
        runTest {
            backup
                .merge(
                    listOf(shelf(uuid(1), "Reading", manualOrder = listOf("ext:c", "ext:x", "ext:a"))),
                    sequenceOf("a", "b", "c").map { entry(it, shelves = setOf(uuid(1))) },
                ).ok()

            val rows =
                db.database.libraryEntryCategoryEntityQueries
                    .selectOrderedKeys(uuid(1))
                    .executeAsList()

            assertEquals(listOf("c" to 0L, "a" to 1L, "b" to null), rows.map { it.mangaId to it.position })
        }

    @Test
    fun `a write the database refuses leaves the library as it was and says so`() =
        runTest {
            backup.merge(listOf(shelf(uuid(1), "Before")), sequenceOf(entry("kept"))).ok()
            flaky.failAfter = 10

            val result =
                backup.merge(
                    listOf(shelf(uuid(2), "Made")),
                    (1..40).asSequence().map { entry("n$it", shelves = setOf(uuid(2))) },
                )

            flaky.failAfter = -1
            assertEquals(Outcome.Failure(AppError.Storage(LibraryBackupAccess.WRITE_FAILURE)), result)
            assertEquals(listOf("kept"), backup.exported().map { it.series.mangaId })
            assertEquals(listOf("Before"), backup.shelvesNow().map { it.category.name })
            assertTrue(log.entries.any { "restoring the library" in it.message }, log.entries.toString())
        }

    @Test
    fun `a file that cannot be read to the end fails the merge and writes nothing`() =
        runTest {
            val broken =
                sequence {
                    yield(entry("a"))
                    error("the file ended early")
                }

            val result = backup.merge(listOf(shelf(uuid(1), "Made")), broken)

            assertIs<Outcome.Failure>(result)
            assertEquals(emptyList(), backup.exported())
            assertEquals(emptyList(), backup.shelvesNow())
        }

    @Test
    fun `a preview writes nothing at all`() =
        runTest {
            backup.merge(emptyList(), sequenceOf(entry("a"))).ok()
            flaky.failAfter = 0

            val preview = backup.preview(listOf(shelf(uuid(1), "New")), sequenceOf(entry("a", shelves = setOf(uuid(1))), entry("b"))).ok()

            assertEquals(1, preview.toAdd)
            assertEquals(1, preview.toUpdate)
        }

    @Test
    fun `a preview does not use up the ids a merge will make`() =
        runTest {
            var made = 0
            val counting = SqlLibraryBackup(db.database, dispatchers, log, clock, newId = { uuid(900 + made++) })
            val file = listOf(shelf("one", "One"), shelf("two", "Two"))

            counting.preview(file, emptySequence()).ok()
            counting.merge(file, emptySequence()).ok()

            assertEquals(listOf(uuid(900), uuid(901)), counting.shelvesNow().map { it.category.id })
        }

    @Test
    fun `a merge tells the watchers of the library tables and a preview does not`() =
        runTest {
            val ticks = db.watchLibraryTables()

            backup.preview(listOf(shelf(uuid(1), "New")), sequenceOf(entry("a"))).ok()
            assertEquals(0, ticks())
            backup.merge(listOf(shelf(uuid(1), "New")), sequenceOf(entry("a", shelves = setOf(uuid(1))))).ok()

            assertTrue(ticks() > 0)
        }

    @Test
    fun `an export that cannot read ends with the failure and counts nothing`() =
        runTest {
            backup.merge(emptyList(), sequenceOf(entry("a"))).ok()
            refusing.refuse = true

            val pages = backup.export().toList()
            val counts = backup.counts()
            val shelves = backup.categories()
            refusing.refuse = false

            assertEquals(listOf(Outcome.Failure(AppError.Storage(LibraryBackupAccess.READ_FAILURE))), pages)
            assertEquals(LibraryBackupCounts(0, 0), counts)
            assertEquals(Outcome.Failure(AppError.Storage(LibraryBackupAccess.READ_FAILURE)), shelves)
            assertTrue(log.entries.any { "counting the library" in it.message }, log.entries.toString())
        }

    @Test
    fun `the medium fill leaves a medium that is set and says how many it filled`() =
        runTest {
            backup.merge(emptyList(), sequenceOf(entry("a", medium = SourceMedium.Both), entry("b"))).ok()

            val filled = backup.fillMedium(mapOf("ext" to SourceMedium.Novel)).ok()

            assertEquals(1, filled)
            assertEquals("both", row(a).medium)
            assertEquals("novel", row(SeriesRef("ext", "b")).medium)
        }

    @Test
    fun `a library file with the foreign keys on takes a merge in the right order`() =
        runTest {
            val path = Files.createTempFile("backup-library-", ".db")
            val driver = createFileDriver(path.toString())
            val fileDb = LibraryDb(driver)
            try {
                assertFails { driver.execute(null, "INSERT INTO libraryEntryCategoryEntity VALUES ('nope', 's', 'm', NULL)", 0) }
                val onDisk = SqlLibraryBackup(fileDb.database, dispatchers, log, clock)

                val merge =
                    onDisk
                        .merge(
                            listOf(shelf(uuid(1), "One", manualOrder = listOf("ext:b", "ext:a"))),
                            sequenceOf(entry("a", shelves = setOf(uuid(1))), entry("b", shelves = setOf(uuid(1)))),
                        ).ok()

                assertEquals(2, merge.titlesAdded)
                assertEquals(listOf("ext:b", "ext:a"), onDisk.shelvesNow().single().manualOrder)
                assertEquals(2, onDisk.exported().size)
            } finally {
                fileDb.close()
                Files.deleteIfExists(path)
                Files.deleteIfExists(path.resolveSibling(path.fileName.toString() + "-wal"))
                Files.deleteIfExists(path.resolveSibling(path.fileName.toString() + "-shm"))
            }
        }

    @Test
    fun `a title merged before keeps its row however often the file comes again`() =
        runTest {
            backup.merge(emptyList(), sequenceOf(entry("a", title = "Same"))).ok()
            val first = row(a)

            repeat(3) { backup.merge(emptyList(), sequenceOf(entry("a", title = "Different"))).ok() }

            assertEquals(first, row(a))
            assertNotEquals("Different", row(a).title)
        }
}

/** A driver that can be told to refuse every read, for the failure of an export. */
private class RefusingReadsDriver(
    private val delegate: SqlDriver,
) : SqlDriver by delegate {
    var refuse: Boolean = false

    override fun <R> executeQuery(
        identifier: Int?,
        sql: String,
        mapper: (SqlCursor) -> QueryResult<R>,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<R> {
        if (refuse) throw IllegalStateException("the disk cannot be read")
        return delegate.executeQuery(identifier, sql, mapper, parameters, binders)
    }
}
