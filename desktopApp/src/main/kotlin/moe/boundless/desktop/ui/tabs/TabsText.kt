package moe.boundless.desktop.ui.tabs

import moe.boundless.desktop.ui.common.Tr

/**
 * The words of the Updates, Upcoming and Stats pages: the English of the Android strings, with the wording of a mouse and a keyboard
 * where Android says hold or tap.
 */
internal object TabsText {
    val LOADING: String get() = Tr.t("Loading")

    // Updates
    const val UPDATES_TITLE = "Updates"
    val UPDATES_NONE: String get() = Tr.t("All caught up")
    const val UPDATES_CHECK = "Check for updates"
    const val UPDATES_CHECK_TIP = "Check for updates (F5)"
    const val UPDATES_CHECKING = "Checking your library"
    val DAY_TODAY: String get() = Tr.t("Today")
    val DAY_YESTERDAY: String get() = Tr.t("Yesterday")
    val DAY_WEEK: String get() = Tr.t("This week")
    val DAY_EARLIER: String get() = Tr.t("Earlier")
    const val UPDATES_EMPTY_TITLE = "You are all caught up"
    const val UPDATES_EMPTY_BODY = "New chapters from your library show up here, newest first."
    const val UPDATES_EMPTY_ACTION = "Check now"

    fun updatesSubtitle(count: Int): String =
        if (count ==
            1
        ) {
            Tr.t("1 title with new chapters")
        } else {
            Tr.f("{0} titles with new chapters", count)
        }

    fun newChapters(count: Int): String = if (count == 1) Tr.t("1 new chapter") else Tr.f("{0} new chapters", count)

    // Rows
    val ROW_OPEN: String get() = Tr.t("Open title")
    val ROW_COPY: String get() = Tr.t("Copy title")
    val COPIED: String get() = Tr.t("Title copied")
    val PINNED: String get() = Tr.t("Pinned")

    // Upcoming
    const val UPCOMING_TITLE = "Upcoming"
    val UPCOMING_NONE: String get() = Tr.t("Nothing predicted")
    const val UPCOMING_SETTINGS = "Upcoming settings"
    val LATE: String get() = Tr.t("Late")
    val STALLED: String get() = Tr.t("Stalled")
    val TODAY: String get() = Tr.t("Today")
    val TOMORROW: String get() = Tr.t("Tomorrow")
    val CHIP_TODAY: String get() = Tr.t("Today")
    val EVERY_DAY: String get() = Tr.t("Every day")
    val EVERY_WEEK: String get() = Tr.t("Every week")
    val EVERY_TWO_WEEKS: String get() = Tr.t("Every 2 weeks")
    val HIATUS: String get() = Tr.t("On hiatus")
    val CONFIDENCE_HIGH: String get() = Tr.t("Very reliable")
    val CONFIDENCE_MEDIUM: String get() = Tr.t("Steady")
    val CONFIDENCE_LOW: String get() = Tr.t("A guess")
    const val HIDDEN_ADJUST = "Adjust"
    const val MENU_HIDE = "Stop predicting this title"
    const val UNDO = "Undo"
    const val UNDO_DISMISS = "Dismiss"
    val EMPTY_NOTHING_TITLE: String get() = Tr.t("Nothing predicted yet")
    val EMPTY_NOTHING_BODY: String get() = Tr.t("Predictions appear once a title has a few dated chapters.")
    val EMPTY_HIDDEN_TITLE: String get() = Tr.t("Your settings hide everything")
    val EMPTY_HIDDEN_BODY: String get() = Tr.t("Titles have predictions, but the rules you set leave all of them out.")
    val EMPTY_SOON_TITLE: String get() = Tr.t("Nothing is due soon")
    val EMPTY_SOON_BODY: String get() = Tr.t("The predictions are all further off than you asked to see.")
    const val EMPTY_ADJUST = "Adjust settings"

    fun upcomingSubtitle(count: Int): String = if (count == 1) Tr.t("1 title expected") else Tr.f("{0} titles expected", count)

    fun chipIn(days: Int): String = Tr.f("in {0}d", days)

    fun chipLate(days: Int): String = Tr.f("{0}d late", days)

    fun everyDays(days: Int): String = Tr.f("Every {0} days", days)

    fun everyWeekday(day: String): String = Tr.f("Every {0}", day)

    fun everyOtherWeekday(day: String): String = Tr.f("Every other {0}", day)

    fun unread(count: Int): String = Tr.f("{0} unread", count)

    fun hiddenNote(count: Int): String =
        if (count ==
            1
        ) {
            Tr.t("1 title is hidden by your settings")
        } else {
            Tr.f("{0} titles are hidden by your settings", count)
        }

    fun hiddenMessage(title: String): String = "$title will not be predicted"

