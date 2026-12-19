package moe.boundless.ui.app.library

import moe.boundless.core.model.library.CategorySortMode
import moe.boundless.feature.library.CategoryRow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CategoriesRulesTest {
    private fun row(
        id: String = "a",
        name: String = "Isekai",
        count: Int = 3,
        track: Boolean = true,
        show: Boolean = true,
        mode: CategorySortMode = CategorySortMode.LibraryDefault,
        descending: Boolean = false,
    ) = CategoryRow(id, name, count, track, mode, descending, show)

    @Test
    fun `a plain shelf has only its count to say`() {
        assertEquals(RowStatus(3, hidden = false, notChecked = false), CategoriesRules.statusOf(row()))
    }

    @Test
    fun `a hidden shelf says hidden`() {
        assertEquals(RowStatus(3, hidden = true, notChecked = false), CategoriesRules.statusOf(row(show = false)))
    }

    @Test
    fun `a shelf left out of the checks says not checked`() {
        assertEquals(RowStatus(3, hidden = false, notChecked = true), CategoriesRules.statusOf(row(track = false)))
    }

    @Test
    fun `the first row cannot move up and the last cannot move down`() {
        assertFalse(CategoriesRules.canMoveUp(0))
        assertTrue(CategoriesRules.canMoveUp(1))
        assertTrue(CategoriesRules.canMoveDown(0, 3))
        assertTrue(CategoriesRules.canMoveDown(1, 3))
        assertFalse(CategoriesRules.canMoveDown(2, 3))
    }

    @Test
    fun `a single shelf cannot move at all`() {
        assertFalse(CategoriesRules.canMoveUp(0))
        assertFalse(CategoriesRules.canMoveDown(0, 1))
    }

    @Test
    fun `moving up swaps a shelf with the one above`() {
        assertEquals(listOf("b", "a", "c"), CategoriesRules.movedBy(listOf("a", "b", "c"), "b", -1))
    }

    @Test
    fun `moving down swaps a shelf with the one below`() {
        assertEquals(listOf("a", "c", "b"), CategoriesRules.movedBy(listOf("a", "b", "c"), "b", 1))
    }

    @Test
    fun `moving past either end changes nothing`() {
        assertNull(CategoriesRules.movedBy(listOf("a", "b", "c"), "a", -1))
        assertNull(CategoriesRules.movedBy(listOf("a", "b", "c"), "c", 1))
    }

    @Test
    fun `moving a shelf that is not in the list changes nothing`() {
        assertNull(CategoriesRules.movedBy(listOf("a", "b"), "z", 1))
    }

    @Test
    fun `the sort dialog offers every mode but custom order`() {
        val modes = CategoriesRules.sortChoices(CategorySortMode.Title)
        assertEquals(CategorySortMode.offered, modes)
        assertFalse(CategorySortMode.CustomOrder in modes)
    }

    @Test
    fun `a shelf that has custom order from an import sees it first`() {
        val modes = CategoriesRules.sortChoices(CategorySortMode.CustomOrder)
        assertEquals(CategorySortMode.CustomOrder, modes.first())
        assertEquals(CategorySortMode.offered, modes.drop(1))
    }

    @Test
    fun `the library default and random have no direction`() {
        assertFalse(CategoriesRules.hasDirection(CategorySortMode.LibraryDefault))
        assertFalse(CategoriesRules.hasDirection(CategorySortMode.Random))
        assertTrue(CategoriesRules.hasDirection(CategorySortMode.Title))
        assertTrue(CategoriesRules.hasDirection(CategorySortMode.CustomOrder))
    }

    @Test
    fun `the sort summary names the direction only for a mode that has one`() {
        assertEquals(
            SortSummary(CategorySortMode.Title, descending = true),
            CategoriesRules.summaryOf(row(mode = CategorySortMode.Title, descending = true)),
        )
        assertEquals(
            SortSummary(CategorySortMode.Random, descending = null),
            CategoriesRules.summaryOf(row(mode = CategorySortMode.Random, descending = true)),
        )
        assertEquals(SortSummary(CategorySortMode.LibraryDefault, descending = null), CategoriesRules.summaryOf(row()))
    }

    @Test
    fun `the All tab note shows while the tab is off and no shelf is shown`() {
        assertTrue(CategoriesRules.allTabNote(showAllTab = false, rows = listOf(row(show = false))))
        assertTrue(CategoriesRules.allTabNote(showAllTab = false, rows = emptyList()))
    }

    @Test
    fun `the All tab note is quiet while the tab is on or a shelf is shown`() {
        assertFalse(CategoriesRules.allTabNote(showAllTab = true, rows = emptyList()))
        assertFalse(CategoriesRules.allTabNote(showAllTab = false, rows = listOf(row(show = true))))
    }

    @Test
    fun `the add field empties when a shelf was added`() {
        assertTrue(CategoriesRules.shouldClearAddField(previousCount = 2, count = 3))
        assertFalse(CategoriesRules.shouldClearAddField(previousCount = 3, count = 3))
        assertFalse(CategoriesRules.shouldClearAddField(previousCount = 3, count = 2))
    }

    @Test
    fun `a rename is done when the shelf has the name that was sent`() {
        assertTrue(CategoriesRules.renameDone(currentName = "New", submitted = "New"))
    }

    @Test
    fun `a rename that was refused is not done`() {
        assertFalse(CategoriesRules.renameDone(currentName = "Old", submitted = "New"))
    }

    @Test
    fun `nothing sent means nothing is done`() {
        assertFalse(CategoriesRules.renameDone(currentName = "Old", submitted = null))
        assertFalse(CategoriesRules.renameDone(currentName = null, submitted = "New"))
    }

    @Test
    fun `a rename sends the trimmed name`() {
        assertEquals("New", CategoriesRules.renameSubmission("  New ", currentName = "Old"))
    }

    @Test
    fun `a rename to the same name sends nothing`() {
        assertNull(CategoriesRules.renameSubmission("Old ", currentName = "Old"))
    }
}
