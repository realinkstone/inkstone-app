package moe.boundless.feature.search

import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.search.SearchContentKind
import moe.boundless.core.model.search.SearchMatchScope
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SearchStateDefaultsTest {
    @Test
    fun `a fresh Search tab is idle with nothing shown`() {
        val state = SearchUiState()

        assertEquals(SearchPhase.Idle, state.phase)
        assertEquals("", state.query)
        assertEquals("", state.searchedQuery)
        assertTrue(state.sections.isEmpty())
        assertTrue(state.pendingSourceNames.isEmpty())
        assertTrue(state.failures.isEmpty())
        assertNull(state.emptyReason)
        assertNull(state.navRequest)
    }

    @Test
    fun `the options start as the tab always searched`() {
        val options = SearchOptionsState()

        assertEquals(SearchMatchScope.All, options.settings.matchScope)
        assertEquals(SearchContentKind.All, options.settings.contentKind)
        assertTrue(options.settings.saveHistory)
        assertFalse(options.settings.narrowsSearch)
        assertEquals(0, options.savedSearchCount)
    }

    @Test
    fun `a section counts its results without the view counting`() {
        val card = SearchResultCard("m1", "Title", null, false, null, MangaStatus.Unknown, null)
        val section = SearchSection("a", "Source A", null, SourceSearchStatus.Done, listOf(card, card.copy(mangaId = "m2")))

        assertEquals(2, section.resultCount)
        assertEquals(0, SearchSection("b", "Source B", null, SourceSearchStatus.Waiting).resultCount)
    }
}
