@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.data.library.entries

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.CategoryMembership
import moe.boundless.core.model.library.CategorySummary
import moe.boundless.data.testing.testNewEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Filing titles on shelves, the tri state of the assignment sheet, and the shelf flows. */
class SqlCategoryAssignTest {
    private val a = SeriesRef("ext", "a")
    private val b = SeriesRef("ext", "b")
    private val c = SeriesRef("ext", "c")
    private val gone = SeriesRef("ext", "never-saved")

    @Test
    fun `filing titles adds them to the shelf and says how many changed`() =
        runTest {
            withEnv {
                val shelf = shelves.create("Action").value()
                library.add(testNewEntry("a"))
                library.add(testNewEntry("b"))

                val changed = shelves.assign(listOf(a, b), setOf(shelf.id), emptySet()).value()

                assertEquals(2, changed)
                assertEquals(setOf(shelf.id), library.get(a)?.categoryIds)
                assertEquals(setOf(shelf.id), library.get(b)?.categoryIds)
            }
        }

    @Test
    fun `taking titles off a shelf removes only that shelf`() =
        runTest {
            withEnv {
                val one = shelves.create("One").value()
                val two = shelves.create("Two").value()
                library.add(testNewEntry("a", categoryIds = setOf(one.id, two.id)))

                assertEquals(1, shelves.assign(listOf(a), emptySet(), setOf(one.id)).value())

                assertEquals(setOf(two.id), library.get(a)?.categoryIds)
            }
        }

    @Test
    fun `adding and removing in one call applies both`() =
        runTest {
            withEnv {
                val one = shelves.create("One").value()
                val two = shelves.create("Two").value()
                library.add(testNewEntry("a", categoryIds = setOf(one.id)))

                shelves.assign(listOf(a), setOf(two.id), setOf(one.id)).value()

                assertEquals(setOf(two.id), library.get(a)?.categoryIds)
            }
        }

    @Test
    fun `a shelf on both lists is taken off`() =
        runTest {
            withEnv {
                val one = shelves.create("One").value()
                library.add(testNewEntry("a", categoryIds = setOf(one.id)))

                shelves.assign(listOf(a), setOf(one.id), setOf(one.id)).value()

                assertEquals(emptySet(), library.get(a)?.categoryIds)
            }
        }

    @Test
    fun `filing the same titles again changes nothing and moves nothing`() =
        runTest {
            withEnv(startAt = 100L) {
                val shelf = shelves.create("Action").value()
                library.add(testNewEntry("a"))
                shelves.assign(listOf(a), setOf(shelf.id), emptySet())
                clock.advanceTo(900L)
                val ticks = db.watchLibraryTables()
                val before = ticks()

                val again = shelves.assign(listOf(a), setOf(shelf.id), emptySet()).value()
                val none = shelves.assign(listOf(a), emptySet(), emptySet()).value()
                val absent = shelves.assign(listOf(a), emptySet(), setOf("not-a-shelf")).value()

                assertEquals(0, again)
                assertEquals(0, none)
                assertEquals(0, absent)
                assertEquals(before, ticks())
                assertEquals(100L, library.get(a)?.updatedAtEpochMillis)
            }
        }

    @Test
    fun `a change of shelves moves the update time of the titles that changed and of no other`() =
        runTest {
            withEnv(startAt = 100L) {
                val shelf = shelves.create("Action").value()
                library.add(testNewEntry("a"))
                library.add(testNewEntry("b", categoryIds = setOf(shelf.id)))
                library.add(testNewEntry("c"))
                clock.advanceTo(500L)

                val changed = shelves.assign(listOf(a, b, c), setOf(shelf.id), emptySet()).value()

                assertEquals(2, changed)
                assertEquals(500L, library.get(a)?.updatedAtEpochMillis)
                assertEquals(100L, library.get(b)?.updatedAtEpochMillis)
                assertEquals(500L, library.get(c)?.updatedAtEpochMillis)
            }
        }

    @Test
    fun `pinning after filing leaves the update time where the filing put it`() =
        runTest {
            withEnv(startAt = 100L) {
                val shelf = shelves.create("Action").value()
                library.add(testNewEntry("a"))
                library.add(testNewEntry("b"))
                clock.advanceTo(500L)
                shelves.assign(listOf(a), setOf(shelf.id), emptySet())
                clock.advanceTo(900L)

                library.setPinned(listOf(a, b), true)

                assertEquals(500L, library.get(a)?.updatedAtEpochMillis)
                assertEquals(100L, library.get(b)?.updatedAtEpochMillis)
            }
        }

    @Test
    fun `a title that is not saved is skipped and a shelf that is gone is never filed into`() =
        runTest {
            withEnv {
                val shelf = shelves.create("Action").value()
                library.add(testNewEntry("a"))

                val changed = shelves.assign(listOf(gone, a), setOf(shelf.id, "not-a-shelf"), emptySet()).value()

                assertEquals(1, changed)
                assertEquals(setOf(shelf.id), library.get(a)?.categoryIds)
                assertEquals(1L, memberQueries.selectCounts().executeAsList().sumOf { it.titleCount })
                assertEquals(emptyList(), memberQueries.selectCategoryIdsFor("ext", "never-saved").executeAsList())
            }
        }

    @Test
    fun `a new member has no place in the order of the shelf and the others keep theirs`() =
        runTest {
            withEnv {
                val shelf = shelves.create("Mine").value()
                library.add(testNewEntry("a", categoryIds = setOf(shelf.id)))
                library.add(testNewEntry("b"))
                shelves.setOrder(shelf.id, listOf(a))

                shelves.assign(listOf(b), setOf(shelf.id), emptySet())

                val places = memberQueries.selectOrderedKeys(shelf.id).executeAsList().map { it.mangaId to it.position }
                assertEquals(listOf("a" to 0L, "b" to null), places)
            }
        }

