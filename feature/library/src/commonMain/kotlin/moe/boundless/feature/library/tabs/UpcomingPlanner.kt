package moe.boundless.feature.library.tabs

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.library.ReleaseConfidence
import moe.boundless.core.model.library.ReleaseDays
import moe.boundless.core.model.library.UpcomingSettings
import moe.boundless.core.model.library.libraryKey
import moe.boundless.data.library.upcoming.UpcomingTitle
import kotlin.math.roundToInt
import kotlin.time.Instant

/** What the rules made of the titles with a prediction. */
internal class UpcomingPlan(
    val late: List<UpcomingRow>,
    val days: List<UpcomingDay>,
    val stalled: List<UpcomingRow>,
    /** Titles with a prediction that the settings left out, or that are further off than the horizon. */
    val hidden: Int,
    /** Of [hidden], the titles only the horizon left out. */
    val beyondHorizon: Int,
) {
    val shown: Int get() = late.size + days.sumOf { it.rows.size } + stalled.size
}

/**
 * Turns the stored estimates into what the Upcoming tab lists, under the reader's settings. Pure: the same titles, settings, time
 * and zone always give the same plan, so each rule is tested alone.
 *
 * The date of a title is its own rhythm (newest chapter plus the usual gap) moved to the weekday most of its chapters landed on
 * when it has one, so a weekly title is predicted on its day and not an upload time away from it. A title that is late is Late; one
 * far past its own rhythm, or on hiatus, is Stalled, which the settings may leave out, so a dead series does not sit in the list.
 */
internal object UpcomingPlanner {
    private const val DAY_MS = 24L * 60 * 60 * 1000
    private const val WEEKDAYS = 7
    private const val MIN_SNAP_INTERVAL_DAYS = 5
    private const val SNAP_REACH = 3
    private const val STALLED_INTERVALS = 3
    private const val MIN_STALLED_DAYS = 14
    private const val MAX_STALLED_DAYS = 120
    private const val HALF = 2

    fun plan(
        titles: List<UpcomingTitle>,
        settings: UpcomingSettings,
        nowEpochMillis: Long,
        zone: TimeZone,
    ): UpcomingPlan {
        val today = ReadingDays.dayOf(nowEpochMillis, zone)
        val late = ArrayList<UpcomingRow>()
        val stalled = ArrayList<UpcomingRow>()
        val byDay = HashMap<Int, MutableList<UpcomingRow>>()
        var hidden = 0
        var beyondHorizon = 0
        for (title in titles) {
            if (!allows(title, settings)) {
                hidden++
                continue
            }
            val row = rowOf(title, nowEpochMillis, today, zone)
            val dueDay = today + row.daysAway
            val placed =
                when {
                    row.daysAway < 0 -> {
                        placeOverdue(row, title, nowEpochMillis, settings, late, stalled)
                    }

                    row.daysAway > settings.horizonDays -> {
                        beyondHorizon++
                        false
                    }

                    else -> {
                        byDay.getOrPut(dueDay) { ArrayList() } += row
                        true
                    }
                }
            if (!placed) hidden++
        }
        val days =
            byDay.keys.sorted().map { day ->
                val rows =
                    byDay
                        .getValue(
                            day,
                        ).sortedWith(compareBy<UpcomingRow> { it.expectedAtEpochMillis }.thenBy { it.title.lowercase() })
                UpcomingDay(epochDay = day, weekday = ReadingDays.weekdayOf(day), daysAway = day - today, rows = rows)
            }
        return UpcomingPlan(
            late = late.sortedBy { it.expectedAtEpochMillis },
            days = days,
            stalled = stalled.sortedBy { it.expectedAtEpochMillis },
            hidden = hidden,
            beyondHorizon = beyondHorizon,
        )
    }

    // Whether the settings keep [title] in the tab at all, before its date is looked at.
    private fun allows(
        title: UpcomingTitle,
        settings: UpcomingSettings,
    ): Boolean {
        val key = libraryKey(title.series)
        val status = title.shownStatus
        return when {
            key in settings.hiddenTitles -> false
            status == MangaStatus.Completed || status == MangaStatus.Cancelled -> false
            title.estimate.confidence.rank() < settings.minimumConfidence.rank() -> false
            settings.onlyStarted && title.readCount <= 0 && title.lastReadAtEpochMillis <= 0L -> false
            settings.maxBacklog > UpcomingSettings.NO_LIMIT && title.unreadCount > settings.maxBacklog -> false
            settings.pinnedOnly && !title.pinned -> false
            title.series.sourceId in settings.skippedSourceIds -> false
            !onAShelfThatIsListed(title, settings) -> false
            else -> true
        }
    }

    // A title on shelves is listed while one of them is; one on none follows the Uncategorized switch.
    private fun onAShelfThatIsListed(
        title: UpcomingTitle,
        settings: UpcomingSettings,
    ): Boolean =
        if (title.categoryIds.isEmpty()) {
            settings.includeUncategorized
        } else {
            title.categoryIds.any {
                it !in
                    settings.skippedCategoryIds
            }
        }

