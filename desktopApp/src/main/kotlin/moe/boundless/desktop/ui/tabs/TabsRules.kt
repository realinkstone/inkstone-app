package moe.boundless.desktop.ui.tabs

import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.core.model.library.LibraryRow
import moe.boundless.core.model.library.ReadingTime
import moe.boundless.core.model.library.ReleaseConfidence
import moe.boundless.core.model.library.ReleaseDays
import moe.boundless.core.model.library.StatisticsPeriod
import moe.boundless.feature.library.tabs.DayReading
import moe.boundless.feature.library.tabs.StatsUiState
import moe.boundless.feature.library.tabs.UpcomingDay
import moe.boundless.feature.library.tabs.UpcomingEmpty
import moe.boundless.feature.library.tabs.UpcomingRow
import moe.boundless.feature.library.tabs.UpcomingSettingsUiState
import moe.boundless.feature.library.tabs.UpcomingUiState
import moe.boundless.feature.library.tabs.UpdatesDay
import moe.boundless.feature.library.tabs.UpdatesGroup
import moe.boundless.feature.library.tabs.UpdatesUiState
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.chrono.IsoChronology
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

/** The id a list keeps a title under: unique per title, since a source id never holds a colon. */
internal fun rowKeyOf(series: SeriesRef): String = "${series.sourceId}:${series.mangaId}"

/** A cover address as the image loader wants it, or null for a title with none. */
internal fun coverRef(
    url: String?,
    sourceId: String,
    headers: Map<String, String>?,
): ImageRef? = url?.takeIf { it.isNotBlank() }?.let { ImageRef(url = it, sourceId = sourceId, headers = headers) }

/**
 * One line of a list page, built once when the state changes: a header over a day or a section, a title, or the note that counts
 * what the settings hide. Every kind keeps its key and its content type, so a lazy list reuses and animates rows by what they are.
 */
internal sealed interface TabListItem {
    val key: String
    val contentType: String
    val fullWidth: Boolean

    /** A caps label over a group. [first] is the one at the top of the list, which needs no gap above it. */
    data class Header(
        val id: String,
        val label: String,
        val first: Boolean,
    ) : TabListItem {
        override val key: String = "header:$id"
        override val contentType: String = "header"
        override val fullWidth: Boolean = true
    }

    /** A saved title with new chapters. */
    data class Update(
        val row: LibraryRow,
        val chapters: String,
    ) : TabListItem {
        override val key: String = "row:${rowKeyOf(row.series)}"
        override val contentType: String = "row"
        override val fullWidth: Boolean = false
    }

    /** A title with its predicted day. A title can show in one section only, but the section keeps its key unique anyway. */
    data class Prediction(
        val section: String,
        val row: UpcomingRow,
        val detail: String,
        val chip: DueChip,
    ) : TabListItem {
        override val key: String = "$section:${rowKeyOf(row.series)}"
        override val contentType: String = "row"
        override val fullWidth: Boolean = false
    }

    /** The count of titles the settings leave out, with the way to change that. */
    data class HiddenNote(
        val text: String,
    ) : TabListItem {
        override val key: String = "hidden"
        override val contentType: String = "note"
        override val fullWidth: Boolean = true
    }
}

/** What the page under the header shows. */
internal enum class TabBody { Loading, Empty, List }

internal object UpdatesRules {
    fun bodyOf(state: UpdatesUiState): TabBody =
        when {
            !state.isLoaded -> TabBody.Loading
            state.groups.isEmpty() -> TabBody.Empty
            else -> TabBody.List
        }

    /** The line under the page title. */
    fun subtitle(state: UpdatesUiState): String? =
        when {
            !state.isLoaded -> null
            state.total == 0 -> TabsText.UPDATES_NONE
            else -> TabsText.updatesSubtitle(state.total)
        }

    /**
     * What the notice says for the state's message: nothing when there is no message, or when it is the clear that the Undo bar already
     * says, so the reader is not told twice.
     */
    fun noticeOf(state: UpdatesUiState): String? = state.message?.takeUnless { it.id == state.undo?.id }?.text

    fun dayLabel(day: UpdatesDay): String =
        when (day) {
            UpdatesDay.Today -> TabsText.DAY_TODAY
            UpdatesDay.Yesterday -> TabsText.DAY_YESTERDAY
            UpdatesDay.ThisWeek -> TabsText.DAY_WEEK
            UpdatesDay.Earlier -> TabsText.DAY_EARLIER
        }

