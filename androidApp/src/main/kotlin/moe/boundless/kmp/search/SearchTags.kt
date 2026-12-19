package moe.boundless.kmp.search

import moe.boundless.core.model.search.SearchContentKind
import moe.boundless.core.model.search.SearchMatchScope

/**
 * Test tags of the Search tab and its options sheet. Every one starts with `search_`. Tests find nodes by these strings, so
 * `SearchTagsTest` pins the ones a test relies on.
 */
internal object SearchTags {
    const val FIELD = "search_field"
    const val FIELD_CLEAR = "search_field_clear"
    const val OPTIONS = "search_options"
    const val GRID = "search_grid"
    const val REFRESH = "search_refresh"
    const val STATE = "search_state"
    const val SEARCHING = "search_searching"
    const val NOTICE_PENDING = "search_notice_pending"
    const val NOTICE_FAILED = "search_notice_failed"
    const val RECENT_PANEL = "search_recent_panel"
    const val RECENT_CLEAR = "search_recent_clear"
    const val SUGGESTIONS = "search_suggestions"

    // The options sheet
    const val SHEET = "search_sheet"
    const val SHEET_DONE = "search_sheet_done"
    const val SHEET_SAVE_HISTORY = "search_sheet_save_history"
    const val SHEET_CLEAR_HISTORY = "search_sheet_clear_history"
    const val SHEET_HIDE_EMPTY = "search_sheet_hide_empty"
    const val SHEET_ALTERNATE_NAMES = "search_sheet_alternate_names"
    const val NOTICE_ALSO = "search_notice_also"

    fun recent(index: Int): String = "search_recent_$index"

    fun recentRemove(index: Int): String = "search_recent_remove_$index"

    fun suggestion(
        sourceId: String,
        mangaId: String,
    ): String = "search_suggestion_${sourceId}_$mangaId"

    fun section(sourceId: String): String = "search_section_$sourceId"

    fun card(
        sourceId: String,
        mangaId: String,
    ): String = "search_card_${sourceId}_$mangaId"

    fun scope(scope: SearchMatchScope): String = "search_sheet_scope_${scope.name.lowercase()}"

    fun kind(kind: SearchContentKind): String = "search_sheet_kind_${kind.name.lowercase()}"

    fun source(sourceId: String): String = "search_sheet_source_$sourceId"
}