    private fun rowOf(
        title: UpcomingTitle,
        nowEpochMillis: Long,
        today: Int,
        zone: TimeZone,
    ): UpcomingRow {
        val estimate = title.estimate
        val expected = expectedAt(title, zone)
        val intervalDays = (estimate.intervalMs.toDouble() / DAY_MS).roundToInt().coerceAtLeast(1)
        val window = if (estimate.deviationMs >= DAY_MS / HALF) ((estimate.deviationMs + DAY_MS / HALF) / DAY_MS).toInt() else 0
        return UpcomingRow(
            series = title.series,
            title = title.title,
            sourceLabel = title.sourceLabel,
            coverUrl = title.coverUrl,
            coverHeaders = title.coverHeaders,
            pinned = title.pinned,
            unreadCount = title.unreadCount,
            expectedAtEpochMillis = expected,
            daysAway = ReadingDays.dayOf(expected, zone) - today,
            intervalDays = intervalDays,
            weekdays = weekdaysOf(title, intervalDays),
            windowDays = window.coerceAtMost(intervalDays / HALF),
            confidence = estimate.confidence,
            onHiatus = title.shownStatus == MangaStatus.Hiatus,
        )
    }

    /**
     * The expected time of [title]'s next chapter: the date its rhythm gives, moved to the nearest day within three days of it that
     * is the weekday most of its chapters landed on. Only for a title that comes out about weekly or slower (a daily title has no
     * weekday), and never earlier than half an interval after its newest chapter.
     */
    fun expectedAt(
        title: UpcomingTitle,
        zone: TimeZone,
    ): Long {
        val estimate = title.estimate
        val raw = estimate.nextExpectedAtEpochMillis
        val mask = estimate.weekdayMask
        if (mask == 0) return raw
        if (mask.countOneBits() > 1) return nextOfSeveral(title, mask, zone) ?: raw
        val weekday = ReleaseDays.days(mask).single()
        if (estimate.intervalMs < MIN_SNAP_INTERVAL_DAYS * DAY_MS) return raw
        val rawTime = Instant.fromEpochMilliseconds(raw).toLocalDateTime(zone)
        val rawWeekday = rawTime.date.dayOfWeek.isoDayNumber
        // The signed distance to the weekday, in the range -3 to 3.
        val shift = ((weekday - rawWeekday + WEEKDAYS + SNAP_REACH) % WEEKDAYS) - SNAP_REACH
        if (shift == 0) return raw
        val moved: LocalDate = rawTime.date.plus(shift, DateTimeUnit.DAY)
        val snapped = LocalDateTime(moved, rawTime.time).toInstant(zone).toEpochMilliseconds()
        val earliest = title.latestChapterAtEpochMillis + estimate.intervalMs / HALF
        return if (title.latestChapterAtEpochMillis > 0L && snapped < earliest) raw else snapped
    }

    /**
     * For a title that comes out on several days (a weekend, or twice a week): the first of those days after its newest chapter, at
     * the time of day of that chapter. Null when it has no newest chapter, so its own rhythm stands.
     */
    private fun nextOfSeveral(
        title: UpcomingTitle,
        mask: Int,
        zone: TimeZone,
    ): Long? {
        if (title.latestChapterAtEpochMillis <= 0L) return null
        val latest = Instant.fromEpochMilliseconds(title.latestChapterAtEpochMillis).toLocalDateTime(zone)
        for (step in 1..WEEKDAYS) {
            val date = latest.date.plus(step, DateTimeUnit.DAY)
            if (mask and ReleaseDays.bit(date.dayOfWeek.isoDayNumber) != 0) {
                return LocalDateTime(date, latest.time).toInstant(zone).toEpochMilliseconds()
            }
        }
        return null
    }

    // The days a row names: a single day only for a title that comes out about weekly or slower, several days always.
    private fun weekdaysOf(
        title: UpcomingTitle,
        intervalDays: Int,
    ): Int {
        val mask = title.estimate.weekdayMask
        return if (mask.countOneBits() > 1 || intervalDays >= MIN_SNAP_INTERVAL_DAYS) mask else 0
    }

    // Files a title whose day has passed under Late or Stalled, or drops it when the settings do not show that section.
    private fun placeOverdue(
        row: UpcomingRow,
        title: UpcomingTitle,
        nowEpochMillis: Long,
        settings: UpcomingSettings,
        late: MutableList<UpcomingRow>,
        stalled: MutableList<UpcomingRow>,
    ): Boolean {
        val stalledAfter = (title.estimate.intervalMs * STALLED_INTERVALS).coerceIn(MIN_STALLED_DAYS * DAY_MS, MAX_STALLED_DAYS * DAY_MS)
        val isStalled = row.onHiatus || nowEpochMillis - row.expectedAtEpochMillis > stalledAfter
        return when {
            isStalled && settings.showStalled -> stalled.add(row)
            isStalled -> false
            settings.showOverdue -> late.add(row)
            else -> false
        }
    }

    private fun ReleaseConfidence.rank(): Int =
        when (this) {
            ReleaseConfidence.High -> 2
            ReleaseConfidence.Medium -> 1
            ReleaseConfidence.Low -> 0
        }
}
