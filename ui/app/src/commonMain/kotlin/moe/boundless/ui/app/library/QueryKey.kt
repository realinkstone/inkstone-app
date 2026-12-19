package moe.boundless.ui.app.library

import androidx.compose.runtime.Immutable
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.core.model.library.LibraryProgressFilter
import moe.boundless.core.model.library.LibrarySort
import moe.boundless.feature.library.LibraryUiState

/** Everything that starts the list again from its first page. When it changes the list scrolls back to the top. */
@Immutable
internal data class QueryKey(
    val tabId: String,
    val sort: LibrarySort,
    val progress: LibraryProgressFilter,
    val sourceIds: Set<String>,
    val statuses: Set<MangaStatus>,
    val contentType: LibraryContentType,
    val bookmarkedOnly: Boolean,
    val search: String,
) {
    /** Builds the key of [state]. */
    companion object {
        /** The key of [state]. */
        fun of(state: LibraryUiState): QueryKey =
            QueryKey(
                tabId = state.selectedTabId,
                sort = state.sort,
                progress = state.narrowing.progress,
                sourceIds = state.narrowing.sourceIds,
                statuses = state.narrowing.statuses,
                contentType = state.narrowing.contentType,
                bookmarkedOnly = state.narrowing.bookmarkedOnly,
                search = state.narrowing.search.trim(),
            )
    }
}
