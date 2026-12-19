package moe.boundless.feature.search.fanout

import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.library.LibraryContentSettings
import moe.boundless.core.model.library.forLibrary
import moe.boundless.core.model.search.SearchSettings
import moe.boundless.feature.search.SearchEmptyReason
import moe.boundless.feature.search.SearchOptionsState
import moe.boundless.feature.search.SearchPhase
import moe.boundless.feature.search.SearchSourceOption

/**
 * What the stores last told the Search tab, and what is worked out from it: which sources are installed, which of those a search
 * asks, the options sheet and the content gates. Each part is null until its store has answered. Confined to the holder's lane.
 */
internal class SearchInputs {
    var sources: List<InstalledSource>? = null
    var rules: ContentRules? = null
    var libraryActions: LibraryContentSettings? = null
    var settings: SearchSettings? = null
    var recent: List<String> = emptyList()

    /** The installed sources that are switched on in the Sources page. */
    var enabled: List<InstalledSource> = emptyList()
        private set

    /** The sources a search asks, in the order of the Sources page: not locked, not switched off for search, of the kind asked. */
    var askable: List<InstalledSource> = emptyList()
        private set

    var askableIds: Set<String> = emptySet()
        private set

    /** The Search Options sheet. */
    var options: SearchOptionsState = SearchOptionsState()
        private set

    /** Whether the stores a search needs have answered. */
    val ready: Boolean get() = sources != null && rules != null && settings != null

    /** The gate of the browse rules, for the results, or null before the stores have answered. */
    fun browseGate(): SearchGate? {
        val list = sources ?: return null
        val current = rules ?: return null
        return SearchGate.of(current, list)
    }

    /** The gate of the Library's rules, for the suggestions, or null before the stores have answered. */
    fun libraryGate(): SearchGate? {
        val list = sources ?: return null
        val current = rules ?: return null
        val actions = libraryActions ?: return null
        return SearchGate.of(current.forLibrary(actions), list)
    }

    /** Works out the sources and the options from what the stores last said. */
    fun derive() {
        val list = sources
        val current = rules
        val prefs = settings
        enabled = list?.filter { it.enabled }.orEmpty()
        askable =
            if (list != null && current != null && prefs != null) {
                prefs.sourcesToSearch(list.filter { !current.isSourceLocked(it) })
            } else {
                emptyList()
            }
        askableIds = askable.mapTo(HashSet()) { it.id }
        deriveOptions()
    }

    /** Works out the options sheet again, after the saved searches changed. */
    fun deriveOptions() {
        val prefs = settings
        options =
            SearchOptionsState(
                settings = prefs ?: SearchSettings(),
                sources =
                    enabled.map {
                        SearchSourceOption(
                            sourceId = it.id,
                            name = it.name,
                            enabledForSearch = prefs?.isExcluded(it.id) != true,
                            skippedByType = prefs?.contentKind?.includes(it.medium) == false,
                        )
                    },
                savedSearchCount = recent.size,
            )
    }

    /**
     * Why the tab has no results to show, or null. A source switched off in the Sources page counts as not installed, as in the
     * Flutter screen, which lists the enabled ones only.
     */
    fun emptyReason(
        phase: SearchPhase,
        noSections: Boolean,
        anyFailed: Boolean,
    ): SearchEmptyReason? =
        when {
            !ready -> null
            enabled.isEmpty() -> SearchEmptyReason.NoSourcesInstalled
            askable.isEmpty() -> SearchEmptyReason.NoSourcesToSearch
            phase == SearchPhase.Done && noSections -> if (anyFailed) SearchEmptyReason.AllSourcesFailed else SearchEmptyReason.NoResults
            else -> null
        }
}

/** Whether [next] asks other sources or cuts an answer down differently, so the search on screen is out of date. */
internal fun SearchSettings.changesWhatIsAsked(next: SearchSettings): Boolean =
    matchScope != next.matchScope ||
        contentKind != next.contentKind ||
        excludedSourceIds != next.excludedSourceIds ||
        alternateNames != next.alternateNames
