package moe.boundless.feature.shell.widgets

import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.design.AccentPalette
import moe.boundless.core.model.library.AccountStreak
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.LibraryRow
import moe.boundless.core.model.library.StreakMerge
import moe.boundless.core.model.security.SafetyLens
import moe.boundless.core.model.security.SafetySurface
import kotlin.time.Instant

/** Picks what the widgets show (the Flutter `pickWidgetEntries` and the streak), pure so it is tested alone. */
public object WidgetSnapshots {
    /** The titles the Library widgets list. The extra large one draws four covers. */
    public const val MAX_UPDATES: Int = 4

    /** The most Library titles handed to the system's search. */
    public const val MAX_TITLES: Int = 300

    /** How many days of reading the widgets chart. */
    public const val DAYS: Int = 28

    private const val HOURS = 24
    private const val MINUTE_MS = 60_000L

    /**
     * What may leave the app while App Lock is on: the streak and the minutes, which name nothing. The title in progress, the titles
     * with new episodes and the Library's titles stay behind the lock, so the Home Screen, the system's search and Siri show none.
     */
    public fun behindLock(snapshot: WidgetSnapshot): WidgetSnapshot =
        snapshot.copy(continueReading = null, newChapters = 0, updatedTitles = 0, updates = emptyList(), titles = emptyList())

    /**
     * The snapshot of [records] (any order) and [rows] (the Library titles, the ones with the most new chapters first). A title the Home Widget level
     * hides never feeds Continue Reading, and one it hides, or the Library hide removes, leaves the updates and their counts. The streak
     * is the account's when there is one, which counts every device; without it, the days this device has read.
     */
    public fun of(
        records: List<HistoryRecord>,
        rows: List<LibraryRow>,
        lens: SafetyLens,
        palette: AccentPalette,
        zone: TimeZone,
        nowEpochMillis: Long,
        account: AccountStreak? = null,
        hours: Map<Long, Long> = emptyMap(),
    ): WidgetSnapshot {
        // A chapter reread on a later day has one row, stamped with that day: the hours kept say the earlier days were read too.
        val readDays = records.map { dayOf(it.timestampEpochMillis, zone) }.toSet() + hours.keys.map { dayOf(it * 3_600_000L, zone) }
        val today = dayOf(nowEpochMillis, zone)
        val here = streak(readDays, today)
        val (daily, hourly) = minutes(records, today, zone)
        val latest =
            records
                .sortedByDescending { it.timestampEpochMillis }
                .firstOrNull { !lens.hides(SafetySurface.HomeWidget, it.series.sourceId, it.contentRating, mangaId = it.series.mangaId) }
        val updated =
            rows
                .filter { row ->
                    row.newChapterCount > 0 &&
                        !lens.hides(SafetySurface.HomeWidget, row.series.sourceId, row.contentRating, row.genres, row.series.mangaId) &&
                        !lens.hidesFromLibrary(row.series.sourceId, row.contentRating, row.genres, row.series.mangaId)
                }.sortedByDescending { it.newChapterCount }
        val titles =
            rows
                .filter { row ->
                    !lens.hides(SafetySurface.HomeWidget, row.series.sourceId, row.contentRating, row.genres, row.series.mangaId) &&
                        !lens.hidesFromLibrary(row.series.sourceId, row.contentRating, row.genres, row.series.mangaId)
                }.take(MAX_TITLES)
                .map {
                    WidgetTitle(
                        it.series,
                        it.title,
                        it.sourceLabel.takeIf { label -> label.isNotBlank() },
                        cover(it.coverUrl, it.series.sourceId, it.coverHeaders),
                    )
                }
        return WidgetSnapshot(
            continueReading = latest?.let(::continueOf),
            streakDays = StreakMerge.current(here, today in readDays, account, today),
            bestStreakDays = StreakMerge.longest(longest(readDays), account).coerceAtLeast(here),
            readToday = today in readDays || account?.lastReadEpochDay == today,
            dailyMinutes = daily,
            hourlyMinutes = hourly,
            newChapters = updated.sumOf { it.newChapterCount },
            updatedTitles = updated.size,
            updates =
                updated.take(MAX_UPDATES).map {
                    WidgetUpdate(it.series, it.title, it.newChapterCount, cover(it.coverUrl, it.series.sourceId, it.coverHeaders))
                },
            brand = palette.brand,
            accent = palette.accent,
            titles = titles,
        )
    }

    /**
     * The run of days read, ending today. A day with no reading yet does not break a run that reached yesterday: the reader still has the
     * day to keep it.
     */
    public fun streak(
        readDays: Set<Int>,
        today: Int,
    ): Int {
        var day = if (today in readDays) today else today - 1
        var length = 0
        while (day in readDays) {
            length++
            day--
        }
        return length
    }

    /**
     * The minutes read on each of the last [DAYS] days (the oldest first) and in each hour of the day. A chapter counts on the day and in
     * the hour it was last read, like the Stats tab, and a day with any reading is at least a minute so a short visit still shows.
     */
    public fun minutes(
        records: List<HistoryRecord>,
        today: Int,
        zone: TimeZone,
    ): Pair<List<Int>, List<Int>> {
        val dayMs = LongArray(DAYS)
        val dayHit = BooleanArray(DAYS)
        val hourMs = LongArray(HOURS)
        for (record in records) {
            val moment = Instant.fromEpochMilliseconds(record.timestampEpochMillis).toLocalDateTime(zone)
            val slot = DAYS - 1 - (today - moment.date.toEpochDays().toInt())
            if (slot !in 0 until DAYS) continue
            val ms = record.timeReadMs.coerceAtLeast(0L)
            dayMs[slot] += ms
            dayHit[slot] = true
            hourMs[moment.hour] += ms
        }
        val daily = List(DAYS) { if (dayHit[it]) ((dayMs[it] + MINUTE_MS / 2) / MINUTE_MS).toInt().coerceAtLeast(1) else 0 }
        val hourly = List(HOURS) { ((hourMs[it] + MINUTE_MS / 2) / MINUTE_MS).toInt() }
        return daily to hourly
    }

    /** The longest run of consecutive days in [readDays]. */
    public fun longest(readDays: Set<Int>): Int {
        var best = 0
        for (day in readDays) {
            if (day - 1 in readDays) continue
            var length = 1
            while (day + length in readDays) length++
            if (length > best) best = length
        }
        return best
    }

    private fun continueOf(record: HistoryRecord): WidgetContinue =
        WidgetContinue(
            series = record.series,
            title = record.title,
            chapter = record.chapterLabel.takeIf { it.isNotBlank() },
            source = record.sourceLabel.takeIf { it.isNotBlank() },
            progress = record.progressFraction.coerceIn(0.0, 1.0),
            cover = cover(record.coverUrl, record.series.sourceId, null),
        )

    private fun cover(
        url: String?,
        sourceId: String,
        headers: Map<String, String>?,
    ): ImageRef? = url?.takeIf { it.isNotBlank() }?.let { ImageRef(url = it, sourceId = sourceId, headers = headers) }

    private fun dayOf(
        epochMillis: Long,
        zone: TimeZone,
    ): Int =
        Instant
            .fromEpochMilliseconds(epochMillis)
            .toLocalDateTime(zone)
            .date
            .toEpochDays()
            .toInt()
}
