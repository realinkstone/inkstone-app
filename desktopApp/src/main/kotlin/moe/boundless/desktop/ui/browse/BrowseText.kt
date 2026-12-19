package moe.boundless.desktop.ui.browse

import moe.boundless.core.model.SourceMedium
import moe.boundless.desktop.ui.common.Tr
import moe.boundless.feature.browse.BrowseAvailability

/** The words of the Browse tab and of a source's page. */
internal object BrowseText {
    const val TITLE = "Browse"
    const val BOUNDLESS = "Boundless"
    const val SOURCES = "Sources"
    const val SOURCES_LIST = "Your sources"
    const val TAGLINE = "Your reading, on your terms."

    const val EMPTY_TITLE = "No sources installed"
    const val EMPTY_BODY = "Browse lists the sources you install. None ship with the app."
    const val EMPTY_ACTION = "Install a source in Sources"

    const val SEARCH_PLAIN = "Search"
    const val SEARCH_CLEAR = "Clear search"
    const val REFRESH = "Refresh"
    const val FILTER = "Filter by genre"
    const val FILTER_ACTIVE = "Filter by genre, a filter is on"
    const val FILTER_TITLE = "Genres"
    const val FILTER_CLEAR = "Clear"
    const val FILTER_FIRST_ONLY = "This source may use only the first one."
    const val FILTER_CYCLE_HINT = "Click a tag to include it, again to leave it out, a third time to clear it."
    const val FILTER_LEFT_OUT = "Left out"
    const val FILTER_NONE = "This source has no filters."
    const val FILTER_FAILED = "Could not load the filters."
    const val FILTER_LOADING = "Loading the filters"
    val LOADING_TITLES: String get() = Tr.t("Loading titles")
    const val PIN_FEED = "Pin feed to the front"
    const val UNPIN_FEED = "Unpin feed"
    const val PINNED = "Pinned"
    const val LOCKED = "Locked"

    const val NO_RESULTS_TITLE = "No results"
    const val NO_RESULTS_BODY = "Try a different search or filter."
    const val ALL_HIDDEN_TITLE = "Nothing to show yet"
    const val ALL_HIDDEN_BODY = "Titles loaded so far are hidden by your content settings."
    const val LOAD_MORE = "Load more"
    const val LOAD_FAILED_TITLE = "This source did not load"
    const val LOAD_FAILED_BODY = "Could not load this source."
    val RETRY: String get() = Tr.t("Try again")
    const val GO_BACK = "Go back"

    const val SEE_ALL = "See all"
    const val SEE_ALL_BACK = "Back to all feeds"
    const val SECTION_EMPTY = "Nothing in this feed right now."
    const val SECTION_FAILED = "This feed could not load."
    const val SECTION_RETRY = "Retry"
    const val LEDGER_CHAPTERS = "CH."

    val OPEN_TITLE: String get() = Tr.t("Open")
    val SHOW_COVER: String get() = Tr.t("Show cover")
    val ADD_TO_LIBRARY: String get() = Tr.t("Add to library")
    val REMOVE_FROM_LIBRARY: String get() = Tr.t("Remove from library")
    val COPY_TITLE: String get() = Tr.t("Copy title")
    val COVER_HIDDEN: String get() = Tr.t("Cover hidden")
    val IN_LIBRARY: String get() = Tr.t("In library")
    const val OPEN_IN_PAGE = "Open in its own page"
    val SCROLL_BACK: String get() = Tr.t("Scroll back")
    val SCROLL_ON: String get() = Tr.t("Scroll on")
    const val NEXT_SPOTLIGHT = "Next title"
    const val PREVIOUS_SPOTLIGHT = "Previous title"

