package moe.boundless.ui.app.library

import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.core.model.library.LibraryDisplayMode
import moe.boundless.core.model.library.LibraryGridDensity
import moe.boundless.core.model.library.LibraryProgressFilter
import moe.boundless.core.model.library.LibraryProgressReadout
import moe.boundless.core.model.library.LibrarySortKey

/** Test tags of the Library tab, shared by every platform's tests. The prefix `library_` keeps them apart from the other screens. */
public object LibraryTags {
    public const val GRID: String = "library_grid"
    public const val LIST: String = "library_list"
    public const val SEARCH: String = "library_search"
    public const val SEARCH_TOGGLE: String = "library_search_toggle"
    public const val SEARCH_CLOSE: String = "library_search_close"
    public const val SEARCH_CLEAR: String = "library_search_clear"
    public const val SORT_BUTTON: String = "library_sort_button"
    public const val FILTER_BUTTON: String = "library_filter_button"
    public const val MORE_BUTTON: String = "library_more_button"
    public const val MENU_CATEGORIES: String = "library_menu_categories"
    public const val MENU_UPDATES: String = "library_menu_updates"
    public const val MENU_CHECK: String = "library_menu_check"
    public const val MENU_MERGE_DUPLICATES: String = "library_menu_merge_duplicates"
    public const val HEADER: String = "library_header"
    public const val RAIL: String = "library_rail"
    public const val CHIPS: String = "library_chips"
    public const val CONTINUE_ROW: String = "library_continue_row"
    public const val BULK_PROGRESS: String = "library_bulk_progress"
    public const val LOADING: String = "library_loading"
    public const val FAILED: String = "library_failed"
    public const val FAILED_RETRY: String = "library_failed_retry"
    public const val FOOTER_ERROR: String = "library_footer_error"
    public const val FOOTER_RETRY: String = "library_footer_retry"
    public const val HEALTH_BANNER: String = "library_health_banner"
    public const val HEALTH_FIND: String = "library_health_find"
    public const val HEALTH_MIGRATE: String = "library_health_migrate"
    public const val HEALTH_DISMISS: String = "library_health_dismiss"
    public const val EMPTY: String = "library_empty"
    public const val EMPTY_ACTION: String = "library_empty_action"
    public const val EMPTY_SECONDARY: String = "library_empty_secondary"
    public const val MESSAGE: String = "library_message"

    public const val SELECTION_BAR: String = "library_selection_bar"
    public const val SELECTION_CLOSE: String = "library_selection_close"
    public const val SELECTION_COUNT: String = "library_selection_count"
    public const val SELECTION_MOVE: String = "library_selection_move"
    public const val SELECTION_MARK_READ: String = "library_selection_mark_read"
    public const val SELECTION_REMOVE: String = "library_selection_remove"
    public const val SELECTION_MORE: String = "library_selection_more"
    public const val SELECTION_MORE_SHEET: String = "library_selection_more_sheet"
    public const val SELECTION_SELECT_ALL: String = "library_selection_select_all"
    public const val SELECTION_INVERT: String = "library_selection_invert"
    public const val SELECTION_MARK_UNREAD: String = "library_selection_mark_unread"
    public const val SELECTION_MIGRATE: String = "library_selection_migrate"
    public const val SELECTION_EDIT_DETAILS: String = "library_selection_edit_details"
    public const val SELECTION_PIN: String = "library_selection_pin"
    public const val REMOVE_CONFIRM: String = "library_remove_confirm"
    public const val REMOVE_CANCEL: String = "library_remove_cancel"

    public const val MORE_SHEET: String = "library_more_sheet"
    public const val SORT_SHEET: String = "library_sort_sheet"
    public const val SORT_DESCENDING: String = "library_sort_descending"
    public const val FILTER_SHEET: String = "library_filter_sheet"
    public const val FILTER_CLEAR: String = "library_filter_clear"
    public const val FILTER_DONE: String = "library_filter_done"
    public const val FILTER_BOOKMARKED: String = "library_filter_bookmarked"
    public const val CHAPTERS_DIALOG: String = "library_chapters_dialog"
    public const val CHAPTERS_LIST: String = "library_chapters_list"
    public const val CHAPTERS_CANCEL: String = "library_chapters_cancel"

    public fun tab(id: String): String = "library_tab_$id"

    public fun chip(filter: LibraryProgressFilter): String = "library_chip_${filter.name.lowercase()}"

    public fun card(key: String): String = "library_card_$key"

    public fun continueCard(key: String): String = "library_continue_$key"

    public fun sortKey(key: LibrarySortKey): String = "library_sort_${key.name.lowercase()}"

    public fun displayMode(mode: LibraryDisplayMode): String = "library_display_${mode.name.lowercase()}"

    public fun density(density: LibraryGridDensity): String = "library_density_${density.name.lowercase()}"

    public fun readout(readout: LibraryProgressReadout): String = "library_readout_${readout.name.lowercase()}"

    public fun badgeSwitch(name: String): String = "library_badge_$name"

    public fun filterSource(sourceId: String): String = "library_filter_source_$sourceId"

    public fun filterStatus(status: MangaStatus): String = "library_filter_status_${status.name.lowercase()}"

    public fun filterType(type: LibraryContentType): String = "library_filter_type_${type.name.lowercase()}"

    public fun chapterChoice(chapterId: String): String = "library_chapter_$chapterId"
}
