package moe.boundless.ui.app.search

import moe.boundless.feature.search.SearchEmptyReason
import moe.boundless.feature.search.SearchEvent
import moe.boundless.feature.search.SearchFailure
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class StateRulesTest {
    private val names = listOf("Alpha", "Beta")
    private val failure = SearchFailure("a", "Alpha", "Timed out after 20 seconds")

    private fun spec(
        reason: SearchEmptyReason,
        failures: List<SearchFailure> = emptyList(),
    ) = StateRules.of(reason, names, failures)

    @Test
    fun `no source installed offers Go to Sources`() {
        val spec = spec(SearchEmptyReason.NoSourcesInstalled)
        assertNotNull(spec.body)
        assertEquals(ButtonKind.GoToSources, spec.button?.kind)
    }

    @Test
    fun `no source to search offers Search Options`() {
        assertEquals(ButtonKind.OpenOptions, spec(SearchEmptyReason.NoSourcesToSearch).button?.kind)
    }

    @Test
    fun `no results names the sources and has no button`() {
        val spec = spec(SearchEmptyReason.NoResults)
        assertEquals(LabelRules.sourceList(names), (spec.body as SearchLabel.Text).args.single())
        assertNull(spec.button)
    }

    @Test
    fun `every source failing offers Retry and shows what the first source said`() {
        val spec = spec(SearchEmptyReason.AllSourcesFailed, listOf(failure))
        assertEquals(SearchLabel.Plain("Timed out after 20 seconds"), spec.body)
        assertEquals(ButtonKind.Retry, spec.button?.kind)
    }

    @Test
    fun `a failure with no message shows the plain nudge`() {
        val spec = spec(SearchEmptyReason.AllSourcesFailed, listOf(SearchFailure("a", "Alpha", "  ")))
        assertEquals(StateRules.of(SearchEmptyReason.AllSourcesFailed, names, emptyList()).body, spec.body)
    }

    @Test
    fun `one failure and many failures have different headlines`() {
        val one = spec(SearchEmptyReason.AllSourcesFailed, listOf(failure))
        val many = spec(SearchEmptyReason.AllSourcesFailed, listOf(failure, SearchFailure("b", "Beta", "Offline")))
        assertNotEquals(one.title, many.title)
    }

    @Test
    fun `every reason has the button the design gives it`() {
        val buttons = SearchEmptyReason.entries.associateWith { spec(it, listOf(failure)).button?.kind }
        assertEquals(ButtonKind.GoToSources, buttons[SearchEmptyReason.NoSourcesInstalled])
        assertEquals(ButtonKind.OpenOptions, buttons[SearchEmptyReason.NoSourcesToSearch])
        assertNull(buttons[SearchEmptyReason.NoResults])
        assertEquals(ButtonKind.Retry, buttons[SearchEmptyReason.AllSourcesFailed])
    }

    @Test
    fun `Go to Sources sends OpenSources`() {
        assertEquals(SearchEvent.OpenSources, StateRules.eventFor(ButtonKind.GoToSources, searchState()))
    }

    @Test
    fun `Search Options sends nothing because the sheet belongs to the view`() {
        assertNull(StateRules.eventFor(ButtonKind.OpenOptions, searchState()))
    }

    @Test
    fun `Retry submits the query that was searched and not the field`() {
        assertEquals(SearchEvent.Submit("solo leveling"), StateRules.eventFor(ButtonKind.Retry, searchState(searched = "solo leveling")))
    }

    @Test
    fun `the invitation has a title and a body and no button`() {
        val spec = StateRules.invitation(names)
        assertNotNull(spec.body)
        assertNull(spec.button)
    }
}
