package moe.boundless.data.library.backup.history

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.NoErrorLog
import moe.boundless.core.common.commonModule
import moe.boundless.core.database.createInMemoryDriver
import moe.boundless.core.database.databaseModule
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LibraryProgressFilter
import moe.boundless.core.model.library.LibraryQuery
import moe.boundless.data.library.LibraryPages
import moe.boundless.data.library.LibraryRepository
import moe.boundless.data.library.TitleMarks
import moe.boundless.data.library.libraryModule
import moe.boundless.data.testing.FakeTrackingLinks
import moe.boundless.data.testing.TestDispatcherProvider
import moe.boundless.data.testing.testNewEntry
import org.koin.dsl.koinApplication
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The Tracked chip of the Library reads the links, and the Downloaded chip stays empty. */
class TrackedChipTest {
    @Test
    fun `the tracked titles are the titles with a link and the downloaded ones are none`() =
        runTest {
            val links = FakeTrackingLinks()
            links.seed(link("a"), link("a", "mal"), link("b", source = "other"))
            val marks: TitleMarks = marksOver(links)

            assertEquals(setOf(SeriesRef("ext", "a"), SeriesRef("other", "b")), marks.tracked())
            assertEquals(emptySet(), marks.downloaded())
        }

    @Test
    fun `the downloaded titles are the titles with a completed download`() =
        runTest {
            val database = BoundlessDatabase(createInMemoryDriver())
            val marks = marksOver(FakeTrackingLinks(), database)
            for ((chapter, status) in listOf("c1" to "completed", "c2" to "queued")) {
                database.downloadEntityQueries.insertRecord(
                    "ext",
                    "a",
                    chapter,
                    "A",
                    chapter,
                    null,
                    "manual",
                    status,
                    null,
                    0L,
                    0L,
                    null,
                    1L,
                    null,
                    0L,
                    null,
                )
            }
            database.downloadEntityQueries.insertRecord(
                "ext",
                "b",
                "c1",
                "B",
                "c1",
                null,
                "manual",
                "failed",
                null,
                0L,
                0L,
                null,
                1L,
                null,
                0L,
                null,
            )

            assertEquals(setOf(SeriesRef("ext", "a")), marks.downloaded())
        }

    private fun marksOver(
        links: TrackingLinks,
        database: BoundlessDatabase = BoundlessDatabase(createInMemoryDriver()),
    ): TitleMarks = TrackedTitleMarks(links, database, TestDispatcherProvider(Dispatchers.Unconfined), NoErrorLog)

    @Test
    fun `a failing read gives an empty tracked set`() =
        runTest {
            val links = FakeTrackingLinks()
            links.seed(link("a"))
            links.failWith =
                moe.boundless.core.common.AppError
                    .Storage("disk")

            assertEquals(emptySet(), marksOver(links).tracked())
        }

    @Test
    fun `the module binds the tracked marks over the real links`() {
        val app = koinApplication { modules(commonModule, databaseModule, libraryModule) }

        assertIs<TrackedTitleMarks>(app.koin.get<TitleMarks>())
        assertIs<SqlTrackingLinks>(app.koin.get<TrackingLinks>())
        app.close()
    }

    @Test
    fun `restored links make the tracked chip list their saved titles`() =
        runTest {
            val app = koinApplication { modules(commonModule, databaseModule, libraryModule) }
            val library = app.koin.get<LibraryRepository>()
            val pages = app.koin.get<LibraryPages>()
            val links = app.koin.get<TrackingLinks>()
            library.add(testNewEntry("a", title = "Alpha")).ok()
            library.add(testNewEntry("b", title = "Beta")).ok()
            library.add(testNewEntry("c", title = "Gamma")).ok()
            val tracked = LibraryQuery(progress = LibraryProgressFilter.Tracked)

            assertTrue(
                pages
                    .page(tracked, null, 60)
                    .ok()
                    .rows
                    .isEmpty(),
            )

            links.merge(sequenceOf(link("a"), link("c", "kitsu"), link("gone"))).ok()

            assertEquals(
                listOf("ext:a", "ext:c"),
                pages
                    .page(tracked, null, 60)
                    .ok()
                    .rows
                    .map { it.key },
            )
            app.close()
        }
}
