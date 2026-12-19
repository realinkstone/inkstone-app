package moe.boundless.feature.history.grouping

import kotlinx.datetime.TimeZone
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.HistorySortOrder
import moe.boundless.core.model.library.TitleOverrides
import moe.boundless.core.model.library.libraryKey
import moe.boundless.feature.history.HistoryChapterRow
import moe.boundless.feature.history.HistoryEmptyReason
import moe.boundless.feature.history.HistoryFacetCounts
import moe.boundless.feature.history.HistoryFilters
import moe.boundless.feature.history.HistoryRow
import moe.boundless.feature.history.HistorySection
import moe.boundless.feature.history.HistorySourcePill
import kotlin.math.roundToInt
import kotlin.time.Instant

private const val FULL_PERMILLE = 1000

/** Everything one pass over the history needs. The holder builds it from its stores and the visit's choices. */
internal class HistoryInputs(
    /** Every record, at most 3000, in any order. */
    val records: List<HistoryRecord>,
    /** The `libraryKey` of every saved title: the one bulk answer to which titles are saved. */
    val savedKeys: Set<String>,
    /** The titles with a downloaded chapter. */
    val downloaded: Set<SeriesRef>,
    val gate: HistoryGate,
    val sortOrder: HistorySortOrder,
    val groupByDate: Boolean,
    val search: String,
    val filters: HistoryFilters,
    /** The keys of the blurred covers the reader tapped. */
    val revealed: Set<String>,
    /** The keys of the titles whose other chapters are listed. */
    val expanded: Set<String>,
    val now: Instant,
    val zone: TimeZone,
    /** The display titles the reader gave: shown on the rows, and found by the search as well as the original. */
    val titles: TitleOverrides = TitleOverrides(),
    /** The covers the reader picked, by title key, as `file://` addresses. */
    val covers: Map<String, String> = emptyMap(),
)

/** What the tab shows, and the record behind each row for the events that name a row. */
internal class HistoryListing(
    val sections: List<HistorySection>,
    val titleCount: Int,
    val sourcePills: List<HistorySourcePill>,
    val facetCounts: HistoryFacetCounts,
    val emptyReason: HistoryEmptyReason?,
    /** The record each shown row stands for, by row key. */
    val shown: Map<String, HistoryRecord>,
) {
    companion object {
        /** Nothing to show, for [reason]. */
        fun empty(
            reason: HistoryEmptyReason?,
            pills: List<HistorySourcePill> = emptyList(),
            counts: HistoryFacetCounts = HistoryFacetCounts(),
        ): HistoryListing = HistoryListing(emptyList(), 0, pills, counts, reason, emptyMap())
    }
}

/** What is known about a title once, so a facet or a rule costs a lookup and no query. */
private class TitleFacts(
    val count: Int,
    val inLibrary: Boolean,
    val downloaded: Boolean,
    val action: ContentAction,
)

/**
 * The tab's list for [inputs] (design section 5.3): the content rules drop what they hide, the pills and the counts are made
 * over what is left, the facets and the search narrow it, and what remains is grouped, ordered and mapped to rows. Pure and
 * synchronous, so the holder runs it on the default dispatcher and a test runs it directly.
 */
internal fun buildHistory(inputs: HistoryInputs): HistoryListing {
    val facts = factsOf(inputs)
    val lookups =
        HistoryLookups(
            inLibrary = { facts.getValue(it.series).inLibrary },
            downloaded = { facts.getValue(it.series).downloaded },
            action = { facts.getValue(it.series).action },
        )
    val visibleAll = visibleHistoryEntries(inputs.records, HistoryFilters(), lookups)
    if (visibleAll.isEmpty()) return HistoryListing.empty(HistoryEmptyReason.NoHistory)
    val pills = historySourceOptions(visibleAll)
    val counts = historyFacetCounts(visibleAll, lookups)

    val narrowed =
        visibleHistoryEntries(visibleAll, inputs.filters, lookups, inputs.search) { inputs.titles[it.series]?.title }
    val grouped =
        groupHistoryByRecency(narrowed, inputs.now, inputs.zone, inputs.sortOrder, inputs.groupByDate, ::shownProgress)
    if (grouped.isEmpty()) return HistoryListing.empty(HistoryEmptyReason.NoMatches, pills, counts)

    val shown = HashMap<String, HistoryRecord>()
    val sections =
        grouped.map { section ->
            HistorySection(section.bucket, section.entries.map { rowOf(it, facts.getValue(it.series), inputs, shown) })
        }
    return HistoryListing(sections, shown.size, pills, counts, emptyReason = null, shown = shown)
}

