package moe.boundless.data.library.entries

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.library.LinkedSource
import moe.boundless.core.model.library.duplicates.DuplicateMergeRequest
import moe.boundless.core.model.library.duplicates.findDuplicateGroups
import moe.boundless.data.testing.testNewEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Merge Duplicates over the production schema: what it keeps, what it links, what it never records, and how an undo reverses it. */
class SqlDuplicateMergerTest {
    private val keeper = SeriesRef("one", "a")
    private val loser = SeriesRef("two", "b")
    private val third = SeriesRef("three", "c")

    private fun merge(vararg losers: SeriesRef) = listOf(DuplicateMergeRequest(keeper, losers.toList()))

    @Test
    fun `a merged title becomes a linked source of the kept title and loses its own card`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a", sourceId = "one", title = "Solo Leveling")).value()
                library.add(testNewEntry("b", sourceId = "two", title = "Solo Leveling")).value()

                val receipt = merger.merge(merge(loser)).value()

                assertEquals(1, receipt.groups)
                assertEquals(1, receipt.titles)
                assertNotNull(library.get(keeper))
                assertNull(library.get(loser))
                assertEquals(listOf(LinkedSource(loser, "two")), linked.observe(keeper).first())
                assertEquals(keeper, linked.ownerOf(loser))
            }
        }

    @Test
    fun `no removal is recorded so account sync leaves the cloud row alone`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a", sourceId = "one", title = "Solo Leveling")).value()
                library.add(testNewEntry("b", sourceId = "two", title = "Solo Leveling")).value()

                merger.merge(merge(loser)).value()

                assertTrue(
                    db.database.libraryTombstoneEntityQueries
                        .selectAll()
                        .executeAsList()
                        .isEmpty(),
                )
            }
        }

    @Test
    fun `a second copy on the same site is labelled as another copy`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a", sourceId = "one", title = "Solo Leveling")).value()
                library.add(testNewEntry("z", sourceId = "one", title = "Solo Leveling")).value()

                merger.merge(merge(SeriesRef("one", "z"))).value()

                assertEquals(
                    "one (other copy)",
                    linked
                        .observe(keeper)
                        .first()
                        .single()
                        .sourceLabel,
                )
            }
        }

    @Test
    fun `the kept title gains the shelves the pin and the earliest add date`() =
        runTest {
            withEnv {
                val action = shelves.create("Action").value()
                val keepers = shelves.create("Keepers").value()
                clock.advanceTo(5_000L)
                library.add(testNewEntry("a", sourceId = "one", title = "Solo Leveling", categoryIds = setOf(keepers.id))).value()
                clock.advanceTo(2_000L)
                library.add(testNewEntry("b", sourceId = "two", title = "Solo Leveling", categoryIds = setOf(action.id))).value()
                library.setPinned(listOf(loser), true).value()
                clock.advanceTo(9_000L)

                val receipt = merger.merge(merge(loser)).value()

                val kept = library.get(keeper)!!
                assertEquals(setOf(action.id, keepers.id), kept.categoryIds)
                assertTrue(kept.pinned)
                assertEquals(2_000L, kept.addedAtEpochMillis)
                assertEquals(9_000L, kept.updatedAtEpochMillis)
                assertEquals(1, receipt.shelves)
            }
        }

    @Test
    fun `a merged title brings its own linked sources along`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a", sourceId = "one", title = "Solo Leveling")).value()
                library.add(testNewEntry("b", sourceId = "two", title = "Solo Leveling")).value()
                linked.add(loser, LinkedSource(third, "Three")).value()

                merger.merge(merge(loser)).value()

                assertEquals(listOf(loser, third), linked.observe(keeper).first().map { it.series })
            }
        }

    @Test
    fun `the kept title takes a tracker score it lacked`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a", sourceId = "one", title = "Solo Leveling")).value()
                library.add(testNewEntry("b", sourceId = "two", title = "Solo Leveling")).value()
                entryQueries.setTrackerScore(8.5, "two", "b")

                merger.merge(merge(loser)).value()

                assertEquals(8.5, library.get(keeper)!!.trackerScore)
            }
        }

    @Test
    fun `reading history and read marks stay under the merged title`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a", sourceId = "one", title = "Solo Leveling")).value()
                library.add(testNewEntry("b", sourceId = "two", title = "Solo Leveling")).value()
                marks.markRead(loser, listOf("c1", "c2")).value()

                merger.merge(merge(loser)).value()

                assertEquals(setOf("c1", "c2"), marks.observe(loser).first().readChapterIds)
            }
        }

    @Test
    fun `three copies merge into one and a title that is gone is skipped`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a", sourceId = "one", title = "Solo Leveling")).value()
                library.add(testNewEntry("b", sourceId = "two", title = "Solo Leveling")).value()
                library.add(testNewEntry("c", sourceId = "three", title = "Solo Leveling")).value()

                val receipt = merger.merge(merge(loser, third, SeriesRef("four", "missing"))).value()

                assertEquals(2, receipt.titles)
                assertEquals(1, library.observeCount().first())
            }
        }

    @Test
    fun `a request whose kept title is not saved changes nothing`() =
        runTest {
            withEnv {
                library.add(testNewEntry("b", sourceId = "two", title = "Solo Leveling")).value()

                val receipt = merger.merge(merge(loser)).value()

                assertEquals(0, receipt.groups)
                assertNotNull(library.get(loser))
                assertNull(merger.lastMerge().value())
            }
        }

    @Test
    fun `undo puts the title back with its shelves and links and takes the gifts off the kept title`() =
        runTest {
            withEnv {
                val action = shelves.create("Action").value()
                clock.advanceTo(5_000L)
                library.add(testNewEntry("a", sourceId = "one", title = "Solo Leveling")).value()
                clock.advanceTo(2_000L)
                library.add(testNewEntry("b", sourceId = "two", title = "Solo Leveling", categoryIds = setOf(action.id))).value()
                library.setPinned(listOf(loser), true).value()
                linked.add(loser, LinkedSource(third, "Three")).value()
                merger.merge(merge(loser)).value()

                val summary = merger.lastMerge().value()!!
                val restored = merger.undo().value()

                assertEquals(1, summary.titles)
                assertEquals(1, restored)
                val back = library.get(loser)!!
                assertEquals(setOf(action.id), back.categoryIds)
                assertTrue(back.pinned)
                assertEquals(2_000L, back.addedAtEpochMillis)
                assertEquals(listOf(third), linked.observe(loser).first().map { it.series })
                val kept = library.get(keeper)!!
                assertEquals(emptySet(), kept.categoryIds)
                assertEquals(false, kept.pinned)
                assertEquals(5_000L, kept.addedAtEpochMillis)
                assertEquals(emptyList(), linked.observe(keeper).first())
                assertNull(linked.ownerOf(loser))
                assertNull(merger.lastMerge().value())
            }
        }

    @Test
    fun `undo puts back the release estimate of the title that went in`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a", sourceId = "one", title = "Solo Leveling")).value()
                library.add(testNewEntry("b", sourceId = "two", title = "Solo Leveling")).value()
                estimateQueries.upsert("two", "b", 604_800_000L, 9_000L, 5L, "High", 3_600_000L, 3L)
                merger.merge(merge(loser)).value()
                assertNull(estimateQueries.selectForSeries("two", "b").executeAsOneOrNull())

                merger.undo().value()

                val back = estimateQueries.selectForSeries("two", "b").executeAsOne()
                assertEquals(604_800_000L, back.intervalMs)
                assertEquals(9_000L, back.nextExpectedAtEpochMillis)
                assertEquals(5L, back.sampleSize)
                assertEquals("High", back.confidence)
                assertEquals(3_600_000L, back.deviationMs)
                assertEquals(3L, back.habitualWeekday)
            }
        }

    @Test
    fun `undo does not take back what the reader linked after the merge`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a", sourceId = "one", title = "Solo Leveling")).value()
                library.add(testNewEntry("b", sourceId = "two", title = "Solo Leveling")).value()
                merger.merge(merge(loser)).value()
                linked.add(keeper, LinkedSource(third, "Three")).value()

                merger.undo().value()

                assertEquals(listOf(third), linked.observe(keeper).first().map { it.series })
                assertNotNull(library.get(loser))
            }
        }

    @Test
    fun `undo with nothing to undo does nothing`() =
        runTest {
            withEnv {
                assertEquals(0, merger.undo().value())
            }
        }

    @Test
    fun `a ledger that cannot be read is cleared and the library is left alone`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a", sourceId = "one", title = "Solo Leveling")).value()
                db.database.libraryMergeQueries.upsertLedger(1L, "not json")

                assertNull(merger.lastMerge().value())
                assertEquals(0, merger.undo().value())
                assertNull(merger.lastMerge().value())
                assertNotNull(library.get(keeper))
            }
        }

    @Test
    fun `only the newest merge is held`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a", sourceId = "one", title = "Solo Leveling")).value()
                library.add(testNewEntry("b", sourceId = "two", title = "Solo Leveling")).value()
                library.add(testNewEntry("c", sourceId = "three", title = "Other Story")).value()
                library.add(testNewEntry("d", sourceId = "four", title = "Other Story")).value()
                merger.merge(merge(loser)).value()
                merger.merge(listOf(DuplicateMergeRequest(third, listOf(SeriesRef("four", "d"))))).value()

                assertEquals(1, merger.lastMerge().value()!!.titles)
                assertEquals(1, merger.undo().value())
                assertNull(library.get(loser))
                assertNotNull(library.get(SeriesRef("four", "d")))
            }
        }

    @Test
    fun `a failing write leaves every title as it was`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a", sourceId = "one", title = "Solo Leveling")).value()
                library.add(testNewEntry("b", sourceId = "two", title = "Solo Leveling")).value()
                driver.failAfter = 3

                merger.merge(merge(loser)).error()
                driver.failAfter = -1

                assertNotNull(library.get(loser))
                assertEquals(emptyList(), linked.observe(keeper).first())
                assertNull(merger.lastMerge().value())
            }
        }

    @Test
    fun `the candidates carry the weights that rank a keeper`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a", sourceId = "one", title = "Solo Leveling", medium = SourceMedium.Novel)).value()
                library.add(testNewEntry("b", sourceId = "two", title = "Solo Leveling")).value()
                library.add(testNewEntry("f", sourceId = "local", title = "Solo Leveling")).value()
                marks.markRead(loser, listOf("c1", "c2", "c3")).value()

                val candidates = merger.candidates(installedSourceIds = setOf("two")).value()
                val byId = candidates.associateBy { it.series }

                assertEquals(3, byId.getValue(loser).weight.reads)
                assertTrue(byId.getValue(loser).weight.installed)
                assertEquals(false, byId.getValue(keeper).weight.installed)
                assertTrue(byId.getValue(SeriesRef("local", "f")).weight.installed)
                assertEquals(true, byId.getValue(keeper).novel)
                assertNull(byId.getValue(loser).novel)
                assertTrue(byId.getValue(SeriesRef("local", "f")).local)
                assertEquals("two:b", findDuplicateGroups(candidates).single().keeper.key)
            }
        }
}
