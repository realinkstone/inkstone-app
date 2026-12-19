package moe.boundless.ui.app.search

import moe.boundless.core.model.search.SearchContentKind
import moe.boundless.core.model.search.SearchMatchScope
import moe.boundless.core.model.search.SearchSettings
import moe.boundless.feature.search.SearchEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OptionsRulesTest {
    @Test
    fun `the choices are every scope and every kind in their own order`() {
        assertEquals(SearchMatchScope.entries, OptionsRules.scopes)
        assertEquals(SearchContentKind.entries, OptionsRules.kinds)
    }

    @Test
    fun `every choice has a word of its own`() {
        assertEquals(
            SearchMatchScope.entries.size,
            OptionsRules.scopes
                .map { OptionsRules.scopeLabel(it).key }
                .toSet()
                .size,
        )
        assertEquals(
            SearchContentKind.entries.size,
            OptionsRules.kinds
                .map { OptionsRules.kindLabel(it).key }
                .toSet()
                .size,
        )
    }

    @Test
    fun `a choice sends the event for its option`() {
        assertEquals(SearchEvent.SetMatchScope(SearchMatchScope.Tag), OptionsRules.scopePicked(SearchMatchScope.Tag))
        assertEquals(SearchEvent.SetMatchScope(SearchMatchScope.All), OptionsRules.scopePicked(SearchMatchScope.All))
        assertEquals(SearchEvent.SetContentKind(SearchContentKind.Novels), OptionsRules.kindPicked(SearchContentKind.Novels))
    }

    @Test
    fun `Type is offered only while a comic and a novel have different words`() {
        assertFalse(OptionsRules.offersType("Series", "Series"))
        assertTrue(OptionsRules.offersType("Comics", "Novels"))
    }

    @Test
    fun `the Match In note follows the scope`() {
        val tag = OptionsRules.scopeNote(SearchSettings(matchScope = SearchMatchScope.Tag))
        val others =
            listOf(SearchMatchScope.All, SearchMatchScope.Title, SearchMatchScope.Author)
                .map { OptionsRules.scopeNote(SearchSettings(matchScope = it)) }
        assertEquals(1, others.toSet().size)
        assertTrue(tag != others.first())
    }

    @Test
    fun `the history and hide empty notes follow their switches`() {
        val saving = OptionsRules.historyNote(SearchSettings(saveHistory = true))
        assertTrue(saving != OptionsRules.historyNote(SearchSettings(saveHistory = false)))
        val on = OptionsRules.hideEmptyNote(SearchSettings(hideEmptySources = true))
        assertTrue(on != OptionsRules.hideEmptyNote(SearchSettings(hideEmptySources = false)))
    }

    @Test
    fun `Clear Search History does nothing while nothing is saved`() {
        assertFalse(OptionsRules.canClearHistory(0))
        assertTrue(OptionsRules.canClearHistory(1))
        assertTrue(OptionsRules.canClearHistory(16))
    }

    @Test
    fun `a source row is checked while the source is searched`() {
        assertTrue(OptionsRules.rowOf(sourceOption(enabled = true)).checked)
        assertFalse(OptionsRules.rowOf(sourceOption(enabled = false)).checked)
    }

    @Test
    fun `a source the Type leaves out has a note whatever its switch says and one it keeps has none`() {
        for (enabled in listOf(true, false)) {
            val row = OptionsRules.rowOf(sourceOption(enabled = enabled, skippedByType = true))
            assertNotNull(row.note)
            assertEquals(enabled, row.checked)
        }
        assertNull(OptionsRules.rowOf(sourceOption(skippedByType = false)).note)
    }

    @Test
    fun `a source row carries its id and its name`() {
        val row = OptionsRules.rowOf(sourceOption(id = "x", name = "Xylo"))
        assertEquals("x", row.sourceId)
        assertEquals("Xylo", row.name)
    }

    @Test
    fun `switching a source off excludes it and switching it on includes it`() {
        assertEquals(SearchEvent.SetSourceExcluded("a", excluded = true), OptionsRules.sourceSwitched("a", on = false))
        assertEquals(SearchEvent.SetSourceExcluded("a", excluded = false), OptionsRules.sourceSwitched("a", on = true))
    }
}
