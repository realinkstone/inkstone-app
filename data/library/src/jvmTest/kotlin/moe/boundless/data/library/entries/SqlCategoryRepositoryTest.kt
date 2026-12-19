package moe.boundless.data.library.entries

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.CategoryNames
import moe.boundless.core.model.library.CategoryOptions
import moe.boundless.core.model.library.CategorySortMode
import moe.boundless.data.testing.testNewEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Creating, renaming, deleting, arranging and configuring shelves. Ports of `category_store` (create trims, empty and duplicate
 * names refused, rename, delete, reorder stamps only the shelves that move) and of the local field tests (options never move
 * the update time, reorder and rename keep every option).
 */
class SqlCategoryRepositoryTest {
    private val a = SeriesRef("ext", "a")
    private val b = SeriesRef("ext", "b")
    private val c = SeriesRef("ext", "c")

    @Test
    fun `creating a shelf trims the name and puts it at the end of the rail with the default options`() =
        runTest {
            withEnv(startAt = 4_000L) {
                val first = shelves.create("  Reading ").value()
                val second = shelves.create("Plan to read").value()

                assertEquals("Reading", first.name)
                assertEquals(0, first.sortOrder)
                assertEquals(1, second.sortOrder)
                assertEquals(4_000L, first.updatedAtEpochMillis)
                assertEquals(true, first.trackUpdates)
                assertEquals(CategorySortMode.LibraryDefault, first.sortMode)
                assertEquals(false, first.sortDescending)
                assertEquals(true, first.showInLibrary)
                assertEquals("reading", shelfQueries.selectById(first.id).executeAsOne().nameKey)
            }
        }

    @Test
    fun `a new shelf goes after the last place even when places have gaps`() =
        runTest {
            withEnv {
                shelves.create("One")
                val two = shelves.create("Two").value()
                shelves.create("Three")
                shelves.delete(two.id)

                assertEquals(3, shelves.create("Four").value().sortOrder)
            }
        }

    @Test
    fun `shelf ids are unique uuids by default`() =
        runTest {
            withEnv {
                val own = SqlCategoryRepository(db.database, dispatchers, log, clock)

                val ids = (1..20).map { own.create("Shelf $it").value().id }

                assertEquals(20, ids.toSet().size)
                val uuid = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
                assertTrue(ids.all { uuid.matches(it) }, ids.toString())
            }
        }

    @Test
    fun `an empty name is refused with the sentence of the Flutter store and writes nothing`() =
        runTest {
            withEnv {
                val refused = shelves.create("   ")

                assertEquals(AppError.InvalidInput(CategoryNames.EMPTY_MESSAGE), refused.error())
                assertEquals("Category name cannot be empty", refused.error().message)
                assertEquals(0, shelfQueries.selectAll().executeAsList().size)
            }
        }

    @Test
    fun `a name another shelf has is refused ignoring case and spacing`() =
        runTest {
            withEnv {
                shelves.create("Action")

                val refused = shelves.create(" action ")

                assertEquals(AppError.InvalidInput("A category named \"action\" already exists"), refused.error())
                assertEquals(1, shelfQueries.selectAll().executeAsList().size)
                assertEquals(AppError.InvalidInput("A category named \"ACTION\" already exists"), shelves.create("ACTION").error())
            }
        }

    @Test
    fun `a refusal is not a storage failure and is not logged`() =
        runTest {
            withEnv {
                shelves.create("Action")

                assertIs<AppError.InvalidInput>(shelves.create("action").error())
                assertIs<AppError.InvalidInput>(shelves.create("").error())

                assertTrue(log.entries.isEmpty())
            }
        }

    @Test
    fun `renaming a shelf trims the name and moves its update time`() =
        runTest {
            withEnv(startAt = 100L) {
                val shelf = shelves.create("Old").value()
                clock.advanceTo(900L)

                val renamed = shelves.rename(shelf.id, "  New name ").value()

                assertEquals("New name", renamed.name)
                assertEquals(900L, renamed.updatedAtEpochMillis)
                assertEquals("new name", shelfQueries.selectById(shelf.id).executeAsOne().nameKey)
            }
        }

