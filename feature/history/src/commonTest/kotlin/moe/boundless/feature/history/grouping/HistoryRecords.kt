package moe.boundless.feature.history.grouping

import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.UtcOffset
import kotlinx.datetime.asTimeZone
import kotlinx.datetime.toInstant
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.HistorySortOrder
import moe.boundless.core.model.library.LibraryContentSettings
import moe.boundless.core.model.library.TitleOverrides
import moe.boundless.core.model.library.forLibrary
import moe.boundless.feature.history.HistoryFilters
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/** A zone that is neither UTC nor a whole hour from it, so a test that forgets the zone fails. No tz database is needed. */
internal val ZONE: TimeZone = UtcOffset(hours = 5, minutes = 30).asTimeZone()

/** The moment of the Flutter fixtures: Wednesday, June 17 2026, local noon. */
internal val NOW: Instant = at(2026, 6, 17, 12)

/** The source the titles of a test come from. */
internal const val SRC = "toonily"

/** A local moment of [ZONE]. */
internal fun at(
    year: Int,
    month: Int,
    day: Int,
    hour: Int = 12,
    minute: Int = 0,
    second: Int = 0,
): Instant = LocalDateTime(year, month, day, hour, minute, second).toInstant(ZONE)

/** [NOW] moved back by [hours]. */
internal fun hoursAgo(hours: Int): Instant = NOW - hours.hours

/** [NOW] moved back by [days] whole days. */
internal fun daysAgo(days: Int): Instant = NOW - days.days

/** The series of title [id] of [source]. */
internal fun seriesOf(
    id: String,
    source: String = SRC,
): SeriesRef = SeriesRef(source, id)

/**
 * A history record with defaults, so a test names only what it cares about. The title is also the manga id unless [manga] says
 * otherwise, as in the Flutter fixtures, and the chapter id is `c<number>` or `c1`.
 */
internal fun rec(
    title: String,
    read: Instant = NOW,
    number: Double? = null,
    source: String = SRC,
    manga: String = title,
    chapter: String = if (number != null) "c${number.toInt()}" else "c1",
    label: String = if (number != null) "Chapter ${number.toInt()}" else "Chapter 1",
    progress: Double = 0.5,
    novel: Boolean = false,
    rating: ContentRating? = null,
    sourceLabel: String = source,
    cover: String? = null,
    timeReadMs: Long = 0L,
    index: Int = 0,
): HistoryRecord =
    HistoryRecord(
        series = SeriesRef(source, manga),
        chapterId = chapter,
        sourceLabel = sourceLabel,
        title = title,
        chapterLabel = label,
        chapterIndex = index,
        chapterNumber = number,
        progressFraction = progress,
        timeReadMs = timeReadMs,
        isNovel = novel,
        timestampEpochMillis = read.toEpochMilliseconds(),
        updatedAtEpochMillis = read.toEpochMilliseconds(),
        coverUrl = cover,
        contentRating = rating,
    )

/** The inputs of one build with defaults: nothing saved, nothing downloaded, the rules of a fresh install, [NOW] and [ZONE]. */
internal fun historyInputs(
    records: List<HistoryRecord>,
    saved: Set<String> = emptySet(),
    downloaded: Set<SeriesRef> = emptySet(),
    rules: ContentRules = ContentRules(),
    actions: LibraryContentSettings = LibraryContentSettings(),
    installed: List<InstalledSource> = emptyList(),
    sort: HistorySortOrder = HistorySortOrder.LastRead,
    groupByDate: Boolean = true,
    search: String = "",
    filters: HistoryFilters = HistoryFilters(),
    revealed: Set<String> = emptySet(),
    expanded: Set<String> = emptySet(),
    titles: TitleOverrides = TitleOverrides(),
    covers: Map<String, String> = emptyMap(),
): HistoryInputs =
    HistoryInputs(
        records = records,
        savedKeys = saved,
        downloaded = downloaded,
        gate = HistoryGate.of(rules.forLibrary(actions), installed),
        sortOrder = sort,
        groupByDate = groupByDate,
        search = search,
        filters = filters,
        revealed = revealed,
        expanded = expanded,
        now = NOW,
        zone = ZONE,
        titles = titles,
        covers = covers,
    )
