package moe.boundless.data.library.migration

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.NoErrorLog
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.migration.MigrationOptions
import moe.boundless.core.model.migration.TitleMove
import moe.boundless.data.library.FixedClock
import moe.boundless.data.library.LibraryDb
import moe.boundless.data.library.entries.SqlLibraryMigration
import moe.boundless.data.library.testDispatchers
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Moving a saved title to another source's copy of it, and carrying what the reader did over, on the real schema. */
class SqlLibraryMigrationTest {
    private val db = LibraryDb()
    private val old = SeriesRef("old", "m1")
    private val fresh = SeriesRef("new", "n1")
    private val migration = SqlLibraryMigration(db.database, testDispatchers(Dispatchers.Unconfined), NoErrorLog, FixedClock(9_000L))

    @AfterTest
    fun close() = db.close()

    private fun chapter(
        id: String,
        number: Double,
    ) = SourceChapter(id, "Chapter $number", number, null, null, null)

    private fun move(known: Int? = 40) =
        TitleMove(old, fresh, "New Source", "Title M1", "https://new/cover.jpg", null, listOf("Action"), null, "ongoing", null, known)

    private fun arrange() {
        db.save(old, known = 10)
        val queries = db.database
        queries.libraryEntryEntityQueries.setPinned(1L, old.sourceId, old.mangaId)
        queries.libraryEntryEntityQueries.setTrackerScore(8.5, old.sourceId, old.mangaId)
        queries.libraryCategoryEntityQueries.insertCategory("shelf", "Reading", "reading", 0L, 1L, 1L, "libraryDefault", 0L, 1L)
        queries.libraryEntryCategoryEntityQueries.insertMembership("shelf", old.sourceId, old.mangaId, 3L)
        queries.readChapterEntityQueries.insertRead(old.sourceId, old.mangaId, "o1", 100L)
        queries.readChapterEntityQueries.insertRead(old.sourceId, old.mangaId, "o2", 100L)
        db.opened(old, "o2", number = 2.0, at = 500L, progress = 0.5)
        queries.trackingLinkEntityQueries.insertLink(old.sourceId, old.mangaId, "anilist", "1234", 1L)
    }

    @Test
    fun `a move replaces the row and keeps what belongs to the reader`() =
        runTest {
            arrange()

            val moved = (migration.move(move()) as Outcome.Success).value

            assertTrue(moved)
            val queries = db.database.libraryEntryEntityQueries
            assertEquals(0L, queries.isSaved(old.sourceId, old.mangaId).executeAsOne())
            val row = queries.selectByKey(fresh.sourceId, fresh.mangaId).executeAsOne()
            assertEquals("New Source", row.sourceLabel)
            assertEquals("https://new/cover.jpg", row.coverUrl)
            assertEquals(1L, row.pinned)
            assertEquals(8.5, row.trackerScore)
            assertEquals(1L, row.addedAtEpochMillis)
            assertEquals(40L, row.knownChapterCount)
            val shelf =
                db.database.libraryEntryCategoryEntityQueries
                    .selectMembershipsFor(fresh.sourceId, fresh.mangaId)
                    .executeAsOne()
            assertEquals("shelf", shelf.categoryId)
            assertEquals(3L, shelf.position)
            assertTrue(
                db.database.libraryTombstoneEntityQueries.selectAll().executeAsList().any {
                    it.sourceId == "old" &&
                        it.mangaId == "m1"
                },
            )
        }

    @Test
    fun `a move keeps what a tracker said about the title's publication`() =
        runTest {
            arrange()
            db.database.libraryEntryEntityQueries.setTrackerStatus("Hiatus", 700L, old.sourceId, old.mangaId)

            migration.move(move())

            val queries = db.database.libraryEntryEntityQueries
            val row = queries.selectByKey(fresh.sourceId, fresh.mangaId).executeAsOne()
            assertEquals("Hiatus", row.trackerStatus)
            assertEquals(700L, row.trackerStatusAtEpochMillis)
        }

    @Test
    fun `a title that is not saved moves nothing`() =
        runTest {
            assertEquals(false, (migration.move(move()) as Outcome.Success).value)
            assertEquals(
                0L,
                db.database.libraryEntryEntityQueries
                    .isSaved(fresh.sourceId, fresh.mangaId)
                    .executeAsOne(),
            )
        }

