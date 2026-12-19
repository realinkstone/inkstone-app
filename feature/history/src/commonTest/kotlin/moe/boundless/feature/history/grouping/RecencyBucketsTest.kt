package moe.boundless.feature.history.grouping

import kotlinx.datetime.LocalDate
import moe.boundless.feature.history.RecencyBucket
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class RecencyBucketsTest {
    private fun bucketAt(
        moment: Instant,
        now: Instant = NOW,
    ): RecencyBucket = recencyBucket(dayOf(moment.toEpochMilliseconds(), ZONE), dayOf(now.toEpochMilliseconds(), ZONE))

    private fun bucket(
        year: Int,
        month: Int,
        day: Int,
        hour: Int = 12,
        minute: Int = 0,
    ): RecencyBucket = bucketAt(at(year, month, day, hour, minute))

    @Test
    fun `today and yesterday are named`() {
        assertEquals(RecencyBucket.Today, bucket(2026, 6, 17, 1))
        assertEquals(RecencyBucket.Yesterday, bucket(2026, 6, 16, 23))
    }

    @Test
    fun `the rest of the current ISO week is This Week`() {
        // Monday of the week of Wednesday June 17.
        assertEquals(RecencyBucket.ThisWeek, bucket(2026, 6, 15))
    }

    @Test
    fun `the previous ISO week is Last Week`() {
        assertEquals(RecencyBucket.LastWeek, bucket(2026, 6, 8))
        assertEquals(RecencyBucket.LastWeek, bucket(2026, 6, 14))
    }

    @Test
    fun `the rest of the current month is This Month`() {
        assertEquals(RecencyBucket.ThisMonth, bucket(2026, 6, 1))
    }

    @Test
    fun `the previous month is Last Month`() {
        assertEquals(RecencyBucket.LastMonth, bucket(2026, 5, 5))
    }

    @Test
    fun `an older month of this year is a bare month`() {
        assertEquals(RecencyBucket.Month(year = 2026, month = 2, showYear = false), bucket(2026, 2, 10))
    }

    @Test
    fun `a month of an earlier year shows its year`() {
        assertEquals(RecencyBucket.Month(year = 2024, month = 11, showYear = true), bucket(2024, 11, 3))
    }

    @Test
    fun `the weeks are the ISO weeks and not a rolling seven days`() {
        // Sunday June 14 is only three days back, yet it is last week by the ISO week.
        assertEquals(RecencyBucket.LastWeek, bucket(2026, 6, 14))
        // Monday June 15 is two days back and the same ISO week.
        assertEquals(RecencyBucket.ThisWeek, bucket(2026, 6, 15))
    }

    @Test
    fun `the last second before local midnight is yesterday and the first second after is today`() {
        assertEquals(RecencyBucket.Yesterday, bucketAt(at(2026, 6, 16, 23, 59, 59)))
        assertEquals(RecencyBucket.Today, bucketAt(at(2026, 6, 17, 0, 0, 0)))
    }

    @Test
    fun `a moment that is yesterday in UTC but today in the zone is today`() {
        // 2026-06-17 02:00 at +05:30 is 2026-06-16 20:30 UTC.
        assertEquals(RecencyBucket.Today, bucketAt(at(2026, 6, 17, 2)))
    }

    @Test
    fun `now just after midnight reads the day before as yesterday`() {
        val justAfterMidnight = at(2026, 6, 17, 0, 0, 5)

        assertEquals(RecencyBucket.Yesterday, bucketAt(at(2026, 6, 16, 23, 59), justAfterMidnight))
        assertEquals(RecencyBucket.Today, bucketAt(at(2026, 6, 17, 0, 0, 1), justAfterMidnight))
    }

    @Test
    fun `a moment after now is today`() {
        assertEquals(RecencyBucket.Today, bucket(2026, 6, 18, 9))
        assertEquals(RecencyBucket.Today, bucket(2027, 1, 1))
    }

    @Test
    fun `in January the last month is December of the year before`() {
        val today = LocalDate(2026, 1, 20)

        assertEquals(RecencyBucket.LastMonth, recencyBucket(LocalDate(2025, 12, 5), today))
        assertEquals(RecencyBucket.Month(year = 2025, month = 11, showYear = true), recencyBucket(LocalDate(2025, 11, 5), today))
    }

    @Test
    fun `a week that spans new year is one ISO week`() {
        // Monday Dec 29 2025 to Sunday Jan 4 2026 is ISO week 1 of 2026.
        val today = LocalDate(2026, 1, 3)

        assertEquals(RecencyBucket.ThisWeek, recencyBucket(LocalDate(2025, 12, 29), today))
        assertEquals(RecencyBucket.LastWeek, recencyBucket(LocalDate(2025, 12, 28), today))
    }

    @Test
    fun `the same calendar month of the year before is a month with its year`() {
        assertEquals(RecencyBucket.Month(year = 2025, month = 6, showYear = true), bucket(2025, 6, 17))
    }
}
