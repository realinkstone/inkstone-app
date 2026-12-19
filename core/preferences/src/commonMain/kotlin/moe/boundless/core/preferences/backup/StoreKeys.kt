package moe.boundless.core.preferences.backup

/** The Flutter persistence keys the adapters and the sanitizing rules are written against, in one place. */
internal object StoreKeys {
    const val LIBRARY = "library_preferences_store_v1"
    const val HISTORY = "history_preferences_store_v1"
    const val LIBRARY_UPDATE = "library_update_preferences_store_v1"
    const val SEARCH = "search_preferences_store_v1"
    const val NAV_LAYOUT = "nav_layout_store_v1"
    const val SERIES_PAGE = "series_page_store_v1"
    const val COVER_PANORAMA = "cover_panorama_store_v1"
    const val MIGRATION = "migration_preferences_store_v1"
    const val CHAPTER_LIST = "chapter_list_preferences_store_v1"
    const val CONTENT = "content_settings_store_v1"
    const val READING = "reading_preferences_store_v1"
    const val TEXT_REPLACE = "text_replace_rules_store_v1"
    const val CHAPTER_BOOKMARKS = "chapter_bookmarks_store_v1"
    const val TITLE_OVERRIDES = "title_override_store_v1"
    const val UPDATES_FEED = "updates_feed_preferences_store_v1"
    const val STATISTICS = "statistics_preferences_store_v1"
    const val TRACK_AUTOMATION = "tracking_automation_store_v1"
    const val APP_LOCK = "app_lock_store_v1"
    const val PARENTAL_CONTROLS = "parental_controls_store_v1"
    const val SOURCE_SAFETY = "source_safety_preferences_store_v1"
    const val APP_THEME = "app_theme_store_v1"
    const val DOWNLOAD_PREFERENCES = "download_preferences_store_v1"
}
