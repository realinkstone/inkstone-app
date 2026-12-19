package moe.boundless.ui.app.library

import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.library.LibraryProgressFilter
import moe.boundless.core.model.library.LibrarySort
import moe.boundless.core.model.library.LibrarySortKey
import moe.boundless.feature.library.LibraryNarrowing
import moe.boundless.feature.library.LibraryUiState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class QueryKeyTest {
    private val base = LibraryUiState()

    @Test
    fun `the same state gives an equal key`() {
        assertEquals(QueryKey.of(base), QueryKey.of(base.copy()))
    }

    @Test
    fun `another tab is another query`() {
        assertNotEquals(QueryKey.of(base), QueryKey.of(base.copy(selectedTabId = "s1")))
    }

    @Test
    fun `another sort is another query`() {
        assertNotEquals(QueryKey.of(base), QueryKey.of(base.copy(sort = LibrarySort(LibrarySortKey.LastRead))))
    }

    @Test
    fun `a chip a facet or a status is another query`() {
        assertNotEquals(QueryKey.of(base), QueryKey.of(base.copy(narrowing = LibraryNarrowing(progress = LibraryProgressFilter.Unread))))
        assertNotEquals(QueryKey.of(base), QueryKey.of(base.copy(narrowing = LibraryNarrowing(sourceIds = setOf("x")))))
        assertNotEquals(QueryKey.of(base), QueryKey.of(base.copy(narrowing = LibraryNarrowing(statuses = setOf(MangaStatus.Ongoing)))))
    }

    @Test
    fun `search text that differs only in spaces is the same query`() {
        val a = base.copy(narrowing = LibraryNarrowing(search = "dragon"))
        val b = base.copy(narrowing = LibraryNarrowing(search = " dragon "))
        assertEquals(QueryKey.of(a), QueryKey.of(b))
    }

    @Test
    fun `loading more cards is not another query`() {
        val more = base.copy(totalTitles = 90, isRefreshing = true)
        assertEquals(QueryKey.of(base), QueryKey.of(more))
    }
}
