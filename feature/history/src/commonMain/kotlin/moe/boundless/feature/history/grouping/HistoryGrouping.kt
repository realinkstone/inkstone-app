package moe.boundless.feature.history.grouping

import kotlinx.datetime.TimeZone
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.HistorySortOrder
import moe.boundless.core.model.library.ResumeResolver
import moe.boundless.feature.history.RecencyBucket
import kotlin.time.Instant

/**
 * One group of the list, already reduced to one record per title. A null [bucket] is the one headerless list that a title or
 * progress order, or Group by Date off, gives.
 */
internal class GroupedSection(
    val bucket: RecencyBucket?,
    val entries: List<HistoryRecord>,
) {
    /** True for the headerless list. */
    val isFlat: Boolean get() = bucket == null
}

/** Only the two time orders can be headed by Today, Yesterday and so on. */
internal val HistorySortOrder.ordersByDate: Boolean
    get() = this == HistorySortOrder.LastRead || this == HistorySortOrder.OldestRead

/**
 * Whether [candidate] is further along than [current] by the rule of `ReadingHistory`'s anchor: the highest chapter number, the
 * newest of equals, and a record with no number only when none has one. Chapter ids settle a full tie so the answer does not
 * depend on the order the records arrive in.
 */
internal fun isFurther(
    candidate: HistoryRecord,
    current: HistoryRecord,
): Boolean {
    val a = candidate.chapterNumber
    val b = current.chapterNumber
    if (a != null && b == null) return true
    if (a == null && b != null) return false
    if (a != null && b != null && a != b) return a > b
    if (candidate.timestampEpochMillis != current.timestampEpochMillis) {
        return candidate.timestampEpochMillis > current.timestampEpochMillis
    }
    return candidate.chapterId < current.chapterId
}

/** The progress a record shows, 0 to 1. Read marks are not consulted: the list is built from two reads and no more (design 5.3). */
internal fun shownProgress(record: HistoryRecord): Double = ResumeResolver.shownProgress(record.progressFraction, markedRead = false)

/**
 * The port of `groupHistoryByRecency`: one record per title (keyed by source and manga id, so two sources' copies of one name
 * stay two), the furthest chapter as [isFurther] says, that record's time bucketing and ordering its title. [sort] picks the
 * order. Headers appear only for a date order with [grouped] on; otherwise the result is one headerless section. [progressOf]
 * feeds the progress order. Days are calendar days of [zone] seen from [now].
 */
internal fun groupHistoryByRecency(
    entries: List<HistoryRecord>,
    now: Instant,
    zone: TimeZone,
    sort: HistorySortOrder = HistorySortOrder.LastRead,
    grouped: Boolean = true,
    progressOf: (HistoryRecord) -> Double = HistoryRecord::progressFraction,
): List<GroupedSection> {
    val furthest = LinkedHashMap<SeriesRef, HistoryRecord>()
    for (entry in entries) {
        val current = furthest[entry.series]
        if (current == null || isFurther(entry, current)) furthest[entry.series] = entry
    }
    if (furthest.isEmpty()) return emptyList()

    val ordered = ordered(furthest.values, sort, progressOf)
    if (!sort.ordersByDate || !grouped) return listOf(GroupedSection(bucket = null, entries = ordered))

    val today = dayOf(now.toEpochMilliseconds(), zone)
    val byBucket = LinkedHashMap<RecencyBucket, MutableList<HistoryRecord>>()
    for (entry in ordered) {
        byBucket.getOrPut(recencyBucket(dayOf(entry.timestampEpochMillis, zone), today)) { ArrayList() } += entry
    }
    return byBucket.map { (bucket, rows) -> GroupedSection(bucket, rows) }
}

/**
 * Every record of [series] other than [shown], newest first: the row's accordion of other chapters, taken from the whole
 * history and not from what the list collapsed. [shown] is told apart by its chapter id, which is unique within a title.
 */
internal fun otherEntriesForTitle(
    all: List<HistoryRecord>,
    series: SeriesRef,
    shown: HistoryRecord,
): List<HistoryRecord> =
    all
        .filter { it.series == series && it.chapterId != shown.chapterId }
        .sortedWith(compareByDescending<HistoryRecord> { it.timestampEpochMillis }.thenBy { it.chapterId })

private class Candidate(
    val record: HistoryRecord,
    val lowerTitle: String,
    val progress: Double,
)

private fun ordered(
    titles: Collection<HistoryRecord>,
    sort: HistorySortOrder,
    progressOf: (HistoryRecord) -> Double,
): List<HistoryRecord> {
    val candidates =
        titles.map {
            Candidate(it, lowerTitle = it.title.lowercase(), progress = if (sort == HistorySortOrder.Progress) progressOf(it) else 0.0)
        }
    val newestFirst = compareByDescending<Candidate> { it.record.timestampEpochMillis }
    val comparator: Comparator<Candidate> =
        when (sort) {
            HistorySortOrder.LastRead -> newestFirst
            HistorySortOrder.OldestRead -> compareBy { it.record.timestampEpochMillis }
            HistorySortOrder.TitleAscending -> compareBy<Candidate> { it.lowerTitle }.then(newestFirst)
            HistorySortOrder.TitleDescending -> compareByDescending<Candidate> { it.lowerTitle }.then(newestFirst)
            HistorySortOrder.Progress -> compareByDescending<Candidate> { it.progress }.then(newestFirst)
        }
    // The title key settles what the order leaves tied, so equal moments keep one order across runs.
    val total = comparator.thenBy { it.record.series.sourceId }.thenBy { it.record.series.mangaId }
    return candidates.sortedWith(total).map { it.record }
}
