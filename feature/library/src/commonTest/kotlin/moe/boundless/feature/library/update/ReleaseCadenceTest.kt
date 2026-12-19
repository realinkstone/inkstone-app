package moe.boundless.feature.library.update

import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.toLocalDateTime
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.library.ReleaseConfidence
import moe.boundless.core.model.library.ReleaseDays
import moe.boundless.data.testing.testChapter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The port of `release_cadence_test`: the estimate of when a title's next chapter lands. */
class ReleaseCadenceTest {
    private val now = NOW
    private val hour = 3_600_000L

    private fun daysAgo(days: Number): Long = now - days.toLong() * DAY

    private fun chapter(
        id: String,
        number: Double = 0.0,
        time: Long? = null,
    ): SourceChapter = testChapter(id = id, name = "Ch. $number", number = number, timeEpochMillis = time)

    private fun estimate(chapters: List<SourceChapter>) = ReleaseCadence.estimate(chapters, now)

    @Test
    fun `fewer than three distinct releases give no estimate`() {
        val chapters = listOf(chapter("1", 1.0, daysAgo(14)), chapter("2", 2.0, daysAgo(7)))
        assertNull(estimate(chapters))
    }

    @Test
    fun `fewer than two gaps after the batch upload filter give no estimate`() {
        // Three releases, but two of them land within one batch upload, leaving a single real gap.
        val chapters =
            listOf(
                chapter("1", 1.0, daysAgo(14)),
                chapter("2", 2.0, daysAgo(7)),
                chapter("3", 3.0, daysAgo(7) - hour),
            )
        assertNull(estimate(chapters))
    }

    @Test
    fun `gaps under six hours are dropped as batch upload noise`() {
        val chapters =
            listOf(
                chapter("1", 1.0, daysAgo(21)),
                chapter("2", 2.0, daysAgo(14)),
                // A distinct release two hours after number 2: its own key, but the gap between them is noise.
                chapter("3", 3.0, daysAgo(14) + 2 * hour),
                chapter("4", 4.0, daysAgo(7)),
            )

        val estimate = assertNotNull(estimate(chapters))

        // The kept gaps are seven days less two hours and seven days; the two hour gap would pull the median toward zero.
        assertEquals(601_200_000L, estimate.intervalMs)
    }

    @Test
    fun `a gap of exactly six hours is kept`() {
        val chapters =
            listOf(
                chapter("1", 1.0, daysAgo(2)),
                chapter("2", 2.0, daysAgo(2) + 6 * hour),
                chapter("3", 3.0, daysAgo(2) + 12 * hour),
            )

        assertEquals(6 * hour, assertNotNull(estimate(chapters)).intervalMs)
    }

    @Test
    fun `a re-upload of the same chapter number keeps the earliest time`() {
        val chapters =
            listOf(
                chapter("1", 1.0, daysAgo(21)),
                chapter("2", 2.0, daysAgo(14)),
                // A second group re-uploading chapter 2 later must not make a phantom release.
                chapter("2-mirror", 2.0, daysAgo(13)),
                chapter("3", 3.0, daysAgo(7)),
            )

        val estimate = assertNotNull(estimate(chapters))

        assertEquals(3, estimate.sampleSize)
        assertEquals(7 * DAY, estimate.intervalMs)
    }

    @Test
    fun `a source that declares no numbers is told apart by id and is never highly confident`() {
        val chapters = listOf(chapter("a", time = daysAgo(21)), chapter("b", time = daysAgo(14)), chapter("c", time = daysAgo(7)))

        val estimate = assertNotNull(estimate(chapters))

        assertEquals(3, estimate.sampleSize)
        assertTrue(estimate.confidence != ReleaseConfidence.High)
    }

    @Test
    fun `the same id twice without a number is one release`() {
        val chapters =
            listOf(
                chapter("a", time = daysAgo(21)),
                chapter("a", time = daysAgo(20)),
                chapter("b", time = daysAgo(14)),
                chapter("c", time = daysAgo(7)),
            )

        assertEquals(3, assertNotNull(estimate(chapters)).sampleSize)
    }

    @Test
    fun `confidence is high with real numbers and five gaps and a tight spread`() {
        val chapters = List(6) { chapter("$it", (it + 1).toDouble(), daysAgo((6 - it) * 7)) }

        assertEquals(ReleaseConfidence.High, assertNotNull(estimate(chapters)).confidence)
    }

    @Test
    fun `confidence is medium below the high thresholds with three gaps and a tight spread`() {
        // Gaps of seven, eight and seven days: three, below the five that high needs, but regular.
        val chapters =
            listOf(
                chapter("1", 1.0, daysAgo(24)),
                chapter("2", 2.0, daysAgo(17)),
                chapter("3", 3.0, daysAgo(9)),
                chapter("4", 4.0, daysAgo(2)),
            )

        assertEquals(ReleaseConfidence.Medium, assertNotNull(estimate(chapters)).confidence)
    }

    @Test
    fun `confidence is low with too few gaps even with numbers`() {
        val chapters = listOf(chapter("1", 1.0, daysAgo(60)), chapter("2", 2.0, daysAgo(30)), chapter("3", 3.0, daysAgo(2)))

        assertEquals(ReleaseConfidence.Low, assertNotNull(estimate(chapters)).confidence)
    }

