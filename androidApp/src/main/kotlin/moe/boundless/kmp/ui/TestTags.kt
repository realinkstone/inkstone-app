package moe.boundless.kmp.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

/**
 * The test tags the benchmarks find nodes by, and no others: every other tag lives in the tags file of the feature that
 * uses it, built on [tag]. The benchmark module has no code dependency on the app, so these strings are the contract: a
 * rename here breaks the journeys, and `TestTagsTest` pins every one.
 */
internal object TestTags {
    const val TAB_LIBRARY = "tab_library"
    const val TAB_BROWSE = "tab_browse"
    const val TAB_SEARCH = "tab_search"
    const val TAB_HISTORY = "tab_history"
    const val TAB_UPDATES = "tab_updates"
    const val TAB_UPCOMING = "tab_upcoming"
    const val TAB_STATS = "tab_stats"
    const val TAB_COMMUNITY = "tab_community"

    /** The More tab. The Flutter name for it is settings, and the benchmarks have always called it so. */
    const val TAB_SETTINGS = "tab_settings"

    /** The Sources row of the More hub, which the benchmark journeys tap now that Sources is a page and not a tab. */
    const val MORE_SOURCES = "more_sources"
    const val SOURCES_LIST = "sources_list"
    const val ADD_REPO_FIELD = "add_repo_field"
    const val ADD_REPO_BUTTON = "add_repo_button"
    const val REPO_TERMS_CONFIRM = "repo_terms_confirm"
    const val REPO_TERMS_CANCEL = "repo_terms_cancel"
    const val CATALOG_LIST = "catalog_list"
    const val BROWSE_GRID = "browse_grid"
    const val BROWSE_SEARCH = "browse_search"
    const val SERIES_CHAPTERS = "series_chapters"
    const val CONTINUE_BUTTON = "continue_button"

    /** `repo_terms_check_<n>`, the n-th statement of the terms a repository is added under. */
    fun repoTermsCheck(index: Int): String = "repo_terms_check_$index"

    fun sourceRow(sourceId: String): String = "source_row_$sourceId"

    fun repoRow(repoUrl: String): String = "repo_row_$repoUrl"

    fun install(sourceId: String): String = "install_$sourceId"

    fun browseSource(sourceId: String): String = "browse_source_$sourceId"

    fun feedChip(feedId: String): String = "feed_chip_$feedId"

    fun titleCard(mangaId: String): String = "title_card_$mangaId"

    fun chapterRow(chapterId: String): String = "chapter_row_$chapterId"
}

/** Marks a node for a test or a benchmark. One helper, so a tag is never spelled as a bare `testTag` in a screen. */
internal fun Modifier.tag(tag: String): Modifier = testTag(tag)