    @Test
    fun `renaming a shelf to its own name is allowed and so is a change of case`() =
        runTest {
            withEnv {
                val shelf = shelves.create("Action").value()

                assertEquals("Action", shelves.rename(shelf.id, "Action").value().name)
                assertEquals("ACTION", shelves.rename(shelf.id, " ACTION ").value().name)
                assertEquals("action", shelves.rename(shelf.id, "action").value().name)
            }
        }

    @Test
    fun `renaming to the name of another shelf or to nothing is refused`() =
        runTest {
            withEnv {
                val action = shelves.create("Action").value()
                shelves.create("Drama")

                assertEquals(AppError.InvalidInput("A category named \"drama\" already exists"), shelves.rename(action.id, "drama").error())
                assertEquals(AppError.InvalidInput(CategoryNames.EMPTY_MESSAGE), shelves.rename(action.id, "  ").error())
                assertEquals("Action", shelfQueries.selectById(action.id).executeAsOne().name)
            }
        }

    @Test
    fun `renaming a shelf that is gone says it is gone`() =
        runTest {
            withEnv {
                assertEquals(AppError.NotFound("That category is gone."), shelves.rename("missing", "Name").error())
            }
        }

    @Test
    fun `renaming keeps the options of the shelf`() =
        runTest {
            withEnv {
                val shelf = shelves.create("A").value()
                val options = CategoryOptions(false, CategorySortMode.UnreadCount, true, false)
                shelves.setOptions(shelf.id, options)

                val renamed = shelves.rename(shelf.id, "A2").value()

                assertEquals(false, renamed.trackUpdates)
                assertEquals(CategorySortMode.UnreadCount, renamed.sortMode)
                assertEquals(true, renamed.sortDescending)
                assertEquals(false, renamed.showInLibrary)
            }
        }

    @Test
    fun `deleting a shelf strips it from every title and the titles stay saved`() =
        runTest {
            withEnv {
                val shelf = shelves.create("Action").value()
                val other = shelves.create("Drama").value()
                library.add(testNewEntry("a", categoryIds = setOf(shelf.id, other.id)))
                library.add(testNewEntry("b", categoryIds = setOf(shelf.id)))

                shelves.delete(shelf.id).value()

                assertEquals(setOf(other.id), library.get(a)?.categoryIds)
                assertEquals(emptySet(), library.get(b)?.categoryIds)
                assertEquals(2L, entryQueries.countAll().executeAsOne())
                assertNull(shelfQueries.selectById(shelf.id).executeAsOneOrNull())
                assertEquals(1L, memberQueries.selectCounts().executeAsList().sumOf { it.titleCount })
            }
        }

    @Test
    fun `deleting a shelf moves the update time of its titles and of no other`() =
        runTest {
            withEnv(startAt = 100L) {
                val shelf = shelves.create("Action").value()
                library.add(testNewEntry("a", categoryIds = setOf(shelf.id)))
                library.add(testNewEntry("b"))
                clock.advanceTo(900L)

                shelves.delete(shelf.id)

                assertEquals(900L, library.get(a)?.updatedAtEpochMillis)
                assertEquals(100L, library.get(b)?.updatedAtEpochMillis)
            }
        }

    @Test
    fun `deleting a shelf that is not there succeeds and changes nothing`() =
        runTest {
            withEnv {
                val shelf = shelves.create("Action").value()

                shelves.delete("missing").value()

                assertEquals(listOf(shelf.id), shelfQueries.selectAll().executeAsList().map { it.id })
            }
        }

    @Test
    fun `arranging the shelves puts the listed ones first and keeps the others after them in their place`() =
        runTest {
            withEnv {
                val one = shelves.create("One").value()
                val two = shelves.create("Two").value()
                val three = shelves.create("Three").value()
                val four = shelves.create("Four").value()

                shelves.reorder(listOf(three.id, one.id)).value()

                val rail = shelfQueries.selectAll().executeAsList()
                assertEquals(listOf(three.id, one.id, two.id, four.id), rail.map { it.id })
                assertEquals(listOf(0L, 1L, 2L, 3L), rail.map { it.sortOrder })
            }
        }