    const val INFO_ABOUT_TITLE = "What Reader is"
    const val INFO_ABOUT_BODY = "A reader for content you bring yourself. It hosts nothing."
    const val INFO_ABOUT_MORE =
        "Reader is for content you bring yourself. It hosts nothing, and gives your comics, manga and novels one place to read."
    const val INFO_SOURCE_TITLE = "Add a source"
    const val INFO_SOURCE_BODY = "Sources are installed from a repository you choose. None ship with the app."
    const val INFO_HOW_TITLE = "How it works"
    val INFO_HOW_STEPS: List<String> =
        listOf(
            "Add a source or open a file you own",
            "Everything you bring in shows up here, organized for you",
            "Browse, download and read it all with the same reader",
        )
    const val INFO_NOTES_TITLE = "Good to know"
    const val INFO_NOTES_BODY = "Reader hosts no content. Your library stays on this device unless you turn on sync."
    const val INFO_NOTES_MORE =
        "Your library stays on this device unless you turn on sync. What you host or open from your own files is your decision."
    const val INFO_MORE = "More about this"

    val UNDO: String get() = Tr.t("Undo")
    val PAGE_FAILED: String get() = Tr.t("The next titles did not load")
    val IN_LIBRARY_LINE: String get() = Tr.t("In your library")
    val TILE_KEYS: String get() = Tr.t("Enter opens, A adds, Space previews")
    val VIEW_MODES: String get() = Tr.t("Layout")
    val DENSITY: String get() = Tr.t("Size of the covers")
    val FILTER_CHIPS: String get() = Tr.t("Filters in use")
    val CLEAR_ALL: String get() = Tr.t("Clear all")

    fun addedToLibrary(title: String): String = Tr.f("Added \"{0}\" to your library", title)

    fun titleCount(count: Int): String = if (count == 1) Tr.t("1 title") else Tr.f("{0} titles", count)

    fun searchChip(text: String): String = Tr.f("Search: {0}", text)

    /** The applied chip of a tag left out. */
    fun leftOutChip(name: String): String = Tr.f("Not {0}", name)

    /** "Search Alpha Scans", or a plain "Search" while no source is chosen. */
    fun searchHint(sourceName: String): String = if (sourceName.isEmpty()) SEARCH_PLAIN else "$SEARCH_PLAIN $sourceName"

    /** The line under a cover: "12 chapters", "1 chapter". */
    fun chapters(count: Int): String = if (count == 1) Tr.t("1 chapter") else Tr.f("{0} chapters", count)

    /** The word of one half of the comics or novels switch. `Both` is never offered, so it reads like comics. */
    fun mediumLabel(medium: SourceMedium): String = if (medium == SourceMedium.Novel) "Novels" else "Comics"

    /** The full page reason for a source that cannot be browsed. Ready and Loading have none. */
    fun explanation(availability: BrowseAvailability): String =
        when (availability) {
            BrowseAvailability.NotInstalled -> "This source is not installed."
            BrowseAvailability.Disabled -> "This source is turned off."
            BrowseAvailability.Locked -> "Restricted content is locked, so this source cannot be opened."
            BrowseAvailability.Loading, BrowseAvailability.Ready -> LOAD_FAILED_BODY
        }

    /** The subtitle of the tab: what the chosen source is, in a few words. */
    fun sourceFacts(
        language: String?,
        medium: SourceMedium,
    ): String =
        listOfNotNull(
            language?.takeIf { it.isNotBlank() }?.uppercase(),
            when (medium) {
                SourceMedium.Comics -> "Comics"
                SourceMedium.Novel -> "Novels"
                SourceMedium.Both -> "Comics and novels"
                SourceMedium.Video -> "Video"
            },
        ).joinToString(" · ")

    /** "3 titles starting with A", for the spine of a letter group. */
    fun letterTitles(
        count: Int,
        letter: String,
    ): String = if (count == 1) "1 title starting with $letter" else "$count titles starting with $letter"

    /** The message after a title was saved or removed from the cover menu. */
    fun saved(title: String): String = Tr.f("Added {0} to your library.", title)

    fun removed(title: String): String = Tr.f("Removed {0} from your library.", title)

    val SAVE_FAILED: String get() = Tr.t("Could not change your library. Try again.")
}
