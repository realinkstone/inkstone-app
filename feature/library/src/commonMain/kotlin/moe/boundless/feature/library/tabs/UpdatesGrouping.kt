package moe.boundless.feature.library.tabs

import kotlinx.datetime.TimeZone
import moe.boundless.core.model.library.LibraryRow

/** Sorts the titles that gained chapters into the days the Updates tab names, newest first inside each. */
internal object UpdatesGrouping {
    private const val WEEK_DAYS = 7

    fun group(
        rows: List<LibraryRow>,
        nowEpochMillis: Long,
        zone: TimeZone,
    ): List<UpdatesGroup> {
        val today = ReadingDays.dayOf(nowEpochMillis, zone)
        val byDay = LinkedHashMap<UpdatesDay, MutableList<LibraryRow>>()
        for (row in rows.sortedByDescending { it.latestChapterAtEpochMillis }) {
            val age = today - ReadingDays.dayOf(row.latestChapterAtEpochMillis, zone)
            val day =
                when {
                    age <= 0 -> UpdatesDay.Today
                    age == 1 -> UpdatesDay.Yesterday
                    age < WEEK_DAYS -> UpdatesDay.ThisWeek
                    else -> UpdatesDay.Earlier
                }
            byDay.getOrPut(day) { ArrayList() } += row
        }
        return UpdatesDay.entries.mapNotNull { day -> byDay[day]?.let { UpdatesGroup(day, it) } }
    }
}