    @Test
    fun `arranging ignores unknown ids and repeats`() =
        runTest {
            withEnv {
                val one = shelves.create("One").value()
                val two = shelves.create("Two").value()

                shelves.reorder(listOf("missing", two.id, two.id, "gone")).value()

                assertEquals(listOf(two.id, one.id), shelfQueries.selectAll().executeAsList().map { it.id })
            }
        }

    @Test
    fun `arranging moves the update time of the shelves that moved and of no other`() =
        runTest {
            withEnv(startAt = 100L) {
                val one = shelves.create("One").value()
                val two = shelves.create("Two").value()
                val three = shelves.create("Three").value()
                clock.advanceTo(900L)

                shelves.reorder(listOf(one.id, three.id, two.id)).value()

                val stamps = shelfQueries.selectAll().executeAsList().associate { it.id to it.updatedAtEpochMillis }
                assertEquals(100L, stamps.getValue(one.id))
                assertEquals(900L, stamps.getValue(two.id))
                assertEquals(900L, stamps.getValue(three.id))
            }
        }

    @Test
    fun `arranging into the order it already has writes nothing`() =
        runTest {
            withEnv(startAt = 100L) {
                val one = shelves.create("One").value()
                val two = shelves.create("Two").value()
                clock.advanceTo(900L)
                val ticks = db.watchLibraryTables()
                val before = ticks()

                shelves.reorder(listOf(one.id, two.id)).value()

                assertEquals(before, ticks())
                assertEquals(listOf(100L, 100L), shelfQueries.selectAll().executeAsList().map { it.updatedAtEpochMillis })
            }
        }

    @Test
    fun `arranging and renaming keep every option of every shelf`() =
        runTest {
            withEnv {
                val one = shelves.create("One").value()
                val two = shelves.create("Two").value()
                val options = CategoryOptions(false, CategorySortMode.ReadingProgress, true, false)
                shelves.setOptions(one.id, options)
                shelves.setOptions(two.id, options)

                shelves.reorder(listOf(two.id, one.id))
                shelves.rename(one.id, "One 2")

                for (row in shelfQueries.selectAll().executeAsList()) {
                    assertEquals(0L, row.trackUpdates)
                    assertEquals("readingProgress", row.sortMode)
                    assertEquals(1L, row.sortDescending)
                    assertEquals(0L, row.showInLibrary)
                }
            }
        }

    @Test
    fun `the options of a shelf round trip and never move its update time`() =
        runTest {
            withEnv(startAt = 100L) {
                val shelf = shelves.create("Local").value()
                clock.advanceTo(900L)

                shelves
                    .setOptions(
                        shelf.id,
                        CategoryOptions(trackUpdates = false, CategorySortMode.Title, sortDescending = true, showInLibrary = false),
                    ).value()

                val summary = onlyShelf()
                assertEquals(false, summary.trackUpdates)
                assertEquals(CategorySortMode.Title, summary.sortMode)
                assertEquals(true, summary.sortDescending)
                assertEquals(false, summary.showInLibrary)
                assertEquals(100L, summary.updatedAtEpochMillis)
            }
        }

    @Test
    fun `a sort mode this build does not know reads as the library sort`() =
        runTest {
            withEnv {
                shelves.create("From the future").value()
                sql("UPDATE libraryCategoryEntity SET sortMode = 'somethingFromTheFuture'")

                assertEquals(CategorySortMode.LibraryDefault, onlyShelf().sortMode)
            }
        }

    @Test
    fun `a stored custom order mode is kept`() =
        runTest {
            withEnv {
                val shelf = shelves.create("Mine").value()

                shelves.setOptions(shelf.id, CategoryOptions(true, CategorySortMode.CustomOrder, false, true))

                assertEquals("customOrder", shelfQueries.selectById(shelf.id).executeAsOne().sortMode)
                assertEquals(CategorySortMode.CustomOrder, onlyShelf().sortMode)
            }
        }

