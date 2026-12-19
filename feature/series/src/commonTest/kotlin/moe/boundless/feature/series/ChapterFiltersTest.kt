package moe.boundless.feature.series

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ChapterFiltersTest {
    @Test
    fun `a fresh list is newest first and narrows nothing`() {
        val filters = ChapterFilters()

        assertEquals(ChapterSort.NewestFirst, filters.sort)
        assertFalse(filters.isNarrowing)
    }

    @Test
    fun `the order alone is not a filter`() {
        assertFalse(ChapterFilters(sort = ChapterSort.OldestFirst).isNarrowing)
    }

    @Test
    fun `each narrowing option turns the filter on`() {
        assertTrue(ChapterFilters(query = "12").isNarrowing)
        assertTrue(ChapterFilters(scanlator = "Group").isNarrowing)
        assertTrue(ChapterFilters(hideRead = true).isNarrowing)
        assertTrue(ChapterFilters(mergeDuplicates = true).isNarrowing)
    }

    @Test
    fun `a blank query is not a filter`() {
        assertFalse(ChapterFilters(query = "   ").isNarrowing)
    }
}
