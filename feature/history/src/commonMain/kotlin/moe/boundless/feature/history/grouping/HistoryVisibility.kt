package moe.boundless.feature.history.grouping

import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.HistoryLibraryScope
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.feature.history.HistoryFacetCounts
import moe.boundless.feature.history.HistoryFilters
import moe.boundless.feature.history.HistorySourcePill

/**
 * What the facets and the content rules read about a record beyond the record itself, as lookups so the logic stays pure. The
 * holder answers them from one pass over the records and the two bulk reads (the saved keys and the downloaded titles), so none
 * of them costs a query.
 */
internal class HistoryLookups(
    val inLibrary: (HistoryRecord) -> Boolean,
    val downloaded: (HistoryRecord) -> Boolean,
    /** What the content rules do to the title of the record: [ContentAction.Hide] drops it, [ContentAction.Blur] blurs its cover. */
    val action: (HistoryRecord) -> ContentAction,
)

/**
 * The records of [entries] that survive the content rules, every facet of [filters] and the [search] (the port of
 * `visibleHistoryEntries`, with the search folded in). The search matches the title and the chapter label ignoring case. A
 * record hidden by the rules is only left out of what is returned: nothing is deleted.
 */
internal fun visibleHistoryEntries(
    entries: List<HistoryRecord>,
    filters: HistoryFilters,
    lookups: HistoryLookups,
    search: String = "",
    /** The display title the reader gave a record's title, if any: the search finds it as well as the original. */
    ownTitle: (HistoryRecord) -> String? = { null },
): List<HistoryRecord> {
    val query = search.trim()
    val result = ArrayList<HistoryRecord>(entries.size)
    for (entry in entries) {
        if (lookups.action(entry) == ContentAction.Hide) continue
        when (filters.libraryScope) {
            HistoryLibraryScope.Any -> Unit
            HistoryLibraryScope.InLibrary -> if (!lookups.inLibrary(entry)) continue
            HistoryLibraryScope.NotInLibrary -> if (lookups.inLibrary(entry)) continue
        }
        if (filters.contentType == LibraryContentType.Comics && entry.isNovel) continue
        if (filters.contentType == LibraryContentType.Novels && !entry.isNovel) continue
        if (filters.sourceIds.isNotEmpty() && entry.series.sourceId !in filters.sourceIds) continue
        if (filters.downloadedOnly && !lookups.downloaded(entry)) continue
        if (query.isNotEmpty() && !entry.title.contains(query, ignoreCase = true) &&
            !entry.chapterLabel.contains(query, ignoreCase = true) &&
            ownTitle(entry)?.contains(query, ignoreCase = true) != true
        ) {
            continue
        }
        result += entry
    }
    return result
}

/**
 * Every source with a title in [entries], most titles first, then by name. A title counts once however many chapters of it have
 * a record. One pill per source id: the Flutter list merged a site that runs under several ids, which the design does not carry.
 */
internal fun historySourceOptions(entries: Iterable<HistoryRecord>): List<HistorySourcePill> {
    val titles = LinkedHashMap<String, MutableSet<String>>()
    val labels = HashMap<String, String>()
    for (entry in entries) {
        titles.getOrPut(entry.series.sourceId) { HashSet() } += entry.series.mangaId
        if (entry.series.sourceId !in labels) labels[entry.series.sourceId] = entry.sourceLabel.ifBlank { entry.series.sourceId }
    }
    return titles
        .map { (sourceId, ids) -> HistorySourcePill(sourceId, labels.getValue(sourceId), ids.size) }
        .sortedWith(
            compareByDescending<HistorySourcePill> { it.titleCount }
                .thenBy { it.label.lowercase() }
                .thenBy { it.sourceId },
        )
}

/** Titles in [entries] per facet pill, each title counted once. */
internal fun historyFacetCounts(
    entries: Iterable<HistoryRecord>,
    lookups: HistoryLookups,
): HistoryFacetCounts {
    val inLibrary = HashSet<SeriesRef>()
    val notInLibrary = HashSet<SeriesRef>()
    val downloaded = HashSet<SeriesRef>()
    val comics = HashSet<SeriesRef>()
    val novels = HashSet<SeriesRef>()
    for (entry in entries) {
        (if (lookups.inLibrary(entry)) inLibrary else notInLibrary) += entry.series
        if (lookups.downloaded(entry)) downloaded += entry.series
        (if (entry.isNovel) novels else comics) += entry.series
    }
    return HistoryFacetCounts(
        inLibrary = inLibrary.size,
        notInLibrary = notInLibrary.size,
        downloaded = downloaded.size,
        comics = comics.size,
        novels = novels.size,
    )
}