    @Test
    fun `setting the options of a shelf that is gone changes nothing`() =
        runTest {
            withEnv {
                val shelf = shelves.create("Real").value()

                shelves.setOptions("missing", CategoryOptions(false, CategorySortMode.Title, true, false)).value()

                assertEquals(1L, shelfQueries.selectById(shelf.id).executeAsOne().trackUpdates)
            }
        }

    @Test
    fun `the order of a shelf gives its members the places 0 and up and the rest none`() =
        runTest {
            withEnv {
                val shelf = shelves.create("Mine").value()
                for (id in listOf("a", "b", "c")) library.add(testNewEntry(id, categoryIds = setOf(shelf.id)))

                shelves.setOrder(shelf.id, listOf(c, a)).value()

                val places = memberQueries.selectOrderedKeys(shelf.id).executeAsList().map { it.mangaId to it.position }
                assertEquals(listOf("c" to 0L, "a" to 1L, "b" to null), places)
            }
        }

    @Test
    fun `the order of a shelf ignores titles that are not on it and repeats`() =
        runTest {
            withEnv {
                val shelf = shelves.create("Mine").value()
                library.add(testNewEntry("a", categoryIds = setOf(shelf.id)))
                library.add(testNewEntry("b", categoryIds = setOf(shelf.id)))
                library.add(testNewEntry("elsewhere"))

                shelves.setOrder(shelf.id, listOf(SeriesRef("ext", "elsewhere"), b, SeriesRef("ext", "never"), b, a)).value()

                val places = memberQueries.selectOrderedKeys(shelf.id).executeAsList().map { it.mangaId to it.position }
                assertEquals(listOf("b" to 0L, "a" to 1L), places)
                assertEquals(emptySet(), library.get(SeriesRef("ext", "elsewhere"))?.categoryIds)
            }
        }

    @Test
    fun `a new order replaces the old one and an empty order clears it`() =
        runTest {
            withEnv {
                val shelf = shelves.create("Mine").value()
                for (id in listOf("a", "b")) library.add(testNewEntry(id, categoryIds = setOf(shelf.id)))
                shelves.setOrder(shelf.id, listOf(a, b))

                shelves.setOrder(shelf.id, listOf(b))
                assertEquals(
                    listOf("b" to 0L, "a" to null),
                    memberQueries.selectOrderedKeys(shelf.id).executeAsList().map {
                        it.mangaId to
                            it.position
                    },
                )

                shelves.setOrder(shelf.id, emptyList())
                assertEquals(listOf(null, null), memberQueries.selectOrderedKeys(shelf.id).executeAsList().map { it.position })
            }
        }

    @Test
    fun `the order of a shelf is local only and moves no update time`() =
        runTest {
            withEnv(startAt = 100L) {
                val shelf = shelves.create("Mine").value()
                library.add(testNewEntry("a", categoryIds = setOf(shelf.id)))
                clock.advanceTo(900L)

                shelves.setOrder(shelf.id, listOf(a))

                assertEquals(100L, onlyShelf().updatedAtEpochMillis)
                assertEquals(100L, library.get(a)?.updatedAtEpochMillis)
            }
        }

    @Test
    fun `the order of a shelf survives a backup style round trip of the options`() =
        runTest {
            withEnv {
                val shelf = shelves.create("Reading").value()
                for (id in listOf("1", "2")) library.add(testNewEntry(id, sourceId = "demo", categoryIds = setOf(shelf.id)))
                val options = CategoryOptions(false, CategorySortMode.ReadingProgress, true, false)

                shelves.setOptions(shelf.id, options)
                shelves.setOrder(shelf.id, listOf(SeriesRef("demo", "1"), SeriesRef("demo", "2")))

                val read = onlyShelf()
                assertEquals(CategorySortMode.ReadingProgress, read.sortMode)
                assertEquals(true, read.sortDescending)
                assertEquals(false, read.showInLibrary)
                assertEquals(false, read.trackUpdates)
                assertEquals(listOf("1", "2"), memberQueries.selectOrderedKeys(shelf.id).executeAsList().map { it.mangaId })
            }
        }
}
