package moe.boundless.ui.app.search

import moe.boundless.core.model.MangaStatus
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.search_chapter_count
import moe.boundless.ui.app.resources.search_failed_many
import moe.boundless.ui.app.resources.search_failed_many_more
import moe.boundless.ui.app.resources.search_failed_one
import moe.boundless.ui.app.resources.search_hint
import moe.boundless.ui.app.resources.search_invitation_body
import moe.boundless.ui.app.resources.search_progress
import moe.boundless.ui.app.resources.search_result_count
import moe.boundless.ui.app.resources.search_results_none
import moe.boundless.ui.app.resources.search_searching
import moe.boundless.ui.app.resources.search_searching_more
import moe.boundless.ui.app.resources.search_sheet_saved_count
import moe.boundless.ui.app.resources.search_sheet_saved_none
import moe.boundless.ui.app.resources.search_source_count
import moe.boundless.ui.app.resources.search_sources_many
import moe.boundless.ui.app.resources.search_sources_more
import moe.boundless.ui.app.resources.search_sources_none
import moe.boundless.ui.app.resources.search_sources_one
import moe.boundless.ui.app.resources.search_sources_two
import moe.boundless.ui.app.resources.search_summary
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LabelRulesTest {
    private val four = listOf("Alpha", "Beta", "Gamma", "Delta")
    private val five = four + "Epsilon"

    @Test
    fun `no sources are called your sources`() {
        assertEquals(SearchLabel.Text(Res.string.search_sources_none), LabelRules.sourceList(emptyList()))
    }

    @Test
    fun `one source is named`() {
        assertEquals(SearchLabel.Text(Res.string.search_sources_one, listOf("Alpha")), LabelRules.sourceList(four.take(1)))
    }

    @Test
    fun `two sources are joined by and`() {
        assertEquals(SearchLabel.Text(Res.string.search_sources_two, listOf("Alpha", "Beta")), LabelRules.sourceList(four.take(2)))
    }

    @Test
    fun `three sources are a list that ends with the last`() {
        assertEquals(SearchLabel.Text(Res.string.search_sources_many, listOf("Alpha, Beta", "Gamma")), LabelRules.sourceList(four.take(3)))
    }

    @Test
    fun `past three sources the first two are named and the rest counted`() {
        assertEquals(SearchLabel.Text(Res.string.search_sources_more, listOf("Alpha, Beta", 2)), LabelRules.sourceList(four))
        assertEquals(SearchLabel.Text(Res.string.search_sources_more, listOf("Alpha, Beta", 3)), LabelRules.sourceList(five))
    }

    @Test
    fun `the hint and the invitation carry the list of sources`() {
        assertEquals(SearchLabel.Text(Res.string.search_hint, listOf(LabelRules.sourceList(four))), LabelRules.hint(four))
        val invitation = SearchLabel.Text(Res.string.search_invitation_body, listOf(LabelRules.sourceList(four)))
        assertEquals(invitation, LabelRules.invitationBody(four))
    }

    @Test
    fun `a source with nothing says no results and any other count is a plural`() {
        assertEquals(SearchLabel.Text(Res.string.search_results_none), LabelRules.resultCount(0))
        assertEquals(SearchLabel.Text(Res.string.search_results_none), LabelRules.resultCount(-1))
        assertEquals(SearchLabel.Count(Res.plurals.search_result_count, 1), LabelRules.resultCount(1))
        assertEquals(SearchLabel.Count(Res.plurals.search_result_count, 40), LabelRules.resultCount(40))
    }

    @Test
    fun `the summary joins the results and the sources`() {
        val expected = SearchLabel.Text(Res.string.search_summary, listOf(LabelRules.resultCount(7), LabelRules.sourceCount(2)))
        assertEquals(expected, LabelRules.summary(7, 2))
        assertEquals(SearchLabel.Count(Res.plurals.search_source_count, 2), LabelRules.sourceCount(2))
    }

    @Test
    fun `a finished one shot has one chapter`() {
        assertEquals(SearchLabel.Count(Res.plurals.search_chapter_count, 1), LabelRules.length(1, MangaStatus.Completed))
    }

    @Test
    fun `a title with many parts counts them`() {
        assertEquals(SearchLabel.Count(Res.plurals.search_chapter_count, 12), LabelRules.length(12, MangaStatus.Completed))
    }

    @Test
    fun `a source that gave no count or zero says nothing`() {
        assertNull(LabelRules.length(null, MangaStatus.Ongoing))
        assertNull(LabelRules.length(0, MangaStatus.Ongoing))
        assertNull(LabelRules.length(-4, MangaStatus.Completed))
    }

    @Test
    fun `the wait names up to three sources and then counts`() {
        assertEquals(SearchLabel.Text(Res.string.search_searching, listOf("Alpha, Beta, Gamma")), LabelRules.searching(four.take(3)))
        assertEquals(SearchLabel.Text(Res.string.search_searching, listOf("Alpha")), LabelRules.searching(four.take(1)))
        assertEquals(SearchLabel.Text(Res.string.search_searching_more, listOf("Alpha, Beta", 2)), LabelRules.searching(four))
    }

    @Test
    fun `progress says how many sources answered of those asked`() {
        assertEquals(SearchLabel.Text(Res.string.search_progress, listOf(3, 9)), LabelRules.progress(3, 9))
    }

    @Test
    fun `the failure notice follows how many sources failed`() {
        assertEquals(SearchLabel.Text(Res.string.search_failed_one, listOf("Alpha")), LabelRules.failureNotice(four.take(1)))
        assertEquals(SearchLabel.Text(Res.string.search_failed_many, listOf("Alpha, Beta")), LabelRules.failureNotice(four.take(2)))
        assertEquals(SearchLabel.Text(Res.string.search_failed_many, listOf("Alpha, Beta, Gamma")), LabelRules.failureNotice(four.take(3)))
        assertEquals(SearchLabel.Text(Res.string.search_failed_many_more, listOf("Alpha, Beta", 2)), LabelRules.failureNotice(four))
    }

    @Test
    fun `the saved count says nothing saved or counts`() {
        assertEquals(SearchLabel.Text(Res.string.search_sheet_saved_none), LabelRules.savedCount(0))
        assertEquals(SearchLabel.Count(Res.plurals.search_sheet_saved_count, 1), LabelRules.savedCount(1))
        assertEquals(SearchLabel.Count(Res.plurals.search_sheet_saved_count, 15), LabelRules.savedCount(15))
    }
}
