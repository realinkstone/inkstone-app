package moe.boundless.core.model.library

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CategorySortModeTest {
    @Test
    fun `the sort dialog offers every mode but the custom order`() {
        assertFalse(CategorySortMode.CustomOrder in CategorySortMode.offered)
        assertEquals(CategorySortMode.entries.size - 1, CategorySortMode.offered.size)
        assertTrue(CategorySortMode.LibraryDefault in CategorySortMode.offered)
    }

    @Test
    fun `a stored custom order still reads back and orders`() {
        val shelf = Category("c", "Mine", 0, 1L, sortMode = CategorySortMode.fromStored("customOrder"), sortDescending = true)

        assertEquals(CategorySortMode.CustomOrder, shelf.sortMode)
        assertEquals(LibraryOrder.Custom(descending = true), LibraryOrder.resolve(LibrarySort(), shelf))
    }

    @Test
    fun `a stored name this build does not know reads as the library default`() {
        assertEquals(CategorySortMode.LibraryDefault, CategorySortMode.fromStored("sparkles"))
        assertEquals(CategorySortMode.LibraryDefault, CategorySortMode.fromStored(null))
    }

    @Test
    fun `every mode round trips through its stored name`() {
        for (mode in CategorySortMode.entries) assertEquals(mode, CategorySortMode.fromStored(mode.storedName))
    }
}
