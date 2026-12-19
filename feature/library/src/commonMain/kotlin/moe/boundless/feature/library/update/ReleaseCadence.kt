package moe.boundless.feature.library.update

import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.toLocalDateTime
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.library.ReleaseConfidence
import moe.boundless.core.model.library.ReleaseDays
import moe.boundless.core.model.library.ReleaseEstimate
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlin.time.Instant

/**
 * When a title's next chapter is likely to land, from the spacing of its own past releases (the Flutter
 * `estimateReleaseCadence`, the algorithm unchanged). Smart Skip and the upcoming releases read the result.
 */
internal object ReleaseCadence {
    private const val MAX_SAMPLE_CHAPTERS: Int = 12
    private const val MIN_RELEASE_EVENTS: Int = 3
    private const val MIN_GAPS: Int = 2

    // Below six hours two uploads are one batch, not a cadence signal.
    private const val MIN_PLAUSIBLE_GAP_MS: Long = 6L * 60L * 60L * 1000L
    private const val HIGH_MIN_GAPS: Int = 5
    private const val HIGH_MAX_DEVIATION: Double = 0.25
    private const val MEDIUM_MIN_GAPS: Int = 3
    private const val MEDIUM_MAX_DEVIATION: Double = 0.5
    private const val WEEKDAYS: Int = 7
    private const val HABIT_MIN_RELEASES: Int = 3
    private const val HABIT_MIN_SHARE: Double = 0.6
    private const val HABIT_DAY_SHARE: Double = 0.2
    private const val HABIT_MAX_DAYS: Int = 3
    private const val HABIT_MULTI_COVER: Double = 0.8

    /**
     * The estimate for [chapters] as of [nowEpochMillis], or null when there is too little signal: fewer than three distinct
     * releases, or fewer than two gaps once batch uploads are dropped. Chapters with no time or a time in the future are ignored,
     * a release is told by its chapter number when the source declares one (else by its id, so a mirror upload of the same
     * chapter is not a new release) and the earliest upload of a release counts.
     */
    fun estimate(
        chapters: List<SourceChapter>,
        nowEpochMillis: Long,
        zone: TimeZone = TimeZone.currentSystemDefault(),
    ): ReleaseEstimate? {
        var sawChapterNumbers = false
        var newest: Long? = null
        val byNumber = HashMap<Double, Long>()
        val byId = HashMap<String, Long>()
        for (chapter in chapters) {
            val time = chapter.timeEpochMillis ?: continue
            if (time > nowEpochMillis) continue
            if (newest == null || time > newest) newest = time
            if (chapter.number > 0) {
                sawChapterNumbers = true
                val seen = byNumber[chapter.number]
                if (seen == null || time < seen) byNumber[chapter.number] = time
            } else {
                val seen = byId[chapter.id]
                if (seen == null || time < seen) byId[chapter.id] = time
            }
        }
        if (newest == null) return null

        val releases = (byNumber.values + byId.values).sortedDescending()
        val sample = releases.take(MAX_SAMPLE_CHAPTERS)
        if (sample.size < MIN_RELEASE_EVENTS) return null

        val gaps = ArrayList<Long>(sample.size)
        for (index in 0 until sample.size - 1) {
            val gap = sample[index] - sample[index + 1]
            if (gap >= MIN_PLAUSIBLE_GAP_MS) gaps += gap
        }
        if (gaps.size < MIN_GAPS) return null

        val intervalMs = median(gaps).roundToLong()
        val deviationMs = median(gaps.map { abs(it - intervalMs) }).roundToLong()
        val relativeDeviation = if (intervalMs == 0L) 0.0 else deviationMs.toDouble() / intervalMs
        return ReleaseEstimate(
            intervalMs = intervalMs,
            nextExpectedAtEpochMillis = newest + intervalMs,
            sampleSize = sample.size,
            confidence = confidenceFor(gaps.size, relativeDeviation, sawChapterNumbers),
            deviationMs = deviationMs,
            habitualWeekday = habitualWeekday(sample, zone),
        )
    }

    /**
     * The days [releases] landed on in [zone], as a [ReleaseDays] code. One day when it holds at least 60 percent of them and three
     * releases; otherwise the days of a weekend or a twice-a-week title: up to three days with three releases and a fifth of them each,
     * together at least 80 percent. A title that comes out whenever it is ready names no day (0).
     */
    private fun habitualWeekday(
        releases: List<Long>,
        zone: TimeZone,
    ): Int {
        val counts = IntArray(WEEKDAYS + 1)
        for (time in releases) {
            counts[
                Instant
                    .fromEpochMilliseconds(time)
                    .toLocalDateTime(zone)
                    .dayOfWeek.isoDayNumber,
            ]++
        }
        var best = 0
        for (day in 1..WEEKDAYS) if (counts[day] > counts[best]) best = day
        if (counts[best] >= HABIT_MIN_RELEASES && counts[best] >= HABIT_MIN_SHARE * releases.size) return best
        val chosen = (1..WEEKDAYS).filter { counts[it] >= HABIT_MIN_RELEASES && counts[it] >= HABIT_DAY_SHARE * releases.size }
        if (chosen.size !in 2..HABIT_MAX_DAYS) return 0
        val covered = chosen.sumOf { counts[it] }
        if (covered < HABIT_MULTI_COVER * releases.size) return 0
        return ReleaseDays.encode(chosen.fold(0) { mask, day -> mask or ReleaseDays.bit(day) })
    }

    // A numberless source never claims High, however regular it looks: several groups' upload times can interleave into a pattern.
    private fun confidenceFor(
        gapCount: Int,
        relativeDeviation: Double,
        sawChapterNumbers: Boolean,
    ): ReleaseConfidence =
        when {
            sawChapterNumbers && gapCount >= HIGH_MIN_GAPS && relativeDeviation <= HIGH_MAX_DEVIATION -> ReleaseConfidence.High
            gapCount >= MEDIUM_MIN_GAPS && relativeDeviation <= MEDIUM_MAX_DEVIATION -> ReleaseConfidence.Medium
            else -> ReleaseConfidence.Low
        }

    // The middle value, or the mean of the two middle ones for an even count.
    private fun median(values: List<Long>): Double {
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[middle].toDouble() else (sorted[middle - 1] + sorted[middle]) / 2.0
    }
}
