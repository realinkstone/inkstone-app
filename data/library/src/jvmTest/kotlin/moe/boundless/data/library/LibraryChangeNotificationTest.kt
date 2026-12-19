package moe.boundless.data.library

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.model.SeriesRef
import moe.boundless.data.library.sql.SeriesStats
import moe.boundless.data.library.sql.SqlReadMarks
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * `LibraryPages.changes` is a notification of the three library tables and has no value to compare, so what must tick it is
 * checked with the real writers: a read mark and a history row both reach the table of a saved title through its maintained
 * columns, and neither does for a title that is not saved (a Library page cannot show it).
 */
class LibraryChangeNotificationTest {
    private val db = LibraryDb()
    private val series = SeriesRef("src", "m1")

    // Real dispatchers: the writes run on io inside runTest, whose own scheduler a test dispatcher would clash with.
    private val dispatchers =
        object : DispatcherProvider {
            override val io = Dispatchers.Default
            override val default = Dispatchers.Default
            override val main = Dispatchers.Default
        }
    private val marks: ReadMarks = SqlReadMarks(db.database, dispatchers, FixedClock())
    private val stats = SeriesStats(db.database)

    @AfterTest
    fun close() = db.close()

    @Test
    fun `marking a chapter of a saved title read notifies a watcher`() =
        runTest {
            db.save(series, known = 10)
            val ticks = db.watchLibraryTables()

            marks.markRead(series, listOf("c1"))

            assertTrue(ticks() > 0)
        }

    @Test
    fun `marking a chapter unread and pruning notify a watcher`() =
        runTest {
            db.save(series, known = 10)
            marks.markRead(series, listOf("c1", "c2"))
            val ticks = db.watchLibraryTables()

            marks.markUnread(series, listOf("c1"))
            val afterUnread = ticks()
            marks.prune(series, setOf("other"))

            assertTrue(afterUnread > 0)
            assertTrue(ticks() > afterUnread)
        }

    @Test
    fun `a history row of a saved title notifies a watcher once series stats refresh it`() {
        db.save(series, known = 10)
        val ticks = db.watchLibraryTables()

        db.database.transaction {
            db.opened(series, "c1", 1.0, at = 500)
            stats.refresh(series)
        }

        assertTrue(ticks() > 0)
        val row =
            db.database.libraryEntryEntityQueries
                .selectByKey("src", "m1")
                .executeAsOne()
        assertEquals(500L, row.lastReadAtEpochMillis)
    }

    @Test
    fun `reading a title that is not saved notifies nobody`() =
        runTest {
            val ticks = db.watchLibraryTables()

            marks.markRead(series, listOf("c1"))
            db.database.transaction {
                db.opened(series, "c1", 1.0, at = 500)
                stats.refresh(series)
            }

            assertEquals(0, ticks())
        }
}
