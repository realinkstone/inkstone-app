package moe.boundless.feature.search.fanout

import moe.boundless.core.common.Outcome
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.library.LibraryQuery
import moe.boundless.core.model.library.LibraryRow
import moe.boundless.core.model.library.LibraryVisibility
import moe.boundless.core.model.search.SearchMatching
import moe.boundless.data.library.LibraryPages
import moe.boundless.feature.search.LibrarySuggestion

/** How many matching saved titles are read before the best five are picked. */
internal const val SUGGESTION_SCAN: Int = 60

/**
 * The saved titles to suggest for what the reader is typing (design section 5.6). The page is asked with a rule that keeps a row
 * only when the Library's content rules would show it plainly, so a hidden or a blurred title is never named and the 60 rows are
 * 60 shown matches. A failed read suggests nothing: it is a nicety.
 */
internal class LibrarySuggester(
    private val pages: LibraryPages,
) {
    /** Up to five suggestions for [query], the titles that start with it first. */
    suspend fun suggest(
        query: String,
        gate: SearchGate,
    ): List<LibrarySuggestion> {
        val showsPlainly =
            LibraryVisibility { row ->
                gate.actionOf(row.series.sourceId, row.contentRating, row.genres) ==
                    ContentAction.Show
            }
        return when (val page = pages.page(LibraryQuery(search = query), null, SUGGESTION_SCAN, showsPlainly)) {
            is Outcome.Failure -> emptyList()
            is Outcome.Success -> SearchMatching.suggestions(page.value.rows, query).map { it.toSuggestion() }
        }
    }

    private fun LibraryRow.toSuggestion(): LibrarySuggestion =
        LibrarySuggestion(
            series = series,
            title = title,
            sourceLabel = sourceLabel,
            cover = coverUrl?.takeIf { it.isNotBlank() }?.let { ImageRef(url = it, sourceId = series.sourceId, headers = coverHeaders) },
        )
}
