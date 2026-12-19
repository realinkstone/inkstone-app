package moe.boundless.feature.library.tabs

/**
 * One day of the year grid: [level] is 0 for a day not read and 1 to 4 for a day read, more for more time. A day after today is
 * [isFuture] and is not drawn.
 */
public data class YearCell(
    val epochDay: Int,
    val readMs: Long,
    val level: Int,
    val isToday: Boolean,
    val isFuture: Boolean = false,
)

/** A year of reading as weeks of seven days, Monday first, oldest week first. */
public data class YearHeat(
    val weeks: List<List<YearCell>> = emptyList(),
    val daysRead: Int = 0,
) {
    val isEmpty: Boolean get() = daysRead == 0
}

/** The year grid of the Stats tab. Pure, so the levels and the week edges are tested without a screen. */
internal object YearGrid {
    const val WEEKS = 53
    const val LEVELS = 4

    /**
     * The [WEEKS] weeks ending with the week of [today], Monday first. Days after today are marked future. A day with a chapter opened is
     * level 1 at least, even when no time was recorded; the busier days split the rest by their time against the busiest day.
     */
    fun build(
        perDay: Map<Int, Long>,
        today: Int,
    ): YearHeat {
        val thisMonday = today - (ReadingDays.weekdayOf(today) - 1)
        val first = thisMonday - (WEEKS - 1) * 7
        val busiest = perDay.filterKeys { it in first..today }.values.maxOrNull() ?: 0L
        var read = 0
        val weeks =
            (0 until WEEKS).map { week ->
                (0 until 7).map { offset ->
                    val day = first + week * 7 + offset
                    if (day > today) {
                        YearCell(day, 0L, 0, isToday = false, isFuture = true)
                    } else {
                        val ms = perDay[day]
                        if (ms != null) read++
                        YearCell(day, ms ?: 0L, if (ms == null) 0 else level(ms, busiest), day == today)
                    }
                }
            }
        return YearHeat(weeks, read)
    }

    /** 1 to [LEVELS]: a quarter of the busiest day each, and a day read with no time recorded is 1. */
    fun level(
        ms: Long,
        busiest: Long,
    ): Int {
        if (ms <= 0L || busiest <= 0L) return 1
        return ((ms * LEVELS + busiest - 1) / busiest).toInt().coerceIn(1, LEVELS)
    }
}