    @Test
    fun `a target saved already is left alone and only the old one goes`() =
        runTest {
            arrange()
            db.save(fresh, known = 5, title = "Mine")

            migration.move(move())

            val row =
                db.database.libraryEntryEntityQueries
                    .selectByKey(fresh.sourceId, fresh.mangaId)
                    .executeAsOne()
            assertEquals("Mine", row.title)
            assertEquals(0L, row.pinned)
            assertEquals(
                0L,
                db.database.libraryEntryEntityQueries
                    .isSaved(old.sourceId, old.mangaId)
                    .executeAsOne(),
            )
        }

    @Test
    fun `what the old title holds is read before it moves`() =
        runTest {
            arrange()

            val data = (migration.gather(old, listOf(chapter("o1", 1.0), chapter("o2", 2.0))) as Outcome.Success).value

            assertEquals(setOf(1_000, 2_000), data.readKeys)
            assertEquals(2, data.readCount)
            assertEquals("o2", data.history?.chapterId)
            assertEquals(500L, data.newestHistoryAtEpochMillis)
            assertEquals(listOf("anilist"), data.trackerLinks.map { it.tracker })
        }

    @Test
    fun `without the old chapter list only the history row maps`() =
        runTest {
            arrange()

            val data = (migration.gather(old, emptyList()) as Outcome.Success).value

            assertEquals(setOf(2_000), data.readKeys)
        }

    @Test
    fun `the same numbers are read on the new source and history is found again`() =
        runTest {
            arrange()
            val data = (migration.gather(old, listOf(chapter("o1", 1.0), chapter("o2", 2.0))) as Outcome.Success).value
            migration.move(move())

            val result =
                (
                    migration.carry(
                        move(),
                        data,
                        listOf(chapter("n1", 1.0), chapter("n2", 2.0), chapter("n3", 3.0)),
                        MigrationOptions(),
                    ) as Outcome.Success
                ).value

            assertEquals(2, result.chaptersMarkedRead)
            assertTrue(result.historyCarried)
            assertEquals(1, result.trackerLinksCarried)
            assertFalse(result.progressSkipped)
            val reads =
                db.database.readChapterEntityQueries
                    .selectIdsForSeries(fresh.sourceId, fresh.mangaId)
                    .executeAsList()
                    .toSet()
            assertEquals(setOf("n1", "n2"), reads)
            val carried =
                db.database.readingHistoryEntityQueries
                    .selectForSeries(fresh.sourceId, fresh.mangaId)
                    .executeAsList()
                    .single()
            assertEquals("n2", carried.chapterId)
            assertEquals(500L, carried.timestampEpochMillis)
            assertEquals(0L, carried.timeReadMs)
            assertNotNull(
                db.database.trackingLinkEntityQueries
                    .selectForSeries(fresh.sourceId, fresh.mangaId)
                    .executeAsOneOrNull(),
            )
            assertEquals(
                2L,
                db.database.libraryEntryEntityQueries
                    .selectByKey(fresh.sourceId, fresh.mangaId)
                    .executeAsOne()
                    .readCount,
            )
            // The old title keeps its own data.
            assertEquals(
                2L,
                db.database.readChapterEntityQueries
                    .countForSeries(old.sourceId, old.mangaId)
                    .executeAsOne(),
            )
        }

    @Test
    fun `a switch that is off carries nothing`() =
        runTest {
            arrange()
            val data = (migration.gather(old, emptyList()) as Outcome.Success).value
            migration.move(move())

            val result =
                (
                    migration.carry(
                        move(),
                        data,
                        listOf(chapter("n2", 2.0)),
                        MigrationOptions(carryReadProgress = false, carryHistory = false, carryTrackerLinks = false),
                    ) as Outcome.Success
                ).value

            assertEquals(0, result.chaptersMarkedRead)
            assertFalse(result.historyCarried)
            assertEquals(0, result.trackerLinksCarried)
            assertNull(
                db.database.readChapterEntityQueries
                    .selectIdsForSeries(fresh.sourceId, fresh.mangaId)
                    .executeAsList()
                    .firstOrNull(),
            )
        }

    @Test
    fun `no new chapter list means the progress is reported skipped`() =
        runTest {
            arrange()
            val data = (migration.gather(old, emptyList()) as Outcome.Success).value
            migration.move(move())

            val result = (migration.carry(move(), data, null, MigrationOptions()) as Outcome.Success).value

            assertTrue(result.progressSkipped)
            assertEquals(1, result.trackerLinksCarried)
        }
}
