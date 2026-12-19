package moe.boundless.kmp.library

import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.library.CategorySortMode
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.core.model.library.LibraryDisplayMode
import moe.boundless.core.model.library.LibraryGridDensity
import moe.boundless.core.model.library.LibraryProgressFilter
import moe.boundless.core.model.library.LibraryProgressReadout
import moe.boundless.core.model.library.LibrarySortKey

/**
 * Test tags of the Library tab, Manage Categories, the assignment sheet and the Library Updates page. The prefixes keep the
 * screens apart: `library_` for the tab, `categories_` for Manage Categories, `assign_` for the sheet and `library_updates_` for
 * the settings page. Tests find nodes by these strings, so `LibraryTagsTest` pins the ones a test relies on.
 */
internal object LibraryTags {
    // Library tab
    const val GRID = "library_grid"
    const val LIST = "library_list"
    const val SEARCH = "library_search"
    const val SEARCH_TOGGLE = "library_search_toggle"
    const val SEARCH_CLOSE = "library_search_close"
    const val SEARCH_CLEAR = "library_search_clear"
    const val SORT_BUTTON = "library_sort_button"
    const val FILTER_BUTTON = "library_filter_button"
    const val MORE_BUTTON = "library_more_button"
    const val MENU_CATEGORIES = "library_menu_categories"
    const val MENU_UPDATES = "library_menu_updates"
    const val MENU_CHECK = "library_menu_check"
    const val MENU_MERGE_DUPLICATES = "library_menu_merge_duplicates"
    const val HEADER = "library_header"
    const val RAIL = "library_rail"
    const val CHIPS = "library_chips"
    const val CONTINUE_ROW = "library_continue_row"
    const val BULK_PROGRESS = "library_bulk_progress"
    const val LOADING = "library_loading"
    const val FOOTER_ERROR = "library_footer_error"
    const val FOOTER_RETRY = "library_footer_retry"

    // Selection
    const val SELECTION_BAR = "library_selection_bar"
    const val SELECTION_CLOSE = "library_selection_close"
    const val SELECTION_COUNT = "library_selection_count"
    const val SELECTION_MOVE = "library_selection_move"
    const val SELECTION_MARK_READ = "library_selection_mark_read"
    const val SELECTION_REMOVE = "library_selection_remove"
    const val SELECTION_MORE = "library_selection_more"
    const val SELECTION_SELECT_ALL = "library_selection_select_all"
    const val SELECTION_INVERT = "library_selection_invert"
    const val SELECTION_MARK_UNREAD = "library_selection_mark_unread"
    const val SELECTION_MIGRATE = "library_selection_migrate"
    const val SELECTION_EDIT_DETAILS = "library_selection_edit_details"
    const val SELECTION_PIN = "library_selection_pin"
    const val REMOVE_CONFIRM = "library_remove_confirm"
    const val REMOVE_CANCEL = "library_remove_cancel"

    // Sheets and dialogs
    const val SORT_SHEET = "library_sort_sheet"
    const val SORT_DESCENDING = "library_sort_descending"
    const val FILTER_SHEET = "library_filter_sheet"
    const val FILTER_CLEAR = "library_filter_clear"
    const val FILTER_BOOKMARKED = "library_filter_bookmarked"
    const val FILTER_DONE = "library_filter_done"
    const val CHAPTERS_DIALOG = "library_chapters_dialog"
    const val CHAPTERS_LIST = "library_chapters_list"
    const val CHAPTERS_CANCEL = "library_chapters_cancel"

    fun tab(id: String): String = "library_tab_$id"

    fun chip(filter: LibraryProgressFilter): String = "library_chip_${filter.name.lowercase()}"

    fun card(key: String): String = "library_card_$key"

    fun continueCard(key: String): String = "library_continue_$key"

    fun sortKey(key: LibrarySortKey): String = "library_sort_${key.name.lowercase()}"

    fun displayMode(mode: LibraryDisplayMode): String = "library_display_${mode.name.lowercase()}"

    fun density(density: LibraryGridDensity): String = "library_density_${density.name.lowercase()}"

    fun readout(readout: LibraryProgressReadout): String = "library_readout_${readout.name.lowercase()}"

    fun badgeSwitch(name: String): String = "library_badge_$name"

    fun filterSource(sourceId: String): String = "library_filter_source_$sourceId"

    fun filterStatus(status: MangaStatus): String = "library_filter_status_${status.name.lowercase()}"

    fun filterType(type: LibraryContentType): String = "library_filter_type_${type.name.lowercase()}"

    fun chapterChoice(chapterId: String): String = "library_chapter_$chapterId"

