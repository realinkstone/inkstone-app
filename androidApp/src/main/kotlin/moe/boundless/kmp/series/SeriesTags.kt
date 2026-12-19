package moe.boundless.kmp.series

/**
 * Test tags of the series page. The names the benchmarks find nodes by are in `ui/TestTags.kt` (`series_chapters`,
 * `chapter_row_<id>`, `continue_button`); these are the rest. All start with `series_` so they cannot meet another screen's.
 */
internal object SeriesTags {
    const val BACK = "series_back"
    const val COVER = "series_cover"
    const val INFO_PANE = "series_info_pane"
    const val SYNOPSIS_TOGGLE = "series_synopsis_toggle"
    const val TAGS_TOGGLE = "series_tags_toggle"
    const val CHAPTERS_HEADER = "series_chapters_header"
    const val TIME_LEFT = "series_time_left"
    const val SORT = "series_sort"
    const val SEARCH_TOGGLE = "series_search_toggle"
    const val GRID_TOGGLE = "series_chapter_grid_toggle"
    const val SEARCH_CLOSE = "series_search_close"
    const val SEARCH_FIELD = "series_search_field"
    const val SEARCH_CLEAR = "series_search_clear"
    const val FILTER = "series_filter"
    const val UNAVAILABLE = "series_unavailable"
    const val BLOCKED = "series_blocked"

    // Filter sheet
    const val FILTER_SHEET = "series_filter_sheet"
    const val GROUP_ALL = "series_group_all"
    const val HIDE_READ = "series_hide_read"
    const val MERGE_DUPLICATES = "series_merge_duplicates"
    const val NEWEST_FIRST = "series_newest_first"

    // The heart and the overflow menu of the top bar
    const val HEART = "series_heart"
    const val MORE = "series_more"
    const val MENU = "series_menu"
    const val MENU_CATEGORIES = "series_menu_categories"
    const val MENU_MARK_ALL_READ = "series_menu_mark_all_read"
    const val MENU_MARK_ALL_UNREAD = "series_menu_mark_all_unread"
    const val MENU_EXPORT = "series_menu_export"
    const val MENU_EDIT_DETAILS = "series_menu_edit_details"
    const val MENU_COVER = "series_menu_cover"
    const val MENU_MIGRATE = "series_menu_migrate"
    const val MENU_SOURCES = "series_menu_sources"
    const val MENU_SHARE = "series_menu_share"

    // The Chapters and Volumes switch and the volume list
    const val VOLUMES_SWITCH = "series_volumes_switch"
    const val VOLUMES_CHAPTERS = "series_volumes_chapters"
    const val VOLUMES_VOLUMES = "series_volumes_volumes"
    const val VOLUMES_RETRY = "series_volumes_retry"

    // The Sources sheet, the link sheet and the duplicate question
    const val SOURCES_SHEET = "series_sources_sheet"
    const val SOURCES_LINK = "series_sources_link"
    const val SOURCES_NOTICE = "series_sources_notice"
    const val SOURCES_UNLINK_DIALOG = "series_sources_unlink_dialog"
    const val SOURCES_UNLINK_CONFIRM = "series_sources_unlink_confirm"
    const val SOURCES_QUERY = "series_sources_query"
    const val SOURCES_SEARCH = "series_sources_search"
    const val DUPLICATE_DIALOG = "series_duplicate_dialog"
    const val DUPLICATE_SEPARATE = "series_duplicate_separate"
    const val DUPLICATE_LINK = "series_duplicate_link"
    const val DUPLICATE_CANCEL = "series_duplicate_cancel"

    fun source(sourceId: String) = "series_sources_pill_$sourceId"

    fun sourceUnlink(sourceId: String) = "series_sources_unlink_$sourceId"

    fun candidate(sourceId: String) = "series_sources_candidate_$sourceId"

    fun result(mangaId: String) = "series_sources_result_$mangaId"

    // The confirmation of Mark all read and Mark all unread
    const val BULK_DIALOG = "series_bulk_dialog"
    const val BULK_CONFIRM = "series_bulk_confirm"
    const val BULK_CANCEL = "series_bulk_cancel"

    // The context menu of a chapter row
    const val ROW_MENU = "series_row_menu"
    const val ROW_MENU_MARK_READ = "series_row_menu_mark_read"
    const val ROW_MENU_MARK_UNREAD = "series_row_menu_mark_unread"
    const val ROW_MENU_MARK_UP_TO = "series_row_menu_mark_up_to"
    const val ROW_MENU_STAR = "series_row_menu_star"
    const val ROW_MENU_UNSTAR = "series_row_menu_unstar"
    const val DOWNLOAD_MENU = "series_download_menu"
    const val DOWNLOAD_MENU_ITEMS = "series_download_menu_items"
    const val DOWNLOAD_NEXT_5 = "series_download_next_5"
    const val DOWNLOAD_NEXT_10 = "series_download_next_10"
    const val DOWNLOAD_UNREAD = "series_download_unread"
    const val DOWNLOAD_ALL = "series_download_all"
    const val DOWNLOAD_DELETE_ALL = "series_download_delete_all"
    const val ROW_MENU_DOWNLOAD = "series_row_menu_download"
    const val ROW_MENU_CANCEL_DOWNLOAD = "series_row_menu_cancel_download"
    const val ROW_MENU_DELETE_DOWNLOAD = "series_row_menu_delete_download"

    // The question "Which chapter?"
    const val QUESTION_DIALOG = "series_question_dialog"
    const val QUESTION_LIST = "series_question_list"
    const val QUESTION_CANCEL = "series_question_cancel"

    fun group(name: String): String = "series_group_$name"

    /** The thin bar under a chapter the reader started and did not finish. */
    fun chapterProgress(chapterId: String): String = "series_progress_$chapterId"

    fun chapterDownload(chapterId: String): String = "series_download_$chapterId"

    fun chapterStar(chapterId: String): String = "series_star_$chapterId"

    /** One chapter of the question "Which chapter?". */
    fun questionChoice(chapterId: String): String = "series_question_choice_$chapterId"
}
