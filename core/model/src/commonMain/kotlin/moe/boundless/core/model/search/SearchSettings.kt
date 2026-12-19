package moe.boundless.core.model.search

import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceMedium

/** Which fields of a result the Search tab matches the query against (the Flutter `SearchMatchScope`). */
public enum class SearchMatchScope {
    /** Title, then author. */
    All,

    /** The title only. */
    Title,

    /** The author only. */
    Author,

    /** Title or author, with the titles that also have a matching tag first. */
    Tag,
    ;

    /** The name the option is stored under, the Flutter name. */
    public val storedName: String get() = name.lowercase()

    /** The way back from a stored name. */
    public companion object {
        /** The scope stored under [name], or [All] for a name this build does not know. */
        public fun ofStoredName(name: String?): SearchMatchScope = entries.firstOrNull { it.storedName == name } ?: All
    }
}

/** Which kind of source the Search tab asks (the Flutter `SearchContentKind`). */
public enum class SearchContentKind {
    All,
    Comics,
    Novels,
    ;

    /** The name the option is stored under, the Flutter name. */
    public val storedName: String get() = name.lowercase()

    /**
     * Whether a source of [medium] is asked for this kind. Comics is everything that is not a novel, and Novels includes a
     * source that offers both, the same split the Sources page uses.
     */
    public fun includes(medium: SourceMedium): Boolean =
        when (this) {
            All -> true
            Comics -> medium != SourceMedium.Novel
            Novels -> medium == SourceMedium.Novel || medium == SourceMedium.Both
        }

    /** The way back from a stored name. */
    public companion object {
        /** The kind stored under [name], or [All] for a name this build does not know. */
        public fun ofStoredName(name: String?): SearchContentKind = entries.firstOrNull { it.storedName == name } ?: All
    }
}

/**
 * How the Search tab searches: whether it keeps a history, which fields match, which kind of source is asked, which sources
 * are skipped, and whether a source with nothing to show still gets a row (the Flutter `SearchPreferencesStore`). Every default
 * is what the tab did before these options existed.
 */
public data class SearchSettings(
    val saveHistory: Boolean = true,
    val matchScope: SearchMatchScope = SearchMatchScope.All,
    val contentKind: SearchContentKind = SearchContentKind.All,
    /** Leaves a source with no matches out of the results. Off lists it with a "No results" row. */
    val hideEmptySources: Boolean = true,
    /** Ids of the sources the reader switched off for search. */
    val excludedSourceIds: Set<String> = emptySet(),
    /**
     * Also asks every source for the other names of the work (the romaji and the English title, from the title databases), so a
     * search in one name finds the sources that list the title under another.
     */
    val alternateNames: Boolean = true,
) {
    /** Whether any option limits which results a search can return. */
    public val narrowsSearch: Boolean
        get() = matchScope != SearchMatchScope.All || contentKind != SearchContentKind.All || excludedSourceIds.isNotEmpty()

    /** Whether the reader switched [sourceId] off for search. */
    public fun isExcluded(sourceId: String): Boolean = sourceId in excludedSourceIds

    /** A copy with [sourceId] switched off for search, or back on. */
    public fun withExcluded(
        sourceId: String,
        excluded: Boolean,
    ): SearchSettings = copy(excludedSourceIds = if (excluded) excludedSourceIds + sourceId else excludedSourceIds - sourceId)

    /**
     * The sources a search asks, in the order given: installed, switched on, not switched off for search, and of the kind the
     * Type option names. A source left out here is never queried.
     */
    public fun sourcesToSearch(installed: List<InstalledSource>): List<InstalledSource> =
        installed.filter {
            it.enabled &&
                !isExcluded(it.id) &&
                contentKind.includes(it.medium)
        }
}
