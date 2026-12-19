package moe.boundless.core.model.library

/** The window the Statistics figures roll over (the Flutter `StatisticsPeriod`). */
public enum class StatisticsPeriod(
    /** The name the Flutter store keeps. */
    public val storedName: String,
    /** Calendar days the window covers, today included, or null for All Time. */
    public val days: Int?,
) {
    Week("week", 7),
    Month("month", 30),
    ThreeMonths("threeMonths", 90),
    AllTime("allTime", null),
    ;

    /** Building them. */
    public companion object {
        /** The period stored as [name], or [fallback]. */
        public fun of(
            name: String?,
            fallback: StatisticsPeriod = Week,
        ): StatisticsPeriod = entries.firstOrNull { it.storedName == name } ?: fallback
    }
}

/** The Statistics options (the Flutter `StatisticsPreferencesStore`); every default is what the app did before the options existed. */
public data class StatisticsSettings(
    /** Whether reading time is counted. Off also pauses the time that feeds the account leaderboard; History itself is still written. */
    val collectEnabled: Boolean = true,
    val period: StatisticsPeriod = StatisticsPeriod.Week,
    /** Count all titles, only comics or only novels. */
    val contentKind: LibraryContentType = LibraryContentType.All,
    /** Show about how long the unread chapters of a title will take, on its page. */
    val showReadingTimeEstimate: Boolean = true,
)

/**
 * About how long the unread chapters of a title will take (the Flutter `reading_time_estimate`): the mean time of the title's own timed
 * chapters when at least three were read, else the mean of every title of the same medium, times the chapters left. A chapter is timed
 * when it has 20 seconds on record and was read to 80 percent or older rows carry no progress.
 */
public object ReadingTimeEstimate {
    /** Timed chapters needed before a title's own average is trusted. */
    public const val MIN_SAMPLES: Int = 3

    /** A chapter under this much recorded time is a glance, not a read. */
    public const val MIN_SAMPLE_MS: Long = 20_000L

    /** Progress at or above this counts a chapter as finished; zero means the row predates progress tracking. */
    public const val FINISHED_PROGRESS: Double = 0.8

    private const val MS_PER_MINUTE: Double = 60_000.0
    private const val ROUND_TO_MINUTES: Int = 5
    private const val MINUTES_PER_HOUR: Int = 60
    private const val TEN_HOURS: Int = 10
    private const val HOURS_PER_DAY: Int = 24
    private const val SINGLE_DIGIT_MINUTES: Int = 10

    /** Whether [record] is a chapter read through, whose time says how long a chapter takes. */
    public fun isTimedSample(record: HistoryRecord): Boolean =
        record.timeReadMs >= MIN_SAMPLE_MS && (record.progressFraction == 0.0 || record.progressFraction >= FINISHED_PROGRESS)

    /** The mean time of the timed chapters in [records] when there are at least [minSamples], else null. */
    public fun averageChapterMs(
        records: Iterable<HistoryRecord>,
        minSamples: Int = MIN_SAMPLES,
    ): Long? {
        var count = 0
        var total = 0L
        for (record in records) {
            if (!isTimedSample(record)) continue
            count++
            total += record.timeReadMs
        }
        return if (count < minSamples || count == 0) null else total / count
    }

    /** The time the [unreadChapters] of a title will take, or null when nothing is unread or there is nothing to average. */
    public fun timeLeftMs(
        titleRecords: Iterable<HistoryRecord>,
        allRecords: Iterable<HistoryRecord>,
        isNovel: Boolean,
        unreadChapters: Int,
    ): Long? {
        if (unreadChapters <= 0) return null
        val perChapter = averageChapterMs(titleRecords) ?: averageChapterMs(allRecords.filter { it.isNovel == isNovel })
        if (perChapter == null || perChapter <= 0L) return null
        return perChapter * unreadChapters
    }

    // Halves go up, as Dart rounds, where kotlin.math.round goes to the even neighbour.
    private fun halfUp(value: Double): Int = kotlin.math.floor(value + 0.5).toInt()

    /** "About 3h left", "About 40m left", "About 2d 4h left", the way the Flutter page words it. */
    public fun format(ms: Long): String {
        var minutes = halfUp(ms / MS_PER_MINUTE)
        if (minutes < 1) return "Under 1m left"
        if (minutes < SINGLE_DIGIT_MINUTES) return "About ${minutes}m left"
        if (minutes < MINUTES_PER_HOUR) {
            minutes = halfUp(minutes.toDouble() / ROUND_TO_MINUTES) * ROUND_TO_MINUTES
            if (minutes < MINUTES_PER_HOUR) return "About ${minutes}m left"
        }
        var hours = minutes / MINUTES_PER_HOUR
        var rest = minutes % MINUTES_PER_HOUR
        if (hours >= TEN_HOURS) {
            hours = halfUp(minutes.toDouble() / MINUTES_PER_HOUR)
            rest = 0
        } else {
            rest = halfUp(rest.toDouble() / ROUND_TO_MINUTES) * ROUND_TO_MINUTES
            if (rest == MINUTES_PER_HOUR) {
                hours++
                rest = 0
            }
        }
        if (hours >= HOURS_PER_DAY) {
            val days = hours / HOURS_PER_DAY
            val remainder = hours % HOURS_PER_DAY
            return if (remainder == 0) "About ${days}d left" else "About ${days}d ${remainder}h left"
        }
        return if (rest == 0) "About ${hours}h left" else "About ${hours}h ${rest}m left"
    }

    /** The line the series page shows, or null when there is nothing honest to say. */
    public fun label(
        titleRecords: Iterable<HistoryRecord>,
        allRecords: Iterable<HistoryRecord>,
        isNovel: Boolean,
        unreadChapters: Int,
    ): String? = timeLeftMs(titleRecords, allRecords, isNovel, unreadChapters)?.let(::format)
}
