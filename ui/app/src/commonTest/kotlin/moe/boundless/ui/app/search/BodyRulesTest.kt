package moe.boundless.ui.app.search

import moe.boundless.core.model.search.SearchContentKind
import moe.boundless.core.model.search.SearchSettings
import moe.boundless.feature.search.SearchEmptyReason
import moe.boundless.feature.search.SearchFailure
import moe.boundless.feature.search.SearchOptionsState
import moe.boundless.feature.search.SearchPhase
import kotlin.test.Test
import kotlin.test.assertEquals

class BodyRulesTest {
    private val results = listOf(section("a", "m1"))
    private val failure = SearchFailure("a", "Alpha", "down")

    @Test
    fun `a tab with nothing searched shows the invitation`() {
        assertEquals(SearchBody.Invitation, BodyRules.bodyOf(searchState(), typed = false))
    }

    @Test
    fun `text typed before the search starts still shows the invitation`() {
        assertEquals(SearchBody.Invitation, BodyRules.bodyOf(searchState(phase = SearchPhase.Idle), typed = true))
    }

    @Test
    fun `no source installed outranks everything`() {
        val state = searchState(reason = SearchEmptyReason.NoSourcesInstalled)
        assertEquals(SearchBody.Message(SearchEmptyReason.NoSourcesInstalled), BodyRules.bodyOf(state, typed = false))
        assertEquals(SearchBody.Message(SearchEmptyReason.NoSourcesInstalled), BodyRules.bodyOf(state, typed = true))
    }

    @Test
    fun `no source to search outranks results`() {
        val state = searchState(phase = SearchPhase.Done, sections = results, reason = SearchEmptyReason.NoSourcesToSearch)
        assertEquals(SearchBody.Message(SearchEmptyReason.NoSourcesToSearch), BodyRules.bodyOf(state, typed = true))
    }

    @Test
    fun `nothing has answered shows the wait naming the sources that are out`() {
        val state = searchState(phase = SearchPhase.Searching, pending = listOf("Alpha", "Beta"))
        assertEquals(SearchBody.Searching(listOf("Alpha", "Beta")), BodyRules.bodyOf(state, typed = true))
    }

    @Test
    fun `one answer is enough to show the grid while the others are out`() {
        val state = searchState(phase = SearchPhase.Searching, sections = results, pending = listOf("Beta"))
        assertEquals(SearchBody.Results, BodyRules.bodyOf(state, typed = true))
    }

    @Test
    fun `a finished search with results shows the grid`() {
        assertEquals(SearchBody.Results, BodyRules.bodyOf(searchState(phase = SearchPhase.Done, sections = results), typed = true))
    }

    @Test
    fun `a finished search that found nothing shows no results`() {
        val state = searchState(phase = SearchPhase.Done, reason = SearchEmptyReason.NoResults)
        assertEquals(SearchBody.Message(SearchEmptyReason.NoResults), BodyRules.bodyOf(state, typed = true))
    }

    @Test
    fun `a finished search where every source failed shows the failure`() {
        val state = searchState(phase = SearchPhase.Done, failures = listOf(failure), reason = SearchEmptyReason.AllSourcesFailed)
        assertEquals(SearchBody.Message(SearchEmptyReason.AllSourcesFailed), BodyRules.bodyOf(state, typed = true))
    }

    @Test
    fun `a failure while other sources are out still shows the wait`() {
        val state = searchState(phase = SearchPhase.Searching, pending = listOf("Beta"), failures = listOf(failure))
        assertEquals(SearchBody.Searching(listOf("Beta")), BodyRules.bodyOf(state, typed = true))
    }

    @Test
    fun `clearing the field drops the old results at once`() {
        val state = searchState(phase = SearchPhase.Done, sections = results)
        assertEquals(SearchBody.Invitation, BodyRules.bodyOf(state, typed = false))
    }

    @Test
    fun `saved searches fill the idle tab when nothing is typed`() {
        val layout = BodyRules.layoutOf(searchState(recent = listOf("one", "two")), typed = false)
        assertEquals(RecentPlace.Fills, layout.recent)
        assertEquals(SearchBody.Invitation, layout.body)
    }

    @Test
    fun `saved searches sit above a state that is not the invitation`() {
        val state = searchState(recent = listOf("one"), reason = SearchEmptyReason.NoSourcesToSearch)
        assertEquals(RecentPlace.Capped, BodyRules.layoutOf(state, typed = false).recent)
    }

    @Test
    fun `no saved searches means no panel`() {
        assertEquals(RecentPlace.Hidden, BodyRules.layoutOf(searchState(), typed = false).recent)
    }

    @Test
    fun `typing hides the saved searches`() {
        assertEquals(RecentPlace.Hidden, BodyRules.layoutOf(searchState(recent = listOf("one")), typed = true).recent)
    }

    @Test
    fun `suggestions appear only while the field has text`() {
        val state = searchState(suggestions = listOf(suggestion()))
        assertEquals(SuggestionsPlace.Hidden, BodyRules.layoutOf(state, typed = false).suggestions)
        assertEquals(SuggestionsPlace.Above, BodyRules.layoutOf(state, typed = true).suggestions)
    }

    @Test
    fun `suggestions join the grid when there are results`() {
        val state = searchState(phase = SearchPhase.Done, sections = results, suggestions = listOf(suggestion()))
        assertEquals(SuggestionsPlace.InGrid, BodyRules.layoutOf(state, typed = true).suggestions)
    }

    @Test
    fun `no suggestions means no panel`() {
        assertEquals(SuggestionsPlace.Hidden, BodyRules.layoutOf(searchState(), typed = true).suggestions)
    }

    @Test
    fun `the asked names leave out sources switched off and sources skipped by Type`() {
        val options =
            SearchOptionsState(
                settings = SearchSettings(contentKind = SearchContentKind.Novels),
                sources =
                    listOf(
                        sourceOption("a", "Alpha"),
                        sourceOption("b", "Beta", enabled = false),
                        sourceOption("c", "Gamma", skippedByType = true),
                        sourceOption("d", "Delta"),
                    ),
            )
        assertEquals(listOf("Alpha", "Delta"), BodyRules.askedNames(searchState(options = options)))
    }
}
