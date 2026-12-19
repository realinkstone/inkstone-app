package moe.boundless.data.library.entries

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef
import moe.boundless.data.library.sql.SeriesStats
import moe.boundless.data.testing.testNewEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The few columns an update check reads for every saved title, in the order it asks about them. */
class SqlUpdateCandidatesTest {
    private val a = SeriesRef("ext", "a")
    private val b = SeriesRef("ext", "b")

    @Test
    fun `a title whose chapter list is kept says so and one with no list or only details does not`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a"))
                library.add(testNewEntry("b"))
                library.add(testNewEntry("c"))
                val snapshots = db.database.seriesSnapshotEntityQueries
                snapshots.insertRow("ext", "a", 1L, 1L)
                snapshots.setChapters("[{\"id\":\"c1\"}]", 1L, 1L, "ext", "a")
                snapshots.insertRow("ext", "b", 1L, 1L)
                snapshots.setDetails("{}", 1L, 1L, "ext", "b")

                val byId = library.updateCandidates().value().associateBy { it.series.mangaId }

                assertTrue(byId.getValue("a").hasChapterList)
                assertFalse(byId.getValue("b").hasChapterList, "only its details are kept")
                assertFalse(byId.getValue("c").hasChapterList, "nothing is kept")
            }
        }

    @Test
    fun `an empty library has no candidates`() =
        runTest {
            withEnv {
                assertEquals(emptyList(), library.updateCandidates().value())
            }
        }

    @Test
    fun `candidates come longest unchecked first and ties break by source then manga id`() =
        runTest {
            withEnv {
                library.add(testNewEntry("b", sourceId = "two"))
                library.add(testNewEntry("a", sourceId = "two"))
                library.add(testNewEntry("z", sourceId = "one"))
                library.add(testNewEntry("c", sourceId = "one"))
                library.add(testNewEntry("old", sourceId = "one"))
                library.markChecked(listOf(SeriesRef("one", "old")), 100L)
                library.markChecked(listOf(SeriesRef("one", "z")), 500L)

                val order = library.updateCandidates().value().map { it.series.sourceId + ":" + it.series.mangaId }

                assertEquals(listOf("one:c", "two:a", "two:b", "one:old", "one:z"), order)
            }
        }

    @Test
    fun `a title never asked has a check time of zero and a checked one carries its time`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a"))
                library.add(testNewEntry("b"))
                library.markChecked(listOf(b), 640L)

                val byId = library.updateCandidates().value().associateBy { it.series }

                assertEquals(0L, byId.getValue(a).lastCheckedAtEpochMillis)
                assertEquals(640L, byId.getValue(b).lastCheckedAtEpochMillis)
            }
        }

    @Test
    fun `each candidate carries the ids of the shelves it is on`() =
        runTest {
            withEnv {
                val one = shelves.create("One").value()
                val two = shelves.create("Two").value()
                library.add(testNewEntry("a", categoryIds = setOf(one.id, two.id)))
                library.add(testNewEntry("b", categoryIds = setOf(two.id)))
                library.add(testNewEntry("c"))

                val byId = library.updateCandidates().value().associateBy { it.series.mangaId }

                assertEquals(listOf(one.id, two.id), byId.getValue("a").categoryIds)
                assertEquals(listOf(two.id), byId.getValue("b").categoryIds)
                assertEquals(emptyList(), byId.getValue("c").categoryIds)
            }
        }

    @Test
    fun `a title has been opened when a chapter was read or a chapter was opened`() =
        runTest {
            withEnv {
                library.add(testNewEntry("fresh", known = 5))
                library.add(testNewEntry("marked", known = 5))
                library.add(testNewEntry("opened", known = 5))
                marks.markRead(SeriesRef("ext", "marked"), listOf("c1"))
                db.database.transaction {
                    db.opened(SeriesRef("ext", "opened"), "c1", number = 1.0, at = 800L, progress = 0.2)
                    SeriesStats(db.database).refresh(SeriesRef("ext", "opened"))
                }

                val opened = library.updateCandidates().value().associate { it.series.mangaId to it.hasBeenOpened }

                assertEquals(mapOf("fresh" to false, "marked" to true, "opened" to true), opened)
            }
        }

    @Test
    fun `the next expected chapter comes from the release estimate`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a"))
                library.add(testNewEntry("b"))
                estimateQueries.upsert("ext", "a", 86_400_000L, 12_345L, 6L, "High", 0L, 0L)

                val byId = library.updateCandidates().value().associateBy { it.series.mangaId }

                assertEquals(12_345L, byId.getValue("a").nextExpectedAtEpochMillis)
                assertNull(byId.getValue("b").nextExpectedAtEpochMillis)
            }
        }

    @Test
    fun `status rating title and total are read for the skip rules`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a", title = "Solo", known = 12, rating = ContentRating.Mature, status = "Completed"))
                library.add(testNewEntry("b", known = null, status = null))

                val byId = library.updateCandidates().value().associateBy { it.series.mangaId }

                assertEquals("Solo", byId.getValue("a").title)
                assertEquals(MangaStatus.Completed, byId.getValue("a").status)
                assertEquals(ContentRating.Mature, byId.getValue("a").contentRating)
                assertEquals(12, byId.getValue("a").knownChapterCount)
                assertEquals(MangaStatus.Unknown, byId.getValue("b").status)
                assertNull(byId.getValue("b").contentRating)
                assertNull(byId.getValue("b").knownChapterCount)
                assertFalse(byId.getValue("b").hasBeenOpened)
            }
        }

    @Test
    fun `a removed title is no longer a candidate and its shelves do not leak to the next one`() =
        runTest {
            withEnv {
                val shelf = shelves.create("One").value()
                library.add(testNewEntry("a", categoryIds = setOf(shelf.id)))
                library.add(testNewEntry("b"))
                library.remove(listOf(a))

                val candidates = library.updateCandidates().value()

                assertEquals(listOf(b), candidates.map { it.series })
                assertTrue(candidates.single().categoryIds.isEmpty())
            }
        }

    @Test
    fun `a closed database is a storage failure and not an exception`() =
        runTest {
            withEnv {
                sqlite.close()

                assertIs<AppError.Storage>(library.updateCandidates().error())
            }
        }
}
