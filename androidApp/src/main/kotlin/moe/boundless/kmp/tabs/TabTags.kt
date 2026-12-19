package moe.boundless.kmp.tabs

/** The test tags of the Updates, Upcoming and Stats tabs. */
internal object TabTags {
    const val UPDATES_LIST = "updates_list"
    const val UPDATES_CHECK = "updates_check"
    const val UPDATES_OPTIONS_BUTTON = "updates_options_button"
    const val UPDATES_OPTIONS = "updates_options"
    const val UPDATES_GROUP = "updates_group"
    const val UPDATES_CLEAR = "updates_clear"
    const val UPDATES_CLEAR_FEED = "updates_clear_feed"
    const val UPDATES_CLEAR_BADGES = "updates_clear_badges"

    fun updatesLimit(limit: Int): String = "updates_limit_$limit"

    const val UPCOMING_LIST = "upcoming_list"
    const val UPCOMING_SETTINGS = "upcoming_settings"
    const val UPCOMING_BACK = "upcoming_back"
    const val UPCOMING_UNDO = "upcoming_undo"
    const val UPCOMING_SETTINGS_LIST = "upcoming_settings_list"
    const val UPCOMING_SETTINGS_BACK = "upcoming_settings_back"
    const val STATS_LIST = "stats_list"
    const val STATS_BACK = "stats_back"
    const val STATS_CONTROLS = "stats_controls"
    const val STATS_PERIOD = "stats_period"
    const val STATS_KIND = "stats_kind"
    const val STATS_COLLECT_OFF = "stats_collect_off"
    const val STATS_TIME_OF_DAY = "stats_time_of_day"
    const val STATS_COLLECT = "stats_collect"
    const val STATS_ESTIMATE = "stats_estimate"
}