    @Test
    fun `confidence is low when the spread is wide however many gaps there are`() {
        // Gaps of 7, 20, 40, 10 and 70 days: median 20, median deviation 13, a relative spread of 0.65.
        val ages = listOf(0, 7, 27, 67, 77, 147)
        val chapters = ages.mapIndexed { index, age -> chapter("$index", (index + 1).toDouble(), daysAgo(age)) }

        assertEquals(ReleaseConfidence.Low, assertNotNull(estimate(chapters)).confidence)
    }

    @Test
    fun `the next release is the newest one plus the median interval`() {
        val chapters = listOf(chapter("1", 1.0, daysAgo(21)), chapter("2", 2.0, daysAgo(14)), chapter("3", 3.0, daysAgo(7)))

        assertEquals(now, assertNotNull(estimate(chapters)).nextExpectedAtEpochMillis)
    }

    @Test
    fun `an even count of gaps takes the middle of the two middle ones`() {
        // Gaps of 10, 12, 8 and 8 days: sorted 8, 8, 10, 12, so the median is nine days.
        val ages = listOf(0, 10, 22, 30, 38)
        val chapters = ages.mapIndexed { index, age -> chapter("$index", (index + 1).toDouble(), daysAgo(age)) }

        assertEquals(9 * DAY, assertNotNull(estimate(chapters)).intervalMs)
    }

    @Test
    fun `chapters with no time and chapters dated in the future are ignored`() {
        val chapters =
            listOf(
                chapter("1", 1.0, daysAgo(21)),
                chapter("2", 2.0),
                chapter("3", 3.0, daysAgo(14)),
                chapter("4", 4.0, now + 5 * DAY),
                chapter("5", 5.0, daysAgo(7)),
            )

        val estimate = assertNotNull(estimate(chapters))

        // The future chapter must not become the newest.
        assertTrue(estimate.nextExpectedAtEpochMillis < now + DAY)
        assertEquals(3, estimate.sampleSize)
    }

    @Test
    fun `a chapter dated right now counts`() {
        val chapters = listOf(chapter("1", 1.0, now - 2 * DAY), chapter("2", 2.0, now - DAY), chapter("3", 3.0, now))

        assertEquals(now + DAY, assertNotNull(estimate(chapters)).nextExpectedAtEpochMillis)
    }

    @Test
    fun `no chapter with a time gives no estimate`() {
        assertNull(estimate(listOf(chapter("1", 1.0), chapter("2", 2.0), chapter("3", 3.0))))
        assertNull(estimate(emptyList()))
    }

    @Test
    fun `only the twelve most recent releases are sampled`() {
        val chapters = List(20) { chapter("$it", (it + 1).toDouble(), daysAgo((20 - it) * 7)) }

        assertEquals(12, assertNotNull(estimate(chapters)).sampleSize)
    }

    @Test
    fun `a title that releases on the same weekday names it`() {
        // Seven daily steps apart means the same weekday every time, whatever the zone.
        val chapters = (1..6).map { chapter("$it", it.toDouble(), daysAgo(7 * (7 - it))) }

        val estimate = assertNotNull(ReleaseCadence.estimate(chapters, now, TimeZone.UTC))

        val weekday =
            kotlin.time.Instant
                .fromEpochMilliseconds(daysAgo(7))
                .toLocalDateTime(TimeZone.UTC)
                .dayOfWeek.isoDayNumber
        assertEquals(weekday, estimate.habitualWeekday)
        assertEquals(0L, estimate.deviationMs)
    }

    @Test
    fun `a title that releases on two days of the week names both`() {
        // Two chapters a week, a day apart, for four weeks: no single day holds 60 percent, the pair holds all.
        val chapters =
            (1..4).flatMap { week ->
                listOf(
                    chapter("a$week", week * 2.0 - 1, daysAgo(7 * (5 - week) + 1)),
                    chapter("b$week", week * 2.0, daysAgo(7 * (5 - week))),
                )
            }

        val estimate = assertNotNull(ReleaseCadence.estimate(chapters, now, TimeZone.UTC))

        fun weekdayOfAgo(days: Int) =
            kotlin.time.Instant
                .fromEpochMilliseconds(daysAgo(days))
                .toLocalDateTime(TimeZone.UTC)
                .dayOfWeek.isoDayNumber
        val expected = ReleaseDays.bit(weekdayOfAgo(1)) or ReleaseDays.bit(weekdayOfAgo(0))
        assertEquals(expected, estimate.weekdayMask)
        assertEquals(2, estimate.weekdayMask.countOneBits())
    }

    @Test
    fun `a title with no pattern of days names none and keeps its deviation`() {
        val gapsInDays = listOf(0, 3, 4, 9, 11, 13)
        val chapters = gapsInDays.mapIndexed { index, day -> chapter("$index", index + 1.0, daysAgo(40 - day * 3 - index)) }

        val estimate = assertNotNull(ReleaseCadence.estimate(chapters, now, TimeZone.UTC))

        assertEquals(0, estimate.habitualWeekday)
        assertTrue(estimate.deviationMs >= 0L)
    }
}
