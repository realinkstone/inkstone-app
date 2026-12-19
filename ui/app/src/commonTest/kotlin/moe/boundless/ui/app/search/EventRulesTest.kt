package moe.boundless.ui.app.search

import moe.boundless.core.model.SeriesRef
import moe.boundless.feature.search.SearchEvent
import kotlin.test.Test
import kotlin.test.assertEquals

class EventRulesTest {
    @Test
    fun `a tap on a shown cover opens the title`() {
        val item = SearchGridItem.Card("a", resultCard("m1", blurred = false), length = null)
        assertEquals(SearchEvent.OpenTitle("a", "m1"), EventRules.cardTap(item))
    }

    @Test
    fun `a tap on a blurred cover shows it first`() {
        val item = SearchGridItem.Card("a", resultCard("m1", blurred = true), length = null)
        assertEquals(SearchEvent.RevealCover("a", "m1"), EventRules.cardTap(item))
    }

    @Test
    fun `the field takes a query another page asked for and keeps the typing otherwise`() {
        assertEquals(true, EventRules.fieldTakesQuery(asked = 1, taken = 0))
        assertEquals(false, EventRules.fieldTakesQuery(asked = 1, taken = 1))
        assertEquals(false, EventRules.fieldTakesQuery(asked = 0, taken = 2))
    }

    @Test
    fun `a tap on a saved search submits it`() {
        assertEquals(SearchEvent.Submit("solo"), EventRules.recentTap("solo"))
    }

    @Test
    fun `a tap on a suggestion opens its series`() {
        assertEquals(SearchEvent.OpenSuggestion(SeriesRef("a", "s1")), EventRules.suggestionTap(suggestion("a", "s1")))
    }

    @Test
    fun `a tap on a header opens its source`() {
        val header = GridItems.of(listOf(section("alpha", "m1")), emptyList()).first() as SearchGridItem.Header
        assertEquals(SearchEvent.OpenSource("alpha"), EventRules.headerTap(header))
    }

    @Test
    fun `the menu of a shown cover opens it and then joins the library and then copies`() {
        val menu = EventRules.menuOf(hidden = false, saved = false, canSave = true, canCopy = true)
        assertEquals(listOf(ResultAction.Open, ResultAction.Add, ResultAction.Copy), menu)
    }

    @Test
    fun `the menu of a saved title offers to leave the library`() {
        val menu = EventRules.menuOf(hidden = false, saved = true, canSave = true, canCopy = true)
        assertEquals(listOf(ResultAction.Open, ResultAction.Remove, ResultAction.Copy), menu)
    }

    @Test
    fun `the menu of a hidden cover shows it first and saves nothing`() {
        val menu = EventRules.menuOf(hidden = true, saved = false, canSave = true, canCopy = true)
        assertEquals(listOf(ResultAction.Reveal, ResultAction.Copy), menu)
        val savedHidden = EventRules.menuOf(hidden = true, saved = true, canSave = true, canCopy = true)
        assertEquals(listOf(ResultAction.Reveal, ResultAction.Copy), savedHidden)
    }

    @Test
    fun `a host that cannot save or copy gets a menu of one line`() {
        assertEquals(listOf(ResultAction.Open), EventRules.menuOf(hidden = false, saved = false, canSave = false, canCopy = false))
        assertEquals(listOf(ResultAction.Reveal), EventRules.menuOf(hidden = true, saved = false, canSave = false, canCopy = false))
    }
}
