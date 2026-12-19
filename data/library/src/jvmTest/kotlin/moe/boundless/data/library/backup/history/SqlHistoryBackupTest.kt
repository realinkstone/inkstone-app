package moe.boundless.data.library.backup.history

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.data.library.sql.SeriesStats
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What only the SQL port does: the tables it writes, the maintained columns it refreshes, and how it fails. */
class SqlHistoryBackupTest {
    private val harness = SqlHistoryHarness()
    private val db = harness.db
    private val backup = harness.backup

    @AfterTest
    fun close() = harness.close()

    private fun SqlDriver.longs(sql: String): List<Long> {
        val out = ArrayList<Long>()
        executeQuery(
            null,
            sql,
            { cursor ->
                while (cursor.next().value) out += cursor.getLong(0) ?: 0L
                QueryResult.Unit
            },
            0,
        )
        return out
    }

    private fun savedEntry(manga: String) =
        db.database.libraryEntryEntityQueries
            .selectByKey("ext", manga)
            .executeAsOne()

    @Test
    fun `read marks are written with time zero for saved and unsaved titles and an old mark keeps its time`() =
        runTest {
            db.save(SeriesRef("ext", "saved"), known = 10)
            db.database.readChapterEntityQueries.insertRead("ext", "saved", "c1", 500L)

            backup.merge(emptySequence(), sequenceOf(marks("saved", "c1", "c2"), marks("unsaved", "c1"))).ok()

            assertEquals(
                listOf(500L, 0L, 0L),
                db.driver.longs("SELECT readAtEpochMillis FROM readChapterEntity ORDER BY sourceId, mangaId, chapterId").let {
                    listOf(it[0], it[1], it[2])
                },
            )
            assertEquals(
                3L,
                db.database.historyBackupQueries
                    .countReadMarks()
                    .executeAsOne(),
            )
        }

    @Test
    fun `the maintained columns of a saved title follow its restored marks and history`() =
        runTest {
            db.save(SeriesRef("ext", "a"), known = 10)

            backup.merge(sequenceOf(row("a", chapter = "c9", at = 500L, progress = 0.5)), sequenceOf(marks("a", "c1", "c2", "c3"))).ok()

            val entry = savedEntry("a")
            assertEquals(3L, entry.readCount)
            assertEquals(7L, entry.unreadCount)
            assertEquals(500L, entry.lastReadAtEpochMillis)
            val expected = SeriesStats(db.database).compute(SeriesRef("ext", "a"), 10)
            assertEquals(expected.progressPermille?.toLong(), entry.progressPermille)
        }

    @Test
    fun `a title whose row the cap pushed out is refreshed`() =
        runTest {
            val capped = SqlHistoryHarness(cap = 2)
            try {
                capped.db.save(SeriesRef("ext", "t"), known = 10)
                capped.backup.merge(sequenceOf(row("t", at = 1L))).ok()
                assertEquals(
                    1L,
                    capped.db.database.libraryEntryEntityQueries
                        .selectByKey("ext", "t")
                        .executeAsOne()
                        .lastReadAtEpochMillis,
                )

                capped.backup.merge(sequenceOf(row("x", at = 10L), row("y", at = 20L))).ok()

                assertEquals(
                    0L,
                    capped.db.database.libraryEntryEntityQueries
                        .selectByKey("ext", "t")
                        .executeAsOne()
                        .lastReadAtEpochMillis,
                )
            } finally {
                capped.close()
            }
        }

    @Test
    fun `a restore that changes nothing writes nothing to the library tables`() =
        runTest {
            db.save(SeriesRef("ext", "a"), known = 10)
            val file = listOf(row("a", at = 5L))
            val readMarks = sequenceOf(marks("a", "c1"))
            backup.merge(file.asSequence(), readMarks).ok()
            val ticks = db.watchLibraryTables()
            val before = ticks()

            val again = backup.merge(file.asSequence(), sequenceOf(marks("a", "c1"))).ok()

            assertEquals(0, again.historyAdded + again.historyUpdated + again.readMarksAdded)
            assertEquals(before, ticks())
        }

    @Test
    fun `a replaced row keeps its local rating and an inserted row has none`() =
        runTest {
            db.database.readingHistoryEntityQueries.insertEntry(
                "ext",
                "a",
                "c1",
                "Src",
                "T",
                "Chapter 1",
                3L,
                1.0,
                0.5,
                10L,
                0L,
                10L,
                10L,
                "cover",
                "mature",
            )

            backup.merge(sequenceOf(row("a", at = 20L), row("b", at = 5L))).ok()

            val rows =
                db.database.readingHistoryEntityQueries
                    .selectAllRecent()
                    .executeAsList()
            assertEquals("mature", rows.first { it.mangaId == "a" }.contentRating)
            assertNull(rows.first { it.mangaId == "b" }.contentRating)
        }

    @Test
    fun `a sequence that fails rolls the whole merge back and answers a storage failure`() =
        runTest {
            backup.merge(sequenceOf(row("keep")), bankedMs = 5L).ok()
            val before = backup.snapshot()
            val broken =
                sequence {
                    yield(row("a"))
                    error("the file ended in the middle")
                }

            val failed = backup.merge(broken, sequenceOf(marks("a", "c1")), bankedMs = 99L)

            assertIs<AppError.Storage>(assertIs<Outcome.Failure>(failed).error)
            assertEquals(before, backup.snapshot())
            assertTrue(harness.log.entries.any { it.level == LogLevel.Error && "the file ended" in it.message })
        }

    @Test
    fun `a database that refuses answers failures and never throws`() =
        runTest {
            db.driver.execute(null, "DROP TABLE importedChapterNumberEntity", 0)
            db.driver.execute(null, "DROP TABLE readChapterEntity", 0)

            val merge = backup.merge(emptySequence(), importedNumbers = sequenceOf(numbers("a", 1_000L)))
            val preview = backup.preview(emptySequence(), importedNumbers = sequenceOf(numbers("a", 1_000L)))
            val marks = backup.exportReadMarks().toList()

            assertIs<AppError.Storage>(assertIs<Outcome.Failure>(merge).error)
            assertIs<AppError.Storage>(assertIs<Outcome.Failure>(preview).error)
            assertEquals(1, marks.size)
            assertIs<AppError.Storage>(assertIs<Outcome.Failure>(marks.single()).error)
            assertEquals(HistoryBackupCounts(0, 0, 0), backup.counts())
        }

    @Test
    fun `the sentence of a failure is safe to show`() =
        runTest {
            db.driver.execute(null, "DROP TABLE historyBankEntity", 0)

            val failed = assertIs<Outcome.Failure>(backup.bankedMs())

            assertEquals("Your reading history could not be read for the backup. Try again.", failed.error.message)
        }
}
