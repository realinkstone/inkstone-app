package moe.boundless.data.library.entries

import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.NoErrorLog
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef
import moe.boundless.data.library.LibraryDb
import moe.boundless.data.library.testDispatchers
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SqlTrackerStatusesTest {
    private val a = SeriesRef("ext", "a")

    private fun rowOf(db: LibraryDb) =
        db.database.libraryEntryEntityQueries
            .selectByKey("ext", "a")
            .executeAsOne()

    @Test
    fun `the latest word and its time are kept for a saved title`() =
        runTest {
            val db = LibraryDb()
            db.save(a)
            val statuses = SqlTrackerStatuses(StoreAccess(db.database, testDispatchers(StandardTestDispatcher(testScheduler)), NoErrorLog))

            assertEquals(Outcome.Success(true), statuses.note(a, MangaStatus.Hiatus, 100L))
            assertEquals("Hiatus", rowOf(db).trackerStatus)
            assertEquals(100L, rowOf(db).trackerStatusAtEpochMillis)
            assertEquals(Outcome.Success(true), statuses.note(a, MangaStatus.Ongoing, 200L))
            assertEquals("Ongoing", rowOf(db).trackerStatus)
            assertEquals(200L, rowOf(db).trackerStatusAtEpochMillis)
            db.close()
        }

    @Test
    fun `an unknown word clears the last one`() =
        runTest {
            val db = LibraryDb()
            db.save(a)
            val statuses = SqlTrackerStatuses(StoreAccess(db.database, testDispatchers(StandardTestDispatcher(testScheduler)), NoErrorLog))

            statuses.note(a, MangaStatus.Hiatus, 100L)
            assertEquals(Outcome.Success(true), statuses.note(a, MangaStatus.Unknown, 200L))
            assertNull(rowOf(db).trackerStatus)
            assertNull(rowOf(db).trackerStatusAtEpochMillis)
            db.close()
        }

    @Test
    fun `a title that is not saved is left alone`() =
        runTest {
            val db = LibraryDb()
            db.save(a)
            val statuses = SqlTrackerStatuses(StoreAccess(db.database, testDispatchers(StandardTestDispatcher(testScheduler)), NoErrorLog))

            assertEquals(Outcome.Success(false), statuses.note(SeriesRef("ext", "missing"), MangaStatus.Hiatus, 100L))
            assertNull(rowOf(db).trackerStatus)
            db.close()
        }
}
