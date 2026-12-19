package moe.boundless.ui.app.updates

import moe.boundless.feature.library.tabs.UpdatesDay

/** Test tags of the Updates screen, shared by every platform's tests. */
public object UpdatesTags {
    public const val SCREEN: String = "updates_screen"
    public const val SUBTITLE: String = "updates_subtitle"
    public const val OPTIONS_BUTTON: String = "updates_options_button"
    public const val CHECK_BUTTON: String = "updates_check_button"
    public const val BACK: String = "updates_back"
    public const val LIST: String = "updates_list"
    public const val LOADING: String = "updates_loading"
    public const val EMPTY: String = "updates_empty"
    public const val EMPTY_ACTION: String = "updates_empty_action"
    public const val OPTIONS: String = "updates_options"
    public const val OPTIONS_DONE: String = "updates_options_done"
    public const val GROUP: String = "updates_group"
    public const val CLEAR: String = "updates_clear"
    public const val CLEAR_DIALOG: String = "updates_clear_dialog"
    public const val CLEAR_FEED: String = "updates_clear_feed"
    public const val CLEAR_BADGES: String = "updates_clear_badges"
    public const val CLEAR_CANCEL: String = "updates_clear_cancel"

    /** The tag of the row of the title [mangaId] of the source [sourceId]. */
    public fun row(
        sourceId: String,
        mangaId: String,
    ): String = "updates_row:$sourceId:$mangaId"

    /** The tag of the choice of the feed limit [limit]. */
    public fun limit(limit: Int): String = "updates_limit_$limit"

    /** The tag of the heading of the day [day]. */
    public fun day(day: UpdatesDay): String = "updates_day_${day.name.lowercase()}"
}
