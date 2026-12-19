package moe.boundless.core.model.library

/**
 * Reading time as the Stats page writes it: years, months, days, hours and minutes in the letters `y`, `mo`, `d`, `h` and `m`, from the
 * first unit that has anything in it and at most three units long, so 268 hours is "11d 4h 8m" and a year and a bit is "1y 2mo 3d". A year
 * is 365 days and a month 30. Less than a minute is "<1m".
 */
public object ReadingTime {
    private const val MINUTE_MS = 60_000L
    private const val MINUTES_PER_HOUR = 60L
    private const val HOURS_PER_DAY = 24L
    private const val DAYS_PER_MONTH = 30L
    private const val DAYS_PER_YEAR = 365L
    private const val MAX_UNITS = 3

    /** [ms] written out; zero and below is "0m". */
    public fun format(ms: Long): String {
        if (ms <= 0L) return "0m"
        var minutes = ms / MINUTE_MS
        if (minutes < 1L) return "<1m"
        val days = minutes / (MINUTES_PER_HOUR * HOURS_PER_DAY)
        minutes -= days * MINUTES_PER_HOUR * HOURS_PER_DAY
        val years = days / DAYS_PER_YEAR
        val afterYears = days - years * DAYS_PER_YEAR
        val months = afterYears / DAYS_PER_MONTH
        val dayPart = afterYears - months * DAYS_PER_MONTH
        val hours = minutes / MINUTES_PER_HOUR
        val minutePart = minutes - hours * MINUTES_PER_HOUR
        val units = listOf(years to "y", months to "mo", dayPart to "d", hours to "h", minutePart to "m")
        val first = units.indexOfFirst { it.first > 0L }
        return units
            .drop(first)
            .take(MAX_UNITS)
            .filter { it.first > 0L }
            .joinToString(" ") { "${it.first}${it.second}" }
    }
}