private fun factsOf(inputs: HistoryInputs): Map<SeriesRef, TitleFacts> {
    val furthest = LinkedHashMap<SeriesRef, HistoryRecord>()
    val counts = HashMap<SeriesRef, Int>()
    for (record in inputs.records) {
        counts[record.series] = (counts[record.series] ?: 0) + 1
        val current = furthest[record.series]
        if (current == null || isFurther(record, current)) furthest[record.series] = record
    }
    val facts = HashMap<SeriesRef, TitleFacts>(furthest.size * 2)
    for ((series, record) in furthest) {
        facts[series] =
            TitleFacts(
                count = counts.getValue(series),
                inLibrary = libraryKey(series) in inputs.savedKeys,
                downloaded = series in inputs.downloaded,
                // The rating of the row the list shows for the title decides, so the pills and counts never move with a search.
                action = inputs.gate.actionOf(series.sourceId, record.contentRating, series.mangaId),
            )
    }
    return facts
}

private fun rowOf(
    record: HistoryRecord,
    facts: TitleFacts,
    inputs: HistoryInputs,
    shown: MutableMap<String, HistoryRecord>,
): HistoryRow {
    val key = libraryKey(record.series)
    shown[key] = record
    val expanded = key in inputs.expanded
    return HistoryRow(
        key = key,
        series = record.series,
        title = inputs.titles.displayTitle(record.series, record.title),
        sourceLabel = record.sourceLabel.ifBlank { record.series.sourceId },
        cover = inputs.covers[key]?.let { ImageRef(url = it) } ?: coverOf(record),
        chapterId = record.chapterId,
        chapterLabel = chapterLabelOf(record),
        timestampEpochMillis = record.timestampEpochMillis,
        progressPermille = permilleOf(shownProgress(record)),
        isNovel = record.isNovel,
        inLibrary = facts.inLibrary,
        otherChapterCount = facts.count - 1,
        otherChapters = if (expanded) otherChaptersOf(inputs.records, record) else emptyList(),
        expanded = expanded,
        coverBlurred = facts.action == ContentAction.Blur && key !in inputs.revealed,
    )
}

private fun otherChaptersOf(
    all: List<HistoryRecord>,
    shown: HistoryRecord,
): List<HistoryChapterRow> =
    otherEntriesForTitle(all, shown.series, shown).map {
        HistoryChapterRow(
            chapterId = it.chapterId,
            chapterLabel = chapterLabelOf(it),
            timestampEpochMillis = it.timestampEpochMillis,
            progressPermille = permilleOf(shownProgress(it)),
        )
    }

// A blank address is no cover: the view shows a placeholder instead of asking the image loader for nothing.
private fun coverOf(record: HistoryRecord): ImageRef? =
    record.coverUrl?.takeIf { it.isNotBlank() }?.let { ImageRef(url = it, sourceId = record.series.sourceId) }

/** The label of the chapter, or "Chapter N" by the place it had in the list when a source left it blank. */
internal fun chapterLabelOf(record: HistoryRecord): String = record.chapterLabel.ifBlank { "Chapter ${record.chapterIndex + 1}" }

private fun permilleOf(fraction: Double): Int = (fraction * FULL_PERMILLE).roundToInt().coerceIn(0, FULL_PERMILLE)