    // Manage Categories
    const val CATEGORIES_LIST = "categories_list"
    const val CATEGORIES_BACK = "categories_back"
    const val CATEGORIES_ADD_FIELD = "categories_add_field"
    const val CATEGORIES_ADD_BUTTON = "categories_add_button"
    const val CATEGORIES_ALL_TAB = "categories_all_tab"
    const val CATEGORIES_UNCATEGORIZED = "categories_uncategorized"
    const val CATEGORIES_EMPTY = "categories_empty"
    const val CATEGORIES_LOADING = "categories_loading"
    const val CATEGORIES_ERROR = "categories_error"
    const val RENAME_FIELD = "categories_rename_field"
    const val RENAME_CONFIRM = "categories_rename_confirm"
    const val RENAME_CANCEL = "categories_rename_cancel"
    const val DELETE_CONFIRM = "categories_delete_confirm"
    const val DELETE_CANCEL = "categories_delete_cancel"
    const val CATEGORY_SORT_DIALOG = "categories_sort_dialog"
    const val CATEGORY_SORT_DESCENDING = "categories_sort_descending"
    const val CATEGORY_SORT_DONE = "categories_sort_done"

    fun categoryRow(id: String): String = "categories_row_$id"

    fun categoryToggle(id: String): String = "categories_toggle_$id"

    fun categoryMenu(id: String): String = "categories_menu_$id"

    fun categoryRename(id: String): String = "categories_rename_$id"

    fun categoryMoveUp(id: String): String = "categories_move_up_$id"

    fun categoryMoveDown(id: String): String = "categories_move_down_$id"

    fun categoryDelete(id: String): String = "categories_delete_$id"

    fun categoryDrag(id: String): String = "categories_drag_$id"

    fun categoryTrack(id: String): String = "categories_track_$id"

    fun categoryShow(id: String): String = "categories_show_$id"

    fun categorySort(id: String): String = "categories_sort_$id"

    fun categorySortMode(mode: CategorySortMode): String = "categories_sort_mode_${mode.name.lowercase()}"

    // Assignment sheet
    const val ASSIGN_SHEET = "assign_sheet"
    const val ASSIGN_LIST = "assign_list"
    const val ASSIGN_SAVE = "assign_save"
    const val ASSIGN_FIELD = "assign_field"
    const val ASSIGN_CREATE = "assign_create"
    const val ASSIGN_LOADING = "assign_loading"
    const val ASSIGN_ERROR = "assign_error"
    const val ASSIGN_EMPTY = "assign_empty"

    fun assignRow(id: String): String = "assign_row_$id"

    // Library Updates
    const val UPDATES_LIST = "library_updates_list"
    const val UPDATES_BACK = "library_updates_back"
    const val UPDATES_LOADING = "library_updates_loading"
    const val UPDATES_UPDATE_ALL = "library_updates_update_all"
    const val UPDATES_AUTO = "library_updates_auto"
    const val UPDATES_INTERVAL = "library_updates_interval"
    const val UPDATES_NOTIFY = "library_updates_notify"
    const val UPDATES_PER_TITLE = "library_updates_per_title"
    const val UPDATES_HIDE_CONTENT = "library_updates_hide_content"
    const val UPDATES_SKIP_COMPLETED = "library_updates_skip_completed"
    const val UPDATES_SKIP_UNREAD = "library_updates_skip_unread"
    const val UPDATES_WIFI_ONLY = "library_updates_wifi_only"
    const val UPDATES_UNMETERED_ONLY = "library_updates_unmetered_only"
    const val UPDATES_SMART_SKIP = "library_updates_smart_skip"
    const val UPDATES_SHELVES = "library_updates_shelves"
    const val UPDATES_SHELVES_SHEET = "library_updates_shelves_sheet"
    const val UPDATES_SHELVES_LIST = "library_updates_shelves_list"
    const val UPDATES_UNCATEGORIZED = "library_updates_uncategorized"
    const val UPDATES_NOTICE = "library_updates_notice"
    const val UPDATES_NOTICE_SETTINGS = "library_updates_notice_settings"
    const val UPDATES_LAST_CHECK = "library_updates_last_check"
    const val UPDATES_NEVER_CHECKED = "library_updates_never_checked"
    const val UPDATES_SOURCES = "library_updates_sources"
    const val UPDATES_FOOTNOTE = "library_updates_footnote"
    const val HEALTH_BANNER = "library_health_banner"
    const val HEALTH_FIND = "library_health_find"
    const val HEALTH_MIGRATE = "library_health_migrate"
    const val HEALTH_DISMISS = "library_health_dismiss"

    fun updatesInterval(hours: Int): String = "library_updates_interval_$hours"

    fun updatesShelf(id: String): String = "library_updates_shelf_$id"

    fun updatesSource(sourceId: String): String = "library_updates_source_$sourceId"
}