    /** A header over each day and the titles of that day under it. */
    fun lines(groups: List<UpdatesGroup>): List<TabListItem> {
        val out = ArrayList<TabListItem>(groups.sumOf { it.rows.size + 1 })
        for (group in groups) {
            val day = group.day
            if (day != null) out += TabListItem.Header("day:$day", dayLabel(day), first = out.isEmpty())
            for (row in group.rows) out += TabListItem.Update(row, TabsText.newChapters(row.newChapterCount))
        }
        return out
    }
}

/** How a chip says a title is due: past its day, today, or some days off. */
internal enum class DueTone { Late, Today, Soon }

internal data class DueChip(
    val text: String,
    val tone: DueTone,
)

/** The headline and the line under it of an Upcoming page with nothing to list. */
internal data class EmptySpec(
    val title: String,
    val body: String,
    val offersAdjust: Boolean,
)

internal object UpcomingRules {
    private const val BAR_COUNT = 3
    private const val MEDIUM_BARS = 2
    private const val RHYTHM_PARTS = 3
    private val DAY_FORMAT = DateTimeFormatter.ofPattern("MMM d")

    fun bodyOf(state: UpcomingUiState): TabBody =
        when {
            !state.isLoaded -> TabBody.Loading
            state.empty != UpcomingEmpty.None -> TabBody.Empty
            else -> TabBody.List
        }

    fun subtitle(state: UpcomingUiState): String? =
        when {
            !state.isLoaded -> null
            state.shown == 0 -> TabsText.UPCOMING_NONE
            else -> TabsText.upcomingSubtitle(state.shown)
        }

    /** The headline for an empty page, and whether the settings can change it: only when something is hidden. */
    fun emptyOf(
        reason: UpcomingEmpty,
        hidden: Int,
    ): EmptySpec {
        val (title, body) =
            when (reason) {
                UpcomingEmpty.AllHidden -> TabsText.EMPTY_HIDDEN_TITLE to TabsText.EMPTY_HIDDEN_BODY
                UpcomingEmpty.NothingSoon -> TabsText.EMPTY_SOON_TITLE to TabsText.EMPTY_SOON_BODY
                else -> TabsText.EMPTY_NOTHING_TITLE to TabsText.EMPTY_NOTHING_BODY
            }
        return EmptySpec(title, body, offersAdjust = hidden > 0)
    }

    /** Every title of every section, in the order the page lists them. */
    fun rowsOf(state: UpcomingUiState): List<UpcomingRow> = state.late + state.days.flatMap { it.rows } + state.stalled

    /** The title of a day: Today, Tomorrow, or the weekday and date in the reader's language. */
    fun dayTitle(
        day: UpcomingDay,
        locale: Locale,
    ): String =
        when (day.daysAway) {
            0 -> {
                TabsText.TODAY
            }

            1 -> {
                TabsText.TOMORROW
            }

            else -> {
                val date = LocalDate.ofEpochDay(day.epochDay.toLong())
                val weekday = DayOfWeek.of(day.weekday).getDisplayName(TextStyle.SHORT, locale)
                "$weekday, ${date.format(DAY_FORMAT.withLocale(locale))}"
            }
        }

