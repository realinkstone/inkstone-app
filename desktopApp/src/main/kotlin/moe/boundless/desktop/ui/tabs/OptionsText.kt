package moe.boundless.desktop.ui.tabs

import moe.boundless.desktop.ui.common.Tr

/**
 * The words of the Statistics options and the Recent Updates options: the English of the Android strings, with the wording of a mouse
 * and a keyboard where Android says tap.
 */
internal object OptionsText {
    // Statistics
    const val PERIOD = "Period"
    val PERIOD_WEEK: String get() = Tr.t("Week")
    val PERIOD_MONTH: String get() = Tr.t("Month")
    val PERIOD_THREE_MONTHS: String get() = Tr.t("3 Months")
    val PERIOD_ALL: String get() = Tr.t("All Time")
    const val TYPE = "Type"
    val TYPE_ALL: String get() = Tr.t("All")
    const val COLLECT_OFF = "Statistics are off."
    const val TIME_OF_DAY = "Time of Day"
    const val TIME_OF_DAY_NONE = "No reading logged for this period yet."
    const val COLLECT = "Reading statistics"
    const val COLLECT_NOTE = "Log time as you read."
    const val ESTIMATE = "Time left estimate"
    const val ESTIMATE_NOTE = "Time left on a title."

    fun mostActive(hour: String): String = "Most active around $hour"

    fun timeOfDayDescription(hour: String): String = "Reading by hour of day, busiest at $hour"

    // Updates
    const val UPDATES_OPTIONS = "Updates options"
    const val OPTIONS_TITLE = "Recent Updates"
    const val LIMIT = "Updates Feed Limit"
    const val GROUP = "Group Updates by Date"
    const val GROUP_NOTE = "Head each day with Today, Yesterday and so on."
    const val CLEAR = "Clear Updates Feed"
    const val CLEAR_NOTE = "Empty the feed, and optionally the new chapter badges."
    const val CLEAR_TITLE = "Clear the Updates Feed?"
    const val CLEAR_MESSAGE =
        "The feed empties. Your titles stay, and new chapters that arrive later are listed again. You can also clear the New badges on your Library."
    const val CLEAR_FEED = "Clear Feed"
    const val CLEAR_BADGES = "Clear Feed and Badges"
    const val CANCEL = "Cancel"
    const val DONE = "Done"
    const val CLEARED_OFFER = "Updates feed cleared"

    fun limitCaption(limit: Int): String = "The feed keeps the newest $limit titles"
}
