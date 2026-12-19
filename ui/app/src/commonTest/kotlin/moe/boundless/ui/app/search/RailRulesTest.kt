package moe.boundless.ui.app.search

import moe.boundless.feature.search.SearchFailure
import moe.boundless.feature.search.SearchOptionsState
import moe.boundless.feature.search.SearchPhase
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.search_rail_searching
import moe.boundless.ui.app.resources.search_rail_unavailable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RailRulesTest {
    private val options =
        SearchOptionsState(
            sources =
                listOf(
                    sourceOption("a", "Alpha"),
                    sourceOption("b", "Beta"),
                    sourceOption("c", "Gamma"),
                    sourceOption("d", "Delta", enabled = false),
                    sourceOption("e", "Epsilon", skippedByType = true),
                ),
        )

    @Test
    fun `the list needs a window of 860 dp`() {
        assertFalse(RailRules.fits(859f))
        assertTrue(RailRules.fits(860f))
        assertTrue(RailRules.fits(1440f))
    }

    @Test
    fun `each source with results or a failure or still out is a row in the order of the options`() {
        val state =
            searchState(
                phase = SearchPhase.Searching,
                sections = listOf(section("c", "m1", "m2")),
                failures = listOf(SearchFailure("a", "Alpha", "down")),
                pending = listOf("Beta"),
                options = options,
            )
        val rows = RailRules.rowsOf(state)
        assertEquals(listOf("a", "b", "c"), rows.map { it.sourceId })
        assertEquals(RailStatus.Failed("down"), rows[0].status)
        assertEquals(RailStatus.Searching, rows[1].status)
        assertEquals(RailStatus.Results(2), rows[2].status)
    }

    @Test
    fun `a source that is switched off or skipped by Type is not waited for`() {
        val state = searchState(phase = SearchPhase.Searching, pending = listOf("Beta", "Delta", "Epsilon"), options = options)
        assertEquals(listOf("b"), RailRules.rowsOf(state).map { it.sourceId })
    }

    @Test
    fun `a source that answered is listed once even when it also failed`() {
        val state =
            searchState(
                phase = SearchPhase.Done,
                sections = listOf(section("a", "m1")),
                failures = listOf(SearchFailure("a", "Alpha", "down")),
                options = options,
            )
        val rows = RailRules.rowsOf(state)
        assertEquals(listOf("a"), rows.map { it.sourceId })
        assertEquals(RailStatus.Results(1), rows.single().status)
    }

    @Test
    fun `a source the options do not list comes last`() {
        val state = searchState(phase = SearchPhase.Done, sections = listOf(section("z", "m1"), section("a", "m1")), options = options)
        assertEquals(listOf("a", "z"), RailRules.rowsOf(state).map { it.sourceId })
    }

    @Test
    fun `a row carries the icon its block has`() {
        val state = searchState(phase = SearchPhase.Done, sections = listOf(section("a", "m1", iconUrl = "https://e.com/a.png")))
        assertEquals("https://e.com/a.png", RailRules.rowsOf(state).single().iconUrl)
    }

    @Test
    fun `a tap jumps to results and opens a failed source and waits while one searches`() {
        assertTrue(RailRules.jumps(RailStatus.Results(3)))
        assertFalse(RailRules.jumps(RailStatus.Failed("down")))
        assertFalse(RailRules.jumps(RailStatus.Searching))
        assertTrue(RailRules.enabled(RailStatus.Results(3)))
        assertTrue(RailRules.enabled(RailStatus.Failed("down")))
        assertFalse(RailRules.enabled(RailStatus.Searching))
    }

    @Test
    fun `the line under a name says how far the source got`() {
        assertEquals(SearchLabel.Text(Res.string.search_rail_searching), RailRules.lineOf(RailStatus.Searching))
        assertEquals(SearchLabel.Text(Res.string.search_rail_unavailable), RailRules.lineOf(RailStatus.Failed("down")))
        assertEquals(LabelRules.resultCount(4), RailRules.lineOf(RailStatus.Results(4)))
    }
}
