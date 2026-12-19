package moe.boundless.desktop.ui.search

import moe.boundless.desktop.ui.common.Tr

/** The words of the Search tab. The sentences that depend on how many sources or results there are are functions. */
internal object SearchText {
    const val TITLE = "Search"
    const val REFRESH = "Search again"
    const val OPTIONS = "Search options"
    const val OPTIONS_ACTIVE = "Search options, some are on"
    val FIELD_CLEAR: String get() = Tr.t("Clear search text")
    const val RECENT = "Recent"
    const val RECENT_CLEAR = "Clear"
    const val RECENT_CLEAR_DESCRIPTION = "Clear recent searches"
    const val SUGGESTIONS = "In your library"

    const val NO_RESULTS = "No results"
    const val OPEN_TITLE = "Open"
    const val SHOW_COVER = "Show cover"
    const val ADD_TO_LIBRARY = "Add to library"
    const val REMOVE_FROM_LIBRARY = "Remove from library"
    const val COPY_TITLE = "Copy title"
    const val COPIED = "Copied the title."
    const val COVER_HIDDEN = "Cover hidden"
    const val IN_LIBRARY = "In library"
    const val SAVE_FAILED = "Could not change your library. Try again."

    const val SOURCES_RAIL = "Results by source"
    const val RAIL_SEARCHING = "Searching"
    const val RAIL_UNAVAILABLE = "Unavailable"
    const val RETRY = "Try again"
    const val CANCEL = "Cancel"

    const val INVITATION_TITLE = "Search across your sources"
    const val NO_SOURCES_TITLE = "No sources installed"
    const val NO_SOURCES_BODY = "Install a source under More, Sources to search it here."
    const val NO_SOURCES_ACTION = "Go to Sources"
    const val NOTHING_TO_SEARCH_TITLE = "No sources to search"
    const val NOTHING_TO_SEARCH_BODY = "Every source is switched off, or skipped by Type, in Search Options."
    const val NOTHING_TO_SEARCH_ACTION = "Search Options"
    const val NO_RESULTS_TITLE = "No results"
    const val FAILED_TITLE_ONE = "Could not reach that source."
    const val FAILED_TITLE_MANY = "Could not reach any source."
    const val FAILED_BODY = "Check your connection, then try again."

    const val OPTIONS_TITLE = "Search Options"
    const val OPTIONS_DONE = "Done"
    const val OPTIONS_HISTORY = "History"
    const val SAVE_HISTORY = "Save Search History"
    const val SAVE_HISTORY_ON = "Recent searches stay on this device"
    const val SAVE_HISTORY_OFF = "Searches are not saved"
    const val CLEAR_HISTORY = "Clear Search History"
    const val SAVED_NONE = "Nothing saved"
    const val MATCH_IN = "Match In"
    const val MATCH_NOTE = "Results need the query in their title or author"
    const val MATCH_TAG_NOTE = "Titles with a matching tag come first"
    const val TYPE = "Type"
    const val TYPE_NOTE = "Skips sources of the other kind."
    const val ALTERNATE_NAMES = "Search Alternate Names"
    const val ALTERNATE_NAMES_ON = "Also asks for the romaji and English names"
    const val ALTERNATE_NAMES_OFF = "Sources are asked for the name you typed only"
    const val HIDE_EMPTY = "Hide Sources With No Results"
    const val HIDE_EMPTY_ON = "Sources with no results are left out"
    const val HIDE_EMPTY_OFF = "A source with no results shows a line"
    const val SOURCES_TO_SEARCH = "Sources to Search"
    const val SOURCES_NONE = "No sources installed. Install one under More, Sources."
    const val SOURCES_NOTE = "A source switched off is never asked."
    const val SKIPPED_BY_TYPE = "Skipped by Type"

    /** How many names a sentence lists before it says "and N more". */
    private const val NAMES_SHOWN = 3

    /** The sources as one phrase: "your sources", "A", "A and B", "A, B, and C", or the first two and a count past three. */
    fun sourceList(names: List<String>): String =
        when {
            names.isEmpty() -> "your sources"
            names.size == 1 -> names[0]
            names.size == 2 -> "${names[0]} and ${names[1]}"
            names.size <= NAMES_SHOWN -> "${names.dropLast(1).joinToString(", ")}, and ${names.last()}"
            else -> "${names.take(2).joinToString(", ")}, and ${names.size - 2} more"
        }

    /** The hint of the empty field. */
    fun hint(names: List<String>): String = "Search ${sourceList(names)}"

    /** What the idle tab invites the reader to do. */
    fun invitationBody(names: List<String>): String = "Type a title or author to search ${sourceList(names)} at once."

    /** The line under a source's header: "No results", "1 result" or "N results". */
    fun resultCount(count: Int): String =
        when {
            count <= 0 -> NO_RESULTS
            count == 1 -> "1 result"
            else -> "$count results"
        }

    /** The chapter count under a title, or null for a source that gave none. Zero says nothing: a source that does not know it sends 0. */
    fun chapterCount(count: Int?): String? =
        when {
            count == null || count <= 0 -> null
            count == 1 -> "1 chapter"
            else -> "$count chapters"
        }

    /** The full page wait: "Searching A, B...", or the first two and a count when more than three sources are out. */
    fun searching(names: List<String>): String =
        if (names.size <= NAMES_SHOWN) {
            "Searching ${names.joinToString(", ")}..."
        } else {
            "Searching ${names.take(2).joinToString(", ")}, and ${names.size - 2} more..."
        }

    /** The notice above results that have come while other sources are still out. */
    fun alsoSearched(names: List<String>): String = "Also searched as: ${names.joinToString(", ")}"

    fun stillSearching(names: List<String>): String = "Still searching: ${names.joinToString(", ")}"

    /** The notice above the results when some sources failed and the rest answered. */
    fun failureNotice(names: List<String>): String {
        val list = names.joinToString(", ")
        return if (names.size == 1) {
            "$list is unavailable right now, showing what's available from the rest."
        } else {
            "$list are unavailable right now, showing what's available from the rest."
        }
    }

    /** The line under Clear Search History: "Nothing saved", "1 search saved" or "N searches saved". */
    fun savedCount(count: Int): String =
        when {
            count <= 0 -> SAVED_NONE
            count == 1 -> "1 search saved"
            else -> "$count searches saved"
        }

    /** The line under the header of the tab: how many results from how many sources, or how many sources are still out. */
    fun summary(
        results: Int,
        sources: Int,
        stillOut: Int,
    ): String? {
        val found =
            if (results > 0) {
                "${resultCount(results)} from ${if (sources == 1) "1 source" else "$sources sources"}"
            } else {
                null
            }
        val waiting = if (stillOut > 0) (if (stillOut == 1) "1 source still out" else "$stillOut sources still out") else null
        return listOfNotNull(found, waiting).joinToString(" · ").ifEmpty { null }
    }

    /** The row of a saved search: what a click does. */
    fun searchFor(query: String): String = "Search for $query"

    fun removeRecent(query: String): String = "Remove $query"

    fun openSuggestion(title: String): String = "Open $title"

    fun openSource(name: String): String = "Open $name"

    /** The message after a title was saved or removed from the cover menu. */
    fun saved(title: String): String = "Added $title to your library."

    fun removed(title: String): String = "Removed $title from your library."
}
