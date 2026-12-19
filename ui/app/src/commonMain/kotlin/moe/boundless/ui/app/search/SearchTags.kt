package moe.boundless.ui.app.search

import moe.boundless.core.model.search.SearchContentKind
import moe.boundless.core.model.search.SearchMatchScope

/** Test tags of the Search tab and its options sheet, shared by every platform's tests. Every one starts with `search_`. */
public object SearchTags {
    public const val SCREEN: String = "search_screen"
    public const val SUMMARY: String = "search_summary"
    public const val FIELD: String = "search_field"
    public const val FIELD_CLEAR: String = "search_field_clear"
    public const val OPTIONS: String = "search_options"
    public const val REFRESH: String = "search_refresh"
    public const val PULL: String = "search_pull"
    public const val GRID: String = "search_grid"
    public const val STATE: String = "search_state"
    public const val STATE_ACTION: String = "search_state_action"
    public const val SEARCHING: String = "search_searching"
    public const val SEARCHING_CANCEL: String = "search_searching_cancel"
    public const val NOTICE_PENDING: String = "search_notice_pending"
    public const val NOTICE_FAILED: String = "search_notice_failed"
    public const val NOTICE_RETRY: String = "search_notice_retry"
    public const val RECENT_PANEL: String = "search_recent_panel"
    public const val RECENT_CLEAR: String = "search_recent_clear"
    public const val SUGGESTIONS: String = "search_suggestions"
    public const val RAIL: String = "search_rail"

    // The options sheet
    public const val SHEET: String = "search_sheet"
    public const val SHEET_DONE: String = "search_sheet_done"
    public const val SHEET_SAVE_HISTORY: String = "search_sheet_save_history"
    public const val SHEET_CLEAR_HISTORY: String = "search_sheet_clear_history"
    public const val SHEET_HIDE_EMPTY: String = "search_sheet_hide_empty"

    /** The tag of the saved search at [index], newest first. */
    public fun recent(index: Int): String = "search_recent_$index"

    /** The tag of the cross that removes the saved search at [index]. */
    public fun recentRemove(index: Int): String = "search_recent_remove_$index"

    /** The tag of the suggestion of the saved title [mangaId] of [sourceId]. */
    public fun suggestion(
        sourceId: String,
        mangaId: String,
    ): String = "search_suggestion_${sourceId}_$mangaId"

    /** The tag of the header of the block of [sourceId]. */
    public fun section(sourceId: String): String = "search_section_$sourceId"

    /** The tag of the result [mangaId] of [sourceId]. */
    public fun card(
        sourceId: String,
        mangaId: String,
    ): String = "search_card_${sourceId}_$mangaId"

    /** The tag of the row of [sourceId] in the list beside the results. */
    public fun rail(sourceId: String): String = "search_rail_$sourceId"

    /** The tag of the Match In choice [scope]. */
    public fun scope(scope: SearchMatchScope): String = "search_sheet_scope_${scope.name.lowercase()}"

    /** The tag of the Type choice [kind]. */
    public fun kind(kind: SearchContentKind): String = "search_sheet_kind_${kind.name.lowercase()}"

    /** The tag of the switch of [sourceId] in the sheet. */
    public fun source(sourceId: String): String = "search_sheet_source_$sourceId"
}