    // Upcoming settings
    const val SETTINGS_TITLE = "Upcoming settings"
    const val SETTINGS_PREDICT = "What to predict"
    const val SETTINGS_HORIZON = "Look ahead"
    const val SETTINGS_QUALITY = "Prediction quality"
    const val QUALITY_ANY = "Any"
    const val QUALITY_STEADY = "Steady"
    const val QUALITY_CLOCKWORK = "Clockwork"
    val QUALITY_ANY_CAPTION: String get() = Tr.t("Every estimate, guesses included")
    val QUALITY_STEADY_CAPTION: String get() = Tr.t("Titles with a regular rhythm")
    val QUALITY_CLOCKWORK_CAPTION: String get() = Tr.t("Only titles that never miss")
    const val SETTINGS_SECTIONS = "Sections"
    const val SETTINGS_LATE = "Show late titles"
    val LATE_ON: String get() = Tr.t("Titles past their day are listed as Late")
    val LATE_OFF: String get() = Tr.t("Titles past their day are left out")
    const val SETTINGS_STALLED = "Show stalled and hiatus titles"
    val STALLED_ON: String get() = Tr.t("Titles far past their rhythm or on hiatus get a section")
    val STALLED_OFF: String get() = Tr.t("Titles far past their rhythm or on hiatus are left out")
    const val SETTINGS_TITLES = "Which titles"
    const val SETTINGS_STARTED = "Only titles I have started"
    val STARTED_ON: String get() = Tr.t("Titles you never opened are left out")
    val STARTED_OFF: String get() = Tr.t("Titles you never opened are listed too")
    const val SETTINGS_BACKLOG = "Backlog limit"
    val BACKLOG_OFF: String get() = Tr.t("Off")
    val BACKLOG_CAPTION_OFF: String get() = Tr.t("Titles are listed however much is unread")
    const val SETTINGS_PINNED = "Pinned titles only"
    val PINNED_ON: String get() = Tr.t("Only the titles you pinned are listed")
    val PINNED_OFF: String get() = Tr.t("Pinned and unpinned titles are listed")
    const val SETTINGS_FILTERS = "Leave out"
    const val SETTINGS_SHELVES = "Shelves"
    val ALL_LISTED: String get() = Tr.t("All listed")
    const val SHELVES_NOTE = "A title is left out when every shelf it is on is switched off"
    const val SHELVES_HELP = "Switch off a shelf to keep its titles out of Upcoming, such as a shelf of series you read in bulk."
    const val UNCATEGORIZED = "Titles on no shelf"
    const val SETTINGS_SOURCES = "Sources"
    const val SOURCES_NOTE = "For a source whose upload times do not say when a chapter really came out"
    const val SOURCES_HELP = "Switch off a source to keep its titles out of Upcoming."
    const val SETTINGS_HIDDEN = "Hidden titles"
    const val HIDDEN_NONE = "None. Right click a title in Upcoming to stop predicting it"
    const val HIDDEN_HELP = "These titles are not predicted. Show one again to bring it back."
    const val HIDDEN_SHOW = "Show again"
    const val HIDDEN_SHOW_ALL = "Show all again"
    const val RESET = "Reset to defaults"
    const val RESET_NOTE = "Puts every setting back, the hidden titles included"
    const val RESET_ASK = "Reset the Upcoming settings?"
    const val SETTINGS_HOW = "Next chapters are predicted from the release dates of each title. Shelves with update checks off get none."
    const val DONE = "Done"

    fun horizon(days: Int): String = "${days}d"

    fun horizonCaption(days: Int): String = "Titles expected within $days days"

    fun backlog(chapters: Int): String = chapters.toString()

    fun backlogCaption(chapters: Int): String = Tr.f("Titles with more than {0} unread chapters are left out", chapters)

    fun someListed(
        on: Int,
        total: Int,
    ): String = Tr.f("{0} of {1} listed", on, total)

    fun hiddenCount(count: Int): String = if (count == 1) "1 title" else "$count titles"

    // Stats
    const val STATS_TITLE = "Stats"
    const val TIME_READ = "Time read"
    const val STREAK = "Day streak"
    const val LONGEST = "Longest streak"
    const val CHAPTERS = "Chapters read"
    const val IN_LIBRARY = "In your library"
    const val WEEK = "Last two weeks"
    const val YEAR = "Last year"
    const val YEAR_END = "Today"
    const val YEAR_DESCRIPTION = "A year of reading, a square for each day, brighter for more time read"

    fun yearDaysRead(count: Int): String = if (count == 1) "1 day read" else "$count days read"

    const val THIS_WEEK = "This week"

    fun vsLastWeek(time: String): String = "vs last week · $time this week"

    fun thisWeekOnly(time: String): String = "$time this week"

    const val LAST_WEEK = "Last week"
    const val HABITS = "Habits"
    const val BUSIEST = "Busiest day"
    const val AVERAGE = "On a reading day"
    const val DAYS_READ = "Days read"
    const val SPLIT = "Comics and novels"
    val COMICS: String get() = Tr.t("Comics")
    val NOVELS: String get() = Tr.t("Novels")
    const val TOP = "Most read"
    const val STATS_EMPTY_TITLE = "Nothing read yet"
    const val STATS_EMPTY_BODY = "Read a chapter and your time, streaks and favorites show up here."
    const val BARS_DESCRIPTION = "Time read on each of the last 14 days"
    val NO_DAY: String get() = Tr.t("-")

    fun days(count: Int): String = if (count == 1) "1 day" else "$count days"
}
