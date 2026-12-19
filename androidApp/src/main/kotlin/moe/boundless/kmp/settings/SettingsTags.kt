package moe.boundless.kmp.settings

import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.kmp.ui.TestTags

/**
 * Test tags of the Settings tab. The tab itself is tagged `tab_settings` in `ui/TestTags.kt`; these are the controls on the
 * screen. The `settings_` prefix keeps them apart from the per source `sourcesettings_` tags.
 */
internal object SettingsTags {
    const val LIST = "settings_list"
    const val ADULT_SOURCES = "settings_adult_sources"
    const val AUTO_UPDATE = "settings_auto_update"
    const val CLEAR_LOGINS = "settings_clear_logins"
    const val CLEARING_LOGINS = "settings_clearing_logins"
    const val CLEAR_LOGINS_CONFIRM = "settings_clear_logins_confirm"
    const val CLEAR_LOGINS_CANCEL = "settings_clear_logins_cancel"

    /** The Sources row of the hub. The benchmarks tap it, so the name is the one in `ui/TestTags.kt`. */
    const val MORE_SOURCES = TestTags.MORE_SOURCES

    /** The Appearance row of the hub. */
    const val MORE_APPEARANCE = "more_appearance"
    const val MORE_ACCOUNT_SYNC = "more_account_sync"
    const val MORE_CONTENT = "more_content"
    const val MORE_SOURCE_PREFERENCES = "more_source_preferences"
    const val MORE_CONTACT = "more_contact"
    const val MORE_COMMUNITY = "more_community"
    const val MORE_VERSION = "more_version"
    const val MORE_WHATS_NEW = "more_whats_new"
    const val MORE_PRIVACY = "more_privacy"
    const val MORE_TERMS = "more_terms"
    const val MORE_MODERATION = "more_moderation"
    const val CONTENT_BACK = "content_back"
    const val CONTENT_LIST = "content_list"
    const val SOURCE_PREFERENCES_BACK = "source_preferences_back"
    const val SOURCE_PREFERENCES_LIST = "source_preferences_list"

    /** The Navigation row of the hub. */
    const val MORE_NAVIGATION = "more_navigation"

    /** The Library Updates row of the hub. */
    const val MORE_LIBRARY_UPDATES = "more_library_updates"
    const val MORE_RECENT_UPDATES = "more_recent_updates"
    const val MORE_UPCOMING = "more_upcoming"
    const val MORE_STATISTICS = "more_statistics"
    const val MORE_BACKUP = "more_backup"
    const val MORE_DOWNLOADS = "more_downloads"
    const val MORE_TRACKING = "more_tracking"
    const val MORE_APP_LOCK = "more_app_lock"
    const val MORE_PARENTAL = "more_parental"
    const val MORE_SOURCE_SAFETY = "more_source_safety"

    /** The search button of the hub's top bar. */
    const val SEARCH = "more_search"

    /** The Local Files row of the hub. */
    const val MORE_LOCAL_FILES = "more_local_files"

    /** The Servers row of the hub. */
    const val MORE_SERVERS = "more_servers"

    /** The Error Log row of the hub. */
    const val MORE_ERROR_LOG = "more_error_log"
    const val MORE_NOTIFICATIONS = "more_notifications"
    const val MORE_PERMISSIONS = "more_permissions"
    const val MORE_NETWORK = "more_network"
    const val MORE_TRANSLATION = "more_translation"

    /** One segment of a rating's Show, Blur and Hide control. */
    fun ratingChoice(
        rating: ContentRating,
        action: ContentAction,
    ): String = "settings_rating_${rating.name.lowercase()}_${action.name.lowercase()}"

    /** The line that says why a rating's control cannot be changed. */
    fun ratingLock(rating: ContentRating): String = "settings_rating_lock_${rating.name.lowercase()}"
}
