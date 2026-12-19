package moe.boundless.ui.app.browse

/**
 * Test tags of the Browse tab, a source's page and the merged catalogue. The prefixes keep the pages apart: `browse_` for the tab and
 * the source page, `catalogue_` for All Sources and its grid.
 */
internal object BrowseTags {
    /** A kind of the catalogue of many sources in the bar: Comics or Novels. */
    fun kind(name: String): String = "browse_kind_$name"

    const val PAGE = "browse_page"
    const val GRID = "browse_grid"
    const val TABS = "browse_tabs"
    const val TABS_PINNED = "browse_tabs_pinned"
    const val INFO = "browse_info"
    const val INFO_ACTION = "browse_info_action"
    const val SEARCH_TOGGLE = "browse_search_toggle"
    const val SEARCH = "browse_search"
    const val SEARCH_CLOSE = "browse_search_close"
    const val SEARCH_CLEAR = "browse_search_clear"
    const val FILTER_BUTTON = "browse_filter"
    const val BACK = "browse_back"
    const val FEED_ROW = "browse_feed_row"
    const val SECTIONS = "browse_sections"
    const val HERO = "browse_hero"
    const val RANKED = "browse_ranked"
    const val UNAVAILABLE = "browse_unavailable"
    const val FAILED = "browse_failed"
    const val FAILED_ACTION = "browse_failed_action"
    const val EMPTY = "browse_empty"
    const val EMPTY_ACTION = "browse_empty_action"
    const val PULL = "browse_pull"
    const val SEE_ALL_BACK = "browse_see_all_back"
    const val SECURITY_CHECK = "browse_security_check"
    const val TAG_SHEET = "browse_tag_sheet"
    const val TAG_CLEAR = "browse_tag_clear"
    const val TAG_RETRY = "browse_tag_retry"
    const val LETTER_SHEET = "browse_letter_sheet"

    fun tab(key: String): String = "browse_tab_$key"

    fun card(
        sourceId: String,
        titleId: String,
    ): String = "browse_card_${sourceId}_$titleId"

    fun feed(feedId: String): String = "browse_feed_$feedId"

    fun seeAll(feedId: String): String = "browse_see_all_$feedId"

    fun section(feedId: String): String = "browse_section_$feedId"

    fun sectionRetry(feedId: String): String = "browse_section_retry_$feedId"

    fun heroPlay(titleId: String): String = "browse_hero_play_$titleId"

    fun tag(tagId: String): String = "browse_tag_$tagId"
}

/** Test tags of the merged catalogue: the All Sources page and its grid. */
internal object CatalogueTags {
    const val PAGE = "catalogue_page"
    const val REFRESH = "catalogue_refresh"
    const val PROGRESS = "catalogue_progress"
    const val EMPTY = "catalogue_empty"
    const val EMPTY_ACTION = "catalogue_empty_action"
    const val GRID_PAGE = "catalogue_grid_page"
    const val GRID = "catalogue_grid"
    const val GRID_EMPTY = "catalogue_grid_empty"
    const val COUNT = "catalogue_count"
    const val SEARCH = "catalogue_search"
    const val SEARCH_FIELD = "catalogue_search_field"
    const val BACK = "catalogue_back"
    const val TAG_CLEAR = "catalogue_tag_clear"

    fun card(id: String): String = "catalogue_card_$id"

    fun section(key: String): String = "catalogue_section_$key"

    fun order(name: String): String = "catalogue_order_$name"
}
