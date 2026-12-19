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

/** The sentences of the Search tab that depend on how many sources or results there are. */
internal object LabelRules {
    /** How many source names a sentence lists before it says "and N more". */
    const val NAMES_SHOWN: Int = 3

    /** The sources as one phrase: "your sources", "A", "A and B", "A, B, and C", or the first two and a count past three. */
    fun sourceList(names: List<String>): SearchLabel =
        when {
            names.isEmpty() -> {
                SearchLabel.Text(Res.string.search_sources_none)
            }

            names.size == 1 -> {
                SearchLabel.Text(Res.string.search_sources_one, listOf(names[0]))
            }

            names.size == 2 -> {
                SearchLabel.Text(Res.string.search_sources_two, listOf(names[0], names[1]))
            }

            names.size <= NAMES_SHOWN -> {
                SearchLabel.Text(Res.string.search_sources_many, listOf(names.dropLast(1).joinToString(", "), names.last()))
            }

            else -> {
                SearchLabel.Text(Res.string.search_sources_more, listOf(names.take(2).joinToString(", "), names.size - 2))
            }
        }

    /** The hint of the empty field. */
    fun hint(names: List<String>): SearchLabel = SearchLabel.Text(Res.string.search_hint, listOf(sourceList(names)))

    /** What the idle tab invites the reader to do. */
    fun invitationBody(names: List<String>): SearchLabel = SearchLabel.Text(Res.string.search_invitation_body, listOf(sourceList(names)))

    /** The line under a source's header: "No results", "1 result" or "N results". */
    fun resultCount(count: Int): SearchLabel =
        if (count <= 0) {
            SearchLabel.Text(Res.string.search_results_none)
        } else {
            SearchLabel.Count(Res.plurals.search_result_count, count)
        }

    /** "1 source" or "N sources". */
    fun sourceCount(count: Int): SearchLabel = SearchLabel.Count(Res.plurals.search_source_count, count)

    /** The line under the name of the tab: how many results from how many sources. */
    fun summary(
        results: Int,
        sources: Int,
    ): SearchLabel = SearchLabel.Text(Res.string.search_summary, listOf(resultCount(results), sourceCount(sources)))

    /**
     * What a card says of the length of a title: its chapters, or null for a source that gave no count. Zero says nothing, as it does in Browse: a source that does not know its count often sends 0.
     */
    fun length(
        count: Int?,
        status: MangaStatus,
    ): SearchLabel? = count?.takeIf { it > 0 }?.let { SearchLabel.Count(Res.plurals.search_chapter_count, it) }

    /** The full screen wait: "Searching A, B…", or the first two and a count when more than three sources are out. */
    fun searching(names: List<String>): SearchLabel =
        if (names.size <= NAMES_SHOWN) {
            SearchLabel.Text(Res.string.search_searching, listOf(names.joinToString(", ")))
        } else {
            SearchLabel.Text(Res.string.search_searching_more, listOf(names.take(2).joinToString(", "), names.size - 2))
        }

    /** The line above results while sources are still out: how many have answered of those asked. */
    fun progress(
        answered: Int,
        total: Int,
    ): SearchLabel = SearchLabel.Text(Res.string.search_progress, listOf(answered, total))

    /** The notice above the results when some sources failed and the rest answered. */
    fun failureNotice(names: List<String>): SearchLabel =
        when {
            names.size == 1 -> SearchLabel.Text(Res.string.search_failed_one, listOf(names.joinToString(", ")))
            names.size <= NAMES_SHOWN -> SearchLabel.Text(Res.string.search_failed_many, listOf(names.joinToString(", ")))
            else -> SearchLabel.Text(Res.string.search_failed_many_more, listOf(names.take(2).joinToString(", "), names.size - 2))
        }

    /** The line under Clear Search History: "Nothing saved", "1 search saved" or "N searches saved". */
    fun savedCount(count: Int): SearchLabel =
        if (count <= 0) {
            SearchLabel.Text(Res.string.search_sheet_saved_none)
        } else {
            SearchLabel.Count(Res.plurals.search_sheet_saved_count, count)
        }
}