    @Test
    fun `filing the same title twice in one call counts it once`() =
        runTest {
            withEnv {
                val shelf = shelves.create("Action").value()
                library.add(testNewEntry("a"))

                assertEquals(1, shelves.assign(listOf(a, a), setOf(shelf.id), emptySet()).value())
            }
        }

    @Test
    fun `the tri state tells none some and all for every shelf`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a"))
                library.add(testNewEntry("b"))
                val all = shelves.create("All").value()
                val some = shelves.create("Some").value()
                val none = shelves.create("None").value()
                shelves.assign(listOf(a, b), setOf(all.id), emptySet())
                shelves.assign(listOf(a), setOf(some.id), emptySet())

                val membership = shelves.membership(listOf(a, b)).value()

                assertEquals(
                    mapOf(all.id to CategoryMembership.All, some.id to CategoryMembership.Some, none.id to CategoryMembership.None),
                    membership,
                )
                assertEquals(listOf(all.id, some.id, none.id), membership.keys.toList())
            }
        }

    @Test
    fun `the tri state counts only saved titles`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a"))
                val shelf = shelves.create("Action").value()
                shelves.assign(listOf(a), setOf(shelf.id), emptySet())

                assertEquals(CategoryMembership.All, shelves.membership(listOf(a, gone)).value().getValue(shelf.id))
                assertEquals(CategoryMembership.None, shelves.membership(listOf(gone)).value().getValue(shelf.id))
                assertEquals(CategoryMembership.None, shelves.membership(emptyList()).value().getValue(shelf.id))
            }
        }

    @Test
    fun `the tri state of a repeated title counts it once`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a"))
                library.add(testNewEntry("b"))
                val shelf = shelves.create("Action").value()
                shelves.assign(listOf(a), setOf(shelf.id), emptySet())

                assertEquals(CategoryMembership.Some, shelves.membership(listOf(a, a, b)).value().getValue(shelf.id))
                assertEquals(CategoryMembership.All, shelves.membership(listOf(a, a)).value().getValue(shelf.id))
            }
        }

    @Test
    fun `the shelves of a title are watched and quiet for other changes`() =
        runTest {
            withEnv {
                val one = shelves.create("One").value()
                val two = shelves.create("Two").value()
                library.add(testNewEntry("a", known = 5))
                val seen = mutableListOf<Set<String>>()
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { shelves.observeShelves(a).collect { seen += it } }
                runCurrent()

                shelves.assign(listOf(a), setOf(one.id), emptySet())
                library.setPinned(listOf(a), true)
                marks.markRead(a, listOf("c1"))
                shelves.assign(listOf(a), setOf(two.id), emptySet())
                shelves.delete(one.id)
                runCurrent()

                assertEquals(listOf(emptySet(), setOf(one.id), setOf(one.id, two.id), setOf(two.id)), seen)
            }
        }

    @Test
    fun `the summaries list the shelves in rail order with how many titles are on each`() =
        runTest {
            withEnv {
                val one = shelves.create("One").value()
                val two = shelves.create("Two").value()
                library.add(testNewEntry("a", categoryIds = setOf(one.id, two.id)))
                library.add(testNewEntry("b", categoryIds = setOf(two.id)))
                library.add(testNewEntry("c"))

                val summaries = shelves.summaries.first()

                assertEquals(listOf(one.id to 1, two.id to 2), summaries.map { it.category.id to it.titleCount })
            }
        }

    @Test
    fun `the summaries follow every change of shelves titles and order`() =
        runTest {
            withEnv {
                val seen = mutableListOf<List<Pair<String, Int>>>()
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                    shelves.summaries.collect { list: List<CategorySummary> -> seen += list.map { it.category.name to it.titleCount } }
                }
                runCurrent()

                val one = shelves.create("One").value()
                val two = shelves.create("Two").value()
                library.add(testNewEntry("a"))
                shelves.assign(listOf(a), setOf(two.id), emptySet())
                shelves.reorder(listOf(two.id, one.id))
                library.remove(listOf(a))
                shelves.delete(one.id)
                runCurrent()

                val last = seen.last()
                assertEquals(listOf("Two" to 0), last)
                assertTrue(listOf("Two" to 1, "One" to 0) in seen, seen.toString())
            }
        }

    @Test
    fun `the count of titles on no shelf follows filing adding and removing`() =
        runTest {
            withEnv {
                val shelf = shelves.create("Action").value()
                val seen = mutableListOf<Int>()
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { shelves.uncategorizedCount.collect { seen += it } }
                runCurrent()

                library.add(testNewEntry("a"))
                library.add(testNewEntry("b"))
                shelves.assign(listOf(a), setOf(shelf.id), emptySet())
                shelves.assign(listOf(b), setOf(shelf.id), emptySet())
                shelves.assign(listOf(a, b), emptySet(), setOf(shelf.id))
                library.remove(listOf(a, b))
                runCurrent()

                assertEquals(listOf(0, 1, 2, 1, 0, 2, 0), seen)
            }
        }

    @Test
    fun `the shelf flows give empty answers and log once when the database is closed`() =
        runTest {
            withEnv {
                sqlite.close()

                assertEquals(emptyList(), shelves.summaries.first())
                assertEquals(1, log.entries.size)
                assertEquals(0, shelves.uncategorizedCount.first())
                assertEquals(2, log.entries.size)
                assertEquals(emptySet(), shelves.observeShelves(c).first())
                assertEquals(3, log.entries.size)
            }
        }
}
