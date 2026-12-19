package moe.boundless.data.library.entries

import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.NoErrorLog
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.data.library.LibraryDb
import moe.boundless.data.library.testDispatchers
import kotlin.test.Test
import kotlin.test.assertEquals

class SqlTrackerScoresTest {
    private val a = SeriesRef("ext", "a")

    private fun scoreOf(db: LibraryDb) =
        db.database.libraryEntryEntityQueries
            .selectTrackerScore("ext", "a")
            .executeAsOne()

    @Test
    fun `a score is written for a saved title and kept over a tracker read`() =
        runTest {
            val db = LibraryDb()
            db.save(a)
            val scores = SqlTrackerScores(StoreAccess(db.database, testDispatchers(StandardTestDispatcher(testScheduler)), NoErrorLog))

            assertEquals(Outcome.Success(true), scores.note(a, 8.4))
            assertEquals(Outcome.Success(false), scores.note(a, 6.0))
            assertEquals(8.4, scoreOf(db))
            assertEquals(Outcome.Success(true), scores.note(a, 6.0, overwrite = true))
            assertEquals(6.0, scoreOf(db))
            db.close()
        }

    @Test
    fun `nothing is written for no score or a title that is not saved`() =
        runTest {
            val db = LibraryDb()
            db.save(a)
            val scores = SqlTrackerScores(StoreAccess(db.database, testDispatchers(StandardTestDispatcher(testScheduler)), NoErrorLog))

            assertEquals(Outcome.Success(false), scores.note(a, null))
            assertEquals(Outcome.Success(false), scores.note(SeriesRef("ext", "missing"), 9.0))
            assertEquals(-1.0, scoreOf(db))
            db.close()
        }

    @Test
    fun `a title is saved only when this app holds its row`() =
        runTest {
            val db = LibraryDb()
            db.save(a)
            val scores = SqlTrackerScores(StoreAccess(db.database, testDispatchers(StandardTestDispatcher(testScheduler)), NoErrorLog))

            assertEquals(true, scores.isSaved(a))
            assertEquals(false, scores.isSaved(SeriesRef("video", "anime1")))
            db.close()
        }
}