    /** The line under a title: its rhythm, how far the day can move and how much is unread. */
    fun rhythm(row: UpcomingRow): String {
        val names =
            ReleaseDays.days(row.weekdays).map {
                java.time.DayOfWeek
                    .of(it)
                    .getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault())
            }
        val day = if (names.isEmpty()) null else ReleaseDays.join(names)
        val every =
            when {
                names.size > 1 && row.intervalDays <= 8 -> TabsText.everyWeekday(day.orEmpty())
                row.intervalDays == 1 -> TabsText.EVERY_DAY
                row.intervalDays in 6..8 && day != null -> TabsText.everyWeekday(day)
                row.intervalDays in 6..8 -> TabsText.EVERY_WEEK
                row.intervalDays in 13..15 && day != null -> TabsText.everyOtherWeekday(day)
                row.intervalDays in 13..15 -> TabsText.EVERY_TWO_WEEKS
                else -> TabsText.everyDays(row.intervalDays)
            }
        val parts = ArrayList<String>(RHYTHM_PARTS)
        parts += if (row.onHiatus) TabsText.HIATUS else every
        if (row.unreadCount > 0) parts += TabsText.unread(row.unreadCount)
        return parts.joinToString(" · ")
    }

    fun dueChip(row: UpcomingRow): DueChip =
        when {
            row.daysAway < 0 -> DueChip(TabsText.chipLate(-row.daysAway), DueTone.Late)
            row.daysAway == 0 -> DueChip(TabsText.CHIP_TODAY, DueTone.Today)
            else -> DueChip(TabsText.chipIn(row.daysAway), DueTone.Soon)
        }

    /** How many of the three bars a prediction fills: the surer it is, the more. */
    fun filledBars(confidence: ReleaseConfidence): Int =
        when (confidence) {
            ReleaseConfidence.High -> BAR_COUNT
            ReleaseConfidence.Medium -> MEDIUM_BARS
            ReleaseConfidence.Low -> 1
        }

    fun confidenceLabel(confidence: ReleaseConfidence): String =
        when (confidence) {
            ReleaseConfidence.High -> TabsText.CONFIDENCE_HIGH
            ReleaseConfidence.Medium -> TabsText.CONFIDENCE_MEDIUM
            ReleaseConfidence.Low -> TabsText.CONFIDENCE_LOW
        }

    /** The late titles, a section for each day, the stalled titles and the note, as one list. */
    fun lines(
        state: UpcomingUiState,
        locale: Locale,
    ): List<TabListItem> {
        val out = ArrayList<TabListItem>(state.shown + state.days.size + 3)

        fun section(
            id: String,
            label: String,
            rows: List<UpcomingRow>,
        ) {
            out += TabListItem.Header(id, label, first = out.isEmpty())
            for (row in rows) out += TabListItem.Prediction(id, row, rhythm(row), dueChip(row))
        }
        if (state.late.isNotEmpty()) section("late", TabsText.LATE, state.late)
        for (day in state.days) section("day${day.epochDay}", dayTitle(day, locale), day.rows)
        if (state.stalled.isNotEmpty()) section("stalled", TabsText.STALLED, state.stalled)
        if (state.hidden > 0) out += TabListItem.HiddenNote(TabsText.hiddenNote(state.hidden))
        return out
    }
}

internal object StatsRules {
    /** A history with nothing in it has nothing to draw. A period or a type with nothing in it still shows the page, so its pickers stay. */
    fun isEmpty(state: StatsUiState): Boolean = !state.hasHistory

    fun periodLabel(period: StatisticsPeriod): String =
        when (period) {
            StatisticsPeriod.Week -> OptionsText.PERIOD_WEEK
            StatisticsPeriod.Month -> OptionsText.PERIOD_MONTH
            StatisticsPeriod.ThreeMonths -> OptionsText.PERIOD_THREE_MONTHS
            StatisticsPeriod.AllTime -> OptionsText.PERIOD_ALL
        }

    fun kindLabel(kind: LibraryContentType): String =
        when (kind) {
            LibraryContentType.All -> OptionsText.TYPE_ALL
            LibraryContentType.Comics -> TabsText.COMICS
            LibraryContentType.Novels -> TabsText.NOVELS
        }

    /** The hours that carry a label under the Time of Day bars: midnight, 6, noon and 18, each over the quarter of the day it opens. */
    val AXIS_HOURS: List<Int> = listOf(0, 6, 12, 18)

    private const val HOURS_IN_DAY = 24

    /** An hour of the day the way the PC writes the time: "9 PM" on a 12 hour clock, "21:00" on a 24 hour one. */
    fun hourLabel(
        hour: Int,
        locale: Locale,
    ): String {
        val pattern = DateTimeFormatterBuilder.getLocalizedDateTimePattern(null, FormatStyle.SHORT, IsoChronology.INSTANCE, locale)
        val twelve = pattern.any { it == 'a' || it == 'h' || it == 'K' }
        val format = DateTimeFormatter.ofPattern(if (twelve) "h a" else "HH:mm", locale)
        return LocalTime.of(hour.coerceIn(0, HOURS_IN_DAY - 1), 0).format(format)
    }

    /** The height of each hour as a share of the busiest hour, 0 for an hour with nothing read. */
    fun hourShares(hours: List<Long>): List<Float> {
        val peak = (hours.maxOrNull() ?: 0L).coerceAtLeast(1L).toFloat()
        return hours.map { it / peak }
    }

