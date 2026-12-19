package moe.boundless.feature.library.categories

import kotlinx.coroutines.CompletableDeferred
import moe.boundless.core.common.AppError
import moe.boundless.core.common.ErrorKind
import moe.boundless.core.model.library.CategoryMembership
import moe.boundless.feature.library.CategoryAssignEvent
import moe.boundless.feature.library.screen.runScreenTest
import moe.boundless.feature.library.screen.seriesOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CategoryAssignViewModelTest {
    private val both = listOf(seriesOf("t1"), seriesOf("t2"))

    private suspend fun CategoriesFixture.threeShelves(): Triple<String, String, String> {
        val all = shelf("All of them").id
        val some = shelf("Some of them").id
        val none = shelf("None of them").id
        title("t1", all, some)
        title("t2", all)
        return Triple(all, some, none)
    }

    @Test
    fun `each shelf is a row with none some or all of the titles on it`() =
        runScreenTest { dispatcher ->
            val f = CategoriesFixture(dispatcher)
            val (all, some, none) = f.threeShelves()
            val sheet = f.assign(both)
            assertFalse(sheet.current.isLoaded)

            f.settle()

            assertTrue(sheet.current.isLoaded)
            assertEquals(2, sheet.current.titleCount)
            assertEquals(listOf(all, some, none), sheet.current.rows.map { it.id })
            assertEquals(
                listOf(CategoryMembership.All, CategoryMembership.Some, CategoryMembership.None),
                sheet.current.rows.map { it.membership },
            )
            assertTrue(sheet.current.rows.all { it.target == null })
            assertEquals(listOf("All of them", "Some of them", "None of them"), sheet.current.rows.map { it.name })
        }

    @Test
    fun `tapping makes none or some into all and all into none and a repeat of the shown state is no change`() =
        runScreenTest { dispatcher ->
            val f = CategoriesFixture(dispatcher)
            val (all, some, none) = f.threeShelves()
            val sheet = f.assign(both)
            f.settle()

            fun target(id: String) =
                sheet.current.rows
                    .first { it.id == id }
                    .target

            f.send(sheet, CategoryAssignEvent.Toggle(none))
            assertEquals(true, target(none))
            f.send(sheet, CategoryAssignEvent.Toggle(none))
            assertNull(target(none))

            f.send(sheet, CategoryAssignEvent.Toggle(all))
            assertEquals(false, target(all))
            f.send(sheet, CategoryAssignEvent.Toggle(all))
            assertNull(target(all))

            f.send(sheet, CategoryAssignEvent.Toggle(some))
            assertEquals(true, target(some))
            f.send(sheet, CategoryAssignEvent.Toggle(some))
            assertEquals(false, target(some))
            f.send(sheet, CategoryAssignEvent.Toggle(some))
            assertEquals(true, target(some))

            f.send(sheet, CategoryAssignEvent.Toggle("gone"))
            assertEquals(3, sheet.current.rows.size)
        }

    @Test
    fun `Save files and unfiles in one call and a row not tapped is left as it is`() =
        runScreenTest { dispatcher ->
            val f = CategoriesFixture(dispatcher)
            val (all, some, none) = f.threeShelves()
            val sheet = f.assign(both)
            f.settle()
            f.send(sheet, CategoryAssignEvent.Toggle(all))
            f.send(sheet, CategoryAssignEvent.Toggle(some))

            f.send(sheet, CategoryAssignEvent.Save)

            assertTrue(sheet.current.done)
            assertFalse(sheet.current.isSaving)
            assertNull(sheet.current.error)
            assertEquals(1, f.categories.assigns.size)
            assertEquals(Triple(both, setOf(some), setOf(all)), f.categories.assigns.single())
            assertEquals(setOf(some), f.library.get(seriesOf("t1"))?.categoryIds)
            assertEquals(setOf(some), f.library.get(seriesOf("t2"))?.categoryIds)
            assertTrue(
                none !in
                    f.library
                        .get(seriesOf("t1"))
                        ?.categoryIds
                        .orEmpty(),
            )
        }

    @Test
    fun `Save with nothing tapped closes the sheet without a call`() =
        runScreenTest { dispatcher ->
            val f = CategoriesFixture(dispatcher)
            f.threeShelves()
            val sheet = f.assign(both)
            f.settle()

            f.send(sheet, CategoryAssignEvent.Save)

            assertTrue(sheet.current.done)
            assertTrue(f.categories.assigns.isEmpty())
        }

    @Test
    fun `a failing Save keeps the sheet with the error and a second Save can succeed`() =
        runScreenTest { dispatcher ->
            val f = CategoriesFixture(dispatcher)
            val (_, _, none) = f.threeShelves()
            val sheet = f.assign(both)
            f.settle()
            f.send(sheet, CategoryAssignEvent.Toggle(none))
            f.library.failWith = AppError.Storage("The shelves could not be saved.")

            f.send(sheet, CategoryAssignEvent.Save)

            assertFalse(sheet.current.done)
            assertFalse(sheet.current.isSaving)
            assertEquals("The shelves could not be saved.", sheet.current.error?.message)
            assertEquals(ErrorKind.Storage, sheet.current.error?.kind)
            assertEquals(
                true,
                sheet.current.rows
                    .first { it.id == none }
                    .target,
            )

            f.library.failWith = null
            f.send(sheet, CategoryAssignEvent.Save)
            assertTrue(sheet.current.done)
            assertNull(sheet.current.error)
        }

    @Test
    fun `CreateAndTick makes a shelf and ticks it and a refusal is the input error`() =
        runScreenTest { dispatcher ->
            val f = CategoriesFixture(dispatcher)
            f.threeShelves()
            val sheet = f.assign(both)
            f.settle()

            f.send(sheet, CategoryAssignEvent.CreateAndTick("Fresh"))
            val fresh = sheet.current.rows.last()
            assertEquals("Fresh", fresh.name)
            assertEquals(CategoryMembership.None, fresh.membership)
            assertEquals(true, fresh.target)
            assertNull(sheet.current.inputError)

            f.send(sheet, CategoryAssignEvent.CreateAndTick("fresh"))
            assertEquals("A category named \"fresh\" already exists", sheet.current.inputError)
            assertEquals(4, sheet.current.rows.size)
            f.send(sheet, CategoryAssignEvent.ClearInputError)
            assertNull(sheet.current.inputError)

            f.send(sheet, CategoryAssignEvent.CreateAndTick("  "))
            assertEquals("Category name cannot be empty", sheet.current.inputError)

            f.send(sheet, CategoryAssignEvent.Save)
            assertTrue(sheet.current.done)
            assertEquals(
                setOf(fresh.id),
                f.categories.assigns
                    .single()
                    .second,
            )
            assertTrue(
                fresh.id in
                    f.library
                        .get(seriesOf("t1"))
                        ?.categoryIds
                        .orEmpty(),
            )
        }

    @Test
    fun `a title that is not saved is skipped and a repeated title counts once`() =
        runScreenTest { dispatcher ->
            val f = CategoriesFixture(dispatcher)
            val shelf = f.shelf("Shelf")
            f.title("saved")
            val sheet = f.assign(listOf(seriesOf("saved"), seriesOf("unsaved"), seriesOf("saved")))
            f.settle()
            assertEquals(2, sheet.current.titleCount)

            f.send(sheet, CategoryAssignEvent.Toggle(shelf.id))
            f.send(sheet, CategoryAssignEvent.Save)

            assertTrue(sheet.current.done)
            assertEquals(setOf(shelf.id), f.library.get(seriesOf("saved"))?.categoryIds)
            assertNull(f.library.get(seriesOf("unsaved")))
        }

    @Test
    fun `a membership that cannot be read is an error on the sheet`() =
        runScreenTest { dispatcher ->
            val f = CategoriesFixture(dispatcher)
            f.threeShelves()
            f.categories.membershipFailure = AppError.Storage("Cannot read the shelves.")
            val sheet = f.assign(both)

            f.settle()

            assertTrue(sheet.current.isLoaded)
            assertEquals("Cannot read the shelves.", sheet.current.error?.message)
        }

    @Test
    fun `Save finishes when the sheet goes away`() =
        runScreenTest { dispatcher ->
            val f = CategoriesFixture(dispatcher)
            val (_, _, none) = f.threeShelves()
            val sheet = f.assign(both)
            f.settle()
            f.send(sheet, CategoryAssignEvent.Toggle(none))
            val gate = CompletableDeferred<Unit>()
            f.categories.hold = gate
            sheet.onEvent(CategoryAssignEvent.Save)
            f.settle()
            assertTrue(sheet.current.isSaving)

            f.clear()
            gate.complete(Unit)
            f.settle()

            assertTrue(
                none in
                    f.library
                        .get(seriesOf("t1"))
                        ?.categoryIds
                        .orEmpty(),
            )
            assertTrue(sheet.current.isSaving)
            assertFalse(sheet.current.done)
        }

    @Test
    fun `taps are ignored while the save runs`() =
        runScreenTest { dispatcher ->
            val f = CategoriesFixture(dispatcher)
            val (_, _, none) = f.threeShelves()
            val sheet = f.assign(both)
            f.settle()
            f.send(sheet, CategoryAssignEvent.Toggle(none))
            val gate = CompletableDeferred<Unit>()
            f.categories.hold = gate
            sheet.onEvent(CategoryAssignEvent.Save)
            f.settle()

            f.send(sheet, CategoryAssignEvent.Toggle(none))
            f.send(sheet, CategoryAssignEvent.Save)
            gate.complete(Unit)
            f.settle()

            assertEquals(1, f.categories.assigns.size)
            assertEquals(
                true,
                sheet.current.rows
                    .first { it.id == none }
                    .target,
            )
            assertTrue(sheet.current.done)
        }
}
