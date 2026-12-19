package moe.boundless.feature.history

import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.HistoryLibraryScope
import moe.boundless.core.model.library.HistorySortOrder
import moe.boundless.core.model.library.LibraryContentType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HistoryStateDefaultsTest {
    @Test
    fun `a fresh History waits for its first load and shows nothing`() {
        val state = HistoryUiState()

        assertEquals(HistoryPhase.Loading, state.phase)
        assertTrue(state.sections.isEmpty())
        assertEquals(HistorySortOrder.LastRead, state.sortOrder)
        assertTrue(state.groupByDate)
        assertNull(state.emptyReason)
        assertNull(state.undo)
        assertNull(state.navRequest)
    }

    @Test
    fun `a row shows its cover unless the content rule says blur`() {
        val row = HistoryRow("a:1", SeriesRef("a", "1"), "T", "A", null, "c1", "Chapter 1", 5L, 0, false, false, 0)

        assertFalse(row.coverBlurred)
        assertTrue(row.copy(coverBlurred = true).coverBlurred)
    }

    @Test
    fun `filters narrow only when a facet is set`() {
        assertFalse(HistoryFilters().isNarrowing)
        assertTrue(HistoryFilters(libraryScope = HistoryLibraryScope.InLibrary).isNarrowing)
        assertTrue(HistoryFilters(contentType = LibraryContentType.Novels).isNarrowing)
        assertTrue(HistoryFilters(sourceIds = setOf("a")).isNarrowing)
        assertTrue(HistoryFilters(downloadedOnly = true).isNarrowing)
    }

    @Test
    fun `a month bucket names its year and whether to show it`() {
        val bucket = RecencyBucket.Month(year = 2025, month = 11, showYear = true)

        assertEquals(2025, bucket.year)
        assertTrue(bucket.showYear)
        assertFalse(RecencyBucket.Month(2026, 3, showYear = false).showYear)
    }
}
