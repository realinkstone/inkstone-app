package moe.boundless.kmp.benchmark

/** The package of the app under test. */
internal const val APP_PACKAGE = "moe.boundless"

/**
 * The resource ids the journeys find nodes by, which the app's shell exposes from its test tags. This module has no code
 * dependency on the app, so these strings are the contract: `TestTagsTest` in the app pins the same names, and a rename
 * has to change both. Ids built from a source or a title are kept as their prefix, because a journey does not know the id.
 */
internal object Tags {
    const val TAB_BROWSE = "tab_browse"

    /** The More tab. The name is the Flutter one, the Settings hub. */
    const val TAB_SETTINGS = "tab_settings"

    /** The Sources row of the More hub: Sources is a page pushed from it, not a tab. */
    const val MORE_SOURCES = "more_sources"
    const val SOURCES_LIST = "sources_list"
    const val ADD_REPO_FIELD = "add_repo_field"
    const val ADD_REPO_BUTTON = "add_repo_button"
    const val REPO_TERMS_CONFIRM = "repo_terms_confirm"

    /** `repo_terms_check_<n>`, one statement of the terms a repository is added under. */
    const val REPO_TERMS_CHECK_PREFIX = "repo_terms_check_"
    const val CATALOG_LIST = "catalog_list"
    const val BROWSE_GRID = "browse_grid"

    /** `install_<source id>`, the button of one catalog row. */
    const val INSTALL_PREFIX = "install_"

    /** `browse_source_<source id>`, the tile of one source in Browse. */
    const val BROWSE_SOURCE_PREFIX = "browse_source_"

    /** `title_card_<title id>`, one cover of the feed grid. */
    const val TITLE_CARD_PREFIX = "title_card_"

    /** `chapter_row_<chapter id>`, one row of a series page. */
    const val CHAPTER_ROW_PREFIX = "chapter_row_"
}