    /** What the pointer reads off a bar of the Time of Day chart: the hour and the time read in it. */
    fun hourCaption(
        hour: Int,
        ms: Long,
        locale: Locale,
    ): String = "${hourLabel(hour, locale)}: ${duration(ms)}"

    fun showsSplit(state: StatsUiState): Boolean = state.comicsMs + state.novelsMs > 0L

    /** The share of reading time that went to comics, 0 to 1. */
    fun comicsShare(state: StatsUiState): Float {
        val total = (state.comicsMs + state.novelsMs).coerceAtLeast(1L).toFloat()
        return state.comicsMs / total
    }

    fun duration(ms: Long): String = ReadingTime.format(ms)

    /** The full name of the weekday the reader reads most on, or a dash when nothing was read. */
    fun busiest(
        weekday: Int?,
        locale: Locale,
    ): String = weekday?.let { DayOfWeek.of(it).getDisplayName(TextStyle.FULL, locale) } ?: TabsText.NO_DAY

    /** The one letter names under the bars, in the order of [days]. */
    fun barLetters(
        days: List<DayReading>,
        locale: Locale,
    ): List<String> = days.map { DayOfWeek.of(it.dayOfWeek).getDisplayName(TextStyle.NARROW, locale) }

    /** The height of each bar as a share of the busiest day, 0 for a day with nothing read. */
    fun barShares(days: List<DayReading>): List<Float> {
        val peak = (days.maxOfOrNull { it.readMs } ?: 0L).coerceAtLeast(1L).toFloat()
        return days.map { it.readMs / peak }
    }

    /** The bar under the pointer at [x] in a chart [width] wide with [count] bars, or -1 outside the chart. */
    fun barAt(
        x: Float,
        width: Float,
        count: Int,
    ): Int {
        if (count <= 0 || width <= 0f || x < 0f || x > width) return -1
        return ((x / width) * count).toInt().coerceIn(0, count - 1)
    }

    /** What the pointer reads off a bar: the day and the time read on it. */
    fun barCaption(
        day: DayReading,
        locale: Locale,
    ): String {
        val date = LocalDate.ofEpochDay(day.epochDay.toLong())
        val weekday = DayOfWeek.of(day.dayOfWeek).getDisplayName(TextStyle.SHORT, locale)
        val name =
            if (day.isToday) {
                TabsText.DAY_TODAY
            } else {
                "$weekday, ${date.format(
                    DateTimeFormatter.ofPattern("MMM d").withLocale(locale),
                )}"
            }
        return "$name: ${duration(day.readMs)}"
    }
}

internal object UpcomingSettingsRules {
    /** How many of the shelves, counting the titles on no shelf as one more, the page lists. */
    fun shelvesValue(state: UpcomingSettingsUiState): String {
        val on = state.shelves.count { !it.skipped } + if (state.settings.includeUncategorized) 1 else 0
        val total = state.shelves.size + 1
        return if (on == total) TabsText.ALL_LISTED else TabsText.someListed(on, total)
    }

    fun sourcesValue(state: UpcomingSettingsUiState): String {
        val on = state.sources.count { !it.skipped }
        return if (on == state.sources.size) TabsText.ALL_LISTED else TabsText.someListed(on, state.sources.size)
    }

    fun qualityCaption(confidence: ReleaseConfidence): String =
        when (confidence) {
            ReleaseConfidence.Low -> TabsText.QUALITY_ANY_CAPTION
            ReleaseConfidence.Medium -> TabsText.QUALITY_STEADY_CAPTION
            ReleaseConfidence.High -> TabsText.QUALITY_CLOCKWORK_CAPTION
        }

    fun backlogLabel(chapters: Int): String = if (chapters == 0) TabsText.BACKLOG_OFF else TabsText.backlog(chapters)

    fun backlogCaption(chapters: Int): String = if (chapters == 0) TabsText.BACKLOG_CAPTION_OFF else TabsText.backlogCaption(chapters)

    fun lateCaption(on: Boolean): String = if (on) TabsText.LATE_ON else TabsText.LATE_OFF

    fun stalledCaption(on: Boolean): String = if (on) TabsText.STALLED_ON else TabsText.STALLED_OFF

    fun startedCaption(on: Boolean): String = if (on) TabsText.STARTED_ON else TabsText.STARTED_OFF

    fun pinnedCaption(on: Boolean): String = if (on) TabsText.PINNED_ON else TabsText.PINNED_OFF
}
