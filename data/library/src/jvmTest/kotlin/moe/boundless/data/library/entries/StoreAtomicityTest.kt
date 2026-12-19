package moe.boundless.data.library.entries

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.ChapterObservation
import moe.boundless.data.library.sql.STORAGE_FAILURE
import moe.boundless.data.testing.testNewEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * A bulk call whose second step fails leaves nothing half done: [FlakyDriver] lets a number of statements through and then
 * refuses, and the transaction takes back what already ran. The caller hears a storage failure and the log keeps the detail.
 */
class StoreAtomicityTest {
    private val a = SeriesRef("ext", "a")
    private val b = SeriesRef("ext", "b")
    private val c = SeriesRef("ext", "c")

    private fun StoreEnv.failAfter(statements: Int) {
        driver.failAfter = statements
    }

    private fun StoreEnv.recover() {
        driver.failAfter = -1
    }

    private fun StoreEnv.assertRefused(result: Outcome<*>) {
        assertEquals(AppError.Storage(STORAGE_FAILURE), result.error())
        assertEquals(1, log.entries.size)
        assertTrue("disk is full" in log.entries.single().message)
    }

    @Test
    fun `a removal that fails on the second title removes neither`() =
        runTest {
            withEnv {
                val shelf = shelves.create("Action").value()
                library.add(testNewEntry("a", categoryIds = setOf(shelf.id)))
                library.add(testNewEntry("b", categoryIds = setOf(shelf.id)))
                estimateQueries.upsert("ext", "a", 1L, 2L, 3L, "High", 0L, 0L)

                failAfter(3)
                val result = library.remove(listOf(a, b))
                recover()

                assertRefused(result)
                assertNotNull(library.get(a))
                assertNotNull(library.get(b))
                assertEquals(setOf(shelf.id), library.get(a)?.categoryIds)
                assertNotNull(estimateQueries.selectForSeries("ext", "a").executeAsOneOrNull())
            }
        }

    @Test
    fun `a pin that fails on the second title pins neither`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a"))
                library.add(testNewEntry("b"))

                failAfter(1)
                val result = library.setPinned(listOf(a, b), true)
                recover()

                assertRefused(result)
                assertEquals(false, library.get(a)?.pinned)
                assertEquals(false, library.get(b)?.pinned)
            }
        }

    @Test
    fun `marking titles checked fails as a whole`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a"))
                library.add(testNewEntry("b"))

                failAfter(1)
                val result = library.markChecked(listOf(a, b), 99L)
                recover()

                assertRefused(result)
                assertNull(library.get(a)?.lastCheckedAtEpochMillis)
            }
        }

    @Test
    fun `a batch of observations that fails on the second title applies none`() =
        runTest {
            withEnv {
                for (id in listOf("a", "b", "c")) library.add(testNewEntry(id, known = 3))
                val batch = listOf(a, b, c).map { ChapterObservation(it, 9, 700L, null) }

                // Each title runs four statements: the counts, the date, the estimate and the check.
                failAfter(5)
                val result = library.applyObservations(batch, 50L)
                recover()

                assertRefused(result)
                for (series in listOf(a, b, c)) {
                    assertEquals(3, library.get(series)?.knownChapterCount)
                    assertEquals(0, library.get(series)?.newChapterCount)
                    assertNull(library.get(series)?.latestChapterAtEpochMillis)
                    assertNull(library.get(series)?.lastCheckedAtEpochMillis)
                }
            }
        }

    @Test
    fun `saving a title whose shelf step fails saves nothing`() =
        runTest {
            withEnv {
                val shelf = shelves.create("Action").value()

                failAfter(1)
                val result = library.add(testNewEntry("a", categoryIds = setOf(shelf.id)))
                recover()

                assertRefused(result)
                assertNull(library.get(a))
                assertEquals(0L, entryQueries.countAll().executeAsOne())
            }
        }

    @Test
    fun `filing titles that fails on the second title files neither and moves no update time`() =
        runTest {
            withEnv(startAt = 100L) {
                val shelf = shelves.create("Action").value()
                library.add(testNewEntry("a"))
                library.add(testNewEntry("b"))
                clock.advanceTo(900L)

                failAfter(2)
                val result = shelves.assign(listOf(a, b), setOf(shelf.id), emptySet())
                recover()

                assertRefused(result)
                assertEquals(emptySet(), library.get(a)?.categoryIds)
                assertEquals(emptySet(), library.get(b)?.categoryIds)
                assertEquals(100L, library.get(a)?.updatedAtEpochMillis)
            }
        }

    @Test
    fun `deleting a shelf that fails at the last step keeps the shelf its titles and their update times`() =
        runTest {
            withEnv(startAt = 100L) {
                val shelf = shelves.create("Action").value()
                library.add(testNewEntry("a", categoryIds = setOf(shelf.id)))
                library.add(testNewEntry("b", categoryIds = setOf(shelf.id)))
                clock.advanceTo(900L)

                failAfter(3)
                val result = shelves.delete(shelf.id)
                recover()

                assertRefused(result)
                assertEquals(setOf(shelf.id), library.get(a)?.categoryIds)
                assertEquals(setOf(shelf.id), library.get(b)?.categoryIds)
                assertEquals(100L, library.get(a)?.updatedAtEpochMillis)
                assertNotNull(shelfQueries.selectById(shelf.id).executeAsOneOrNull())
            }
        }

    @Test
    fun `arranging shelves that fails on the second move moves none`() =
        runTest {
            withEnv {
                val one = shelves.create("One").value()
                val two = shelves.create("Two").value()
                val three = shelves.create("Three").value()

                failAfter(1)
                val result = shelves.reorder(listOf(three.id, two.id, one.id))
                recover()

                assertRefused(result)
                assertEquals(listOf(one.id, two.id, three.id), shelfQueries.selectAll().executeAsList().map { it.id })
            }
        }

    @Test
    fun `saving the order of a shelf that fails midway keeps the old order`() =
        runTest {
            withEnv {
                val shelf = shelves.create("Mine").value()
                for (id in listOf("a", "b", "c")) library.add(testNewEntry(id, categoryIds = setOf(shelf.id)))
                shelves.setOrder(shelf.id, listOf(a, b, c))

                failAfter(2)
                val result = shelves.setOrder(shelf.id, listOf(c, b, a))
                recover()

                assertRefused(result)
                val order = memberQueries.selectOrderedKeys(shelf.id).executeAsList().map { it.mangaId }
                assertEquals(listOf("a", "b", "c"), order)
            }
        }
}
