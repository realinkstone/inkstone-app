package moe.boundless.feature.library.categories

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import moe.boundless.core.common.AppError
import moe.boundless.core.model.library.CategoryNames
import moe.boundless.core.model.library.CategoryOptions
import moe.boundless.core.model.library.CategorySortMode
import moe.boundless.core.model.library.CategorySummary
import moe.boundless.feature.library.CategoriesEvent
import moe.boundless.feature.library.screen.runScreenTest
import moe.boundless.feature.library.screen.seriesOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CategoriesViewModelTest {
    private suspend fun CategoriesFixture.summaries(): List<CategorySummary> = library.summaries.first()

    private suspend fun CategoriesFixture.order(): List<String> = summaries().map { it.category.id }

    @Test
    fun `the screen waits for the stores and then lists the shelves with their counts`() =
        runScreenTest { dispatcher ->
            val f = CategoriesFixture(dispatcher)
            val a = f.shelf("Reading Now")
            val b = f.shelf("Favorites")
            f.shelf("Later")
            f.title("m0", a.id, b.id)
            f.title("m1", a.id)
            f.title("m2", a.id)
            f.title("loose")
            assertFalse(f.manageState.isLoaded)

            f.settle()

            assertTrue(f.manageState.isLoaded)
            assertEquals(listOf("Reading Now", "Favorites", "Later"), f.manageState.categories.map { it.name })
            assertEquals(listOf(3, 1, 0), f.manageState.categories.map { it.titleCount })
            assertEquals(1, f.manageState.uncategorizedCount)
            assertTrue(f.manageState.showAllTab)
        }

    @Test
    fun `Create adds a shelf at the end and a refusal is the input error with the sentence of the store`() =
        runScreenTest { dispatcher ->
            val f = CategoriesFixture(dispatcher)
            f.shelf("Favorites")
            f.settle()

            f.send(CategoriesEvent.Create("  Later  "))
            assertEquals(listOf("Favorites", "Later"), f.manageState.categories.map { it.name })
            assertNull(f.manageState.inputError)

            f.send(CategoriesEvent.Create("later"))
            assertEquals(CategoryNames.duplicateMessage("later"), f.manageState.inputError)
            assertEquals("A category named \"later\" already exists", f.manageState.inputError)
            assertEquals(2, f.manageState.categories.size)

            f.send(CategoriesEvent.ClearInputError)
            assertNull(f.manageState.inputError)

            f.send(CategoriesEvent.Create("   "))
            assertEquals(CategoryNames.EMPTY_MESSAGE, f.manageState.inputError)

            f.send(CategoriesEvent.Create("Fresh"))
            assertNull(f.manageState.inputError)
            assertEquals(3, f.manageState.categories.size)
        }

    @Test
    fun `Rename keeps a duplicate name out and allows the own name of the shelf again`() =
        runScreenTest { dispatcher ->
            val f = CategoriesFixture(dispatcher)
            val a = f.shelf("Reading Now")
            f.shelf("Favorites")
            f.settle()

            f.send(CategoriesEvent.Rename(a.id, "favorites"))
            assertEquals("A category named \"favorites\" already exists", f.manageState.inputError)
            assertEquals(
                "Reading Now",
                f.manageState.categories
                    .first()
                    .name,
            )

            f.send(CategoriesEvent.Rename(a.id, "Reading Now"))
            assertNull(f.manageState.inputError)

            f.send(CategoriesEvent.Rename(a.id, "Reading"))
            assertEquals(
                "Reading",
                f.manageState.categories
                    .first()
                    .name,
            )
        }

    @Test
    fun `Delete removes the shelf and its titles stay saved`() =
        runScreenTest { dispatcher ->
            val f = CategoriesFixture(dispatcher)
            val a = f.shelf("Reading Now")
            f.shelf("Later")
            f.title("m0", a.id)
            f.settle()

            f.send(CategoriesEvent.Delete(a.id))

            assertEquals(listOf("Later"), f.manageState.categories.map { it.name })
            assertEquals(1, f.manageState.uncategorizedCount)
            assertEquals(
                "m0",
                f.library
                    .get(seriesOf("m0"))
                    ?.series
                    ?.mangaId,
            )
        }

    @Test
    fun `Reorder sets the whole rail order for a drag and for Move Up and Move Down`() =
        runScreenTest { dispatcher ->
            val f = CategoriesFixture(dispatcher)
            val a = f.shelf("Reading Now")
            val b = f.shelf("Favorites")
            val c = f.shelf("Later")
            f.settle()

            f.send(CategoriesEvent.Reorder(listOf(b.id, a.id, c.id)))
            assertEquals(listOf(b.id, a.id, c.id), f.order())
            assertEquals(listOf("Favorites", "Reading Now", "Later"), f.manageState.categories.map { it.name })

            f.send(CategoriesEvent.Reorder(listOf(b.id, c.id, a.id)))
            assertEquals(listOf(b.id, c.id, a.id), f.order())
        }

    @Test
    fun `the options of a shelf are written one at a time without undoing each other`() =
        runScreenTest { dispatcher ->
            val f = CategoriesFixture(dispatcher)
            val a = f.shelf("Reading Now")
            f.settle()

            f.manage.onEvent(CategoriesEvent.SetTrackUpdates(a.id, enabled = false))
            f.manage.onEvent(CategoriesEvent.SetShowInLibrary(a.id, shown = false))
            f.manage.onEvent(CategoriesEvent.SetSort(a.id, CategorySortMode.UnreadCount, descending = true))
            f.settle()

            val row = f.manageState.categories.single()
            assertFalse(row.trackUpdates)
            assertFalse(row.showInLibrary)
            assertEquals(CategorySortMode.UnreadCount, row.sortMode)
            assertTrue(row.sortDescending)
            assertEquals(3, f.categories.optionWrites.size)
        }

    @Test
    fun `an option that is already set writes nothing and an unknown shelf is left alone`() =
        runScreenTest { dispatcher ->
            val f = CategoriesFixture(dispatcher)
            val a = f.shelf("Reading Now")
            f.settle()

            f.send(CategoriesEvent.SetTrackUpdates(a.id, enabled = true))
            f.send(CategoriesEvent.SetShowInLibrary("gone", shown = false))

            assertTrue(f.categories.optionWrites.isEmpty())
            assertNull(f.manageState.inputError)
            assertNull(f.manageState.message)
        }

    @Test
    fun `the sort of a shelf drops a direction that means nothing`() =
        runScreenTest { dispatcher ->
            val f = CategoriesFixture(dispatcher)
            val a = f.shelf("Reading Now")
            f.settle()

            f.send(CategoriesEvent.SetSort(a.id, CategorySortMode.Random, descending = true))
            assertEquals(
                CategorySortMode.Random,
                f.manageState.categories
                    .single()
                    .sortMode,
            )
            assertFalse(
                f.manageState.categories
                    .single()
                    .sortDescending,
            )

            f.send(CategoriesEvent.SetSort(a.id, CategorySortMode.Title, descending = true))
            assertTrue(
                f.manageState.categories
                    .single()
                    .sortDescending,
            )

            f.send(CategoriesEvent.SetSort(a.id, CategorySortMode.LibraryDefault, descending = true))
            assertEquals(
                CategorySortMode.LibraryDefault,
                f.manageState.categories
                    .single()
                    .sortMode,
            )
            assertFalse(
                f.manageState.categories
                    .single()
                    .sortDescending,
            )
        }

    @Test
    fun `custom order is ignored unless the shelf already has it`() =
        runScreenTest { dispatcher ->
            val f = CategoriesFixture(dispatcher)
            val plain = f.shelf("Plain")
            val imported = f.shelf("Imported")
            f.library.setOptions(
                imported.id,
                CategoryOptions(
                    true,
                    CategorySortMode.CustomOrder,
                    sortDescending = false,
                    showInLibrary = true,
                ),
            )
            f.settle()

            f.send(CategoriesEvent.SetSort(plain.id, CategorySortMode.CustomOrder, descending = false))
            assertEquals(CategorySortMode.LibraryDefault, f.manageState.categories[0].sortMode)
            assertTrue(f.categories.optionWrites.isEmpty())

            f.send(CategoriesEvent.SetSort(imported.id, CategorySortMode.CustomOrder, descending = true))
            assertEquals(CategorySortMode.CustomOrder, f.manageState.categories[1].sortMode)
            assertFalse(f.manageState.categories[1].sortDescending)

            f.send(CategoriesEvent.SetSort(imported.id, CategorySortMode.Title, descending = false))
            assertEquals(CategorySortMode.Title, f.manageState.categories[1].sortMode)
            assertTrue(CategorySortMode.CustomOrder !in CategorySortMode.offered)
        }

    @Test
    fun `the All row turns the All tab on and off`() =
        runScreenTest { dispatcher ->
            val f = CategoriesFixture(dispatcher)
            f.settle()
            assertTrue(f.manageState.showAllTab)

            f.send(CategoriesEvent.SetShowAllTab(shown = false))
            assertFalse(f.manageState.showAllTab)
            assertFalse(
                f.preferences.settings
                    .first()
                    .showAllTab,
            )

            f.send(CategoriesEvent.SetShowAllTab(shown = true))
            assertTrue(f.manageState.showAllTab)
        }

    @Test
    fun `hiding several shelves and showing one again is one event each`() =
        runScreenTest { dispatcher ->
            val f = CategoriesFixture(dispatcher)
            f.shelf("Reading Now")
            val b = f.shelf("Favorites")
            val c = f.shelf("Later")
            f.settle()

            f.send(CategoriesEvent.SetShowInLibrary(b.id, shown = false))
            f.send(CategoriesEvent.SetShowInLibrary(c.id, shown = false))
            assertEquals(listOf(true, false, false), f.manageState.categories.map { it.showInLibrary })

            f.send(CategoriesEvent.SetShowInLibrary(b.id, shown = true))
            assertEquals(listOf(true, true, false), f.manageState.categories.map { it.showInLibrary })
        }

    @Test
    fun `a write that fails is an error message that MessageShown clears by id`() =
        runScreenTest { dispatcher ->
            val f = CategoriesFixture(dispatcher)
            val a = f.shelf("Reading Now")
            f.settle()
            f.library.failWith = AppError.Storage("The shelves could not be saved.")

            f.send(CategoriesEvent.Delete(a.id))

            val message = f.manageState.message
            assertEquals("The shelves could not be saved.", message?.text)
            assertEquals(true, message?.isError)
            assertNull(f.manageState.inputError)
            assertEquals(1, f.manageState.categories.size)

            f.send(CategoriesEvent.MessageShown((message?.id ?: 0) + 1))
            assertEquals(message, f.manageState.message)
            f.send(CategoriesEvent.MessageShown(message?.id ?: 0))
            assertNull(f.manageState.message)
        }

    @Test
    fun `a write finishes when the screen goes away and tells nobody`() =
        runScreenTest { dispatcher ->
            val f = CategoriesFixture(dispatcher)
            f.settle()
            val gate = CompletableDeferred<Unit>()
            f.categories.hold = gate
            f.manage.onEvent(CategoriesEvent.Create("Held"))
            f.manage.onEvent(CategoriesEvent.Create("Held"))
            f.settle()

            f.clear()
            gate.complete(Unit)
            f.settle()

            assertEquals(listOf("Held"), f.summaries().map { it.category.name })
            assertNull(f.manageState.inputError)
            assertNull(f.manageState.message)
        }
}
