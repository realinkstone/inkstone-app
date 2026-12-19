package moe.boundless.feature.library.tabs

import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.toLocalDateTime
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.library.ReleaseConfidence
import moe.boundless.core.model.library.ReleaseDays
import moe.boundless.core.model.library.UpcomingSettings
import moe.boundless.data.library.upcoming.UpcomingTitle
import moe.boundless.data.testing.testUpcoming
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The rules of the Upcoming tab. Each setting has a test that it changes the plan, so none of them can be a switch that does nothing. */
class UpcomingPlannerTest {
    private val day = 24L * 60 * 60 * 1000
    private val zone = TimeZone.UTC

    // 2026-10-21 12:00 UTC, a Wednesday.
    private val now = 1_792_584_000_000L

    private fun plan(
        titles: List<UpcomingTitle>,
        settings: UpcomingSettings = UpcomingSettings(onlyStarted = false),
    ) = UpcomingPlanner.plan(titles, settings, now, zone)

    private fun UpcomingPlan.ids(): List<String> = (late + days.flatMap { it.rows } + stalled).map { it.series.mangaId }

    @Test
    fun `a title is listed on the day its rhythm gives`() {
        val result = plan(listOf(testUpcoming("a", nextExpectedAt = now + 3 * day)))

        assertEquals(listOf(3), result.days.map { it.daysAway })
        assertEquals(listOf("a"), result.ids())
    }

    @Test
    fun `a weekly title is moved to the weekday it habitually lands on`() {
        // Expected Saturday (3 days away) but it has always come out on Thursday (1 day away).
        val title = testUpcoming("a", nextExpectedAt = now + 3 * day, habitualWeekday = 4, latestAt = now - 4 * day)

        val row =
            plan(listOf(title))
                .days
                .single()
                .rows
                .single()

        assertEquals(1, row.daysAway)
    }

    @Test
    fun `a title that comes out on two days is expected on the next of them after its newest chapter`() {
        val newest = now - day
        val newestWeekday =
            kotlin.time.Instant
                .fromEpochMilliseconds(newest)
                .toLocalDateTime(zone)
                .dayOfWeek.isoDayNumber
        val nextWeekday = newestWeekday % 7 + 1
        val mask = ReleaseDays.bit(newestWeekday) or ReleaseDays.bit(nextWeekday)
        val title =
            testUpcoming(
                "a",
                nextExpectedAt = now + 2 * day,
                intervalMs = 3 * day,
                habitualWeekday = ReleaseDays.encode(mask),
                latestAt = newest,
            )

        val row =
            plan(listOf(title))
                .days
                .single()
                .rows
                .single()

        assertEquals(0, row.daysAway)
        assertEquals(mask, row.weekdays)
    }

    @Test
    fun `a title that comes out faster than weekly is not moved to a weekday`() {
        val title = testUpcoming("a", nextExpectedAt = now + 2 * day, intervalMs = 2 * day, habitualWeekday = 1)

        assertEquals(2, plan(listOf(title)).days.single().daysAway)
    }

    @Test
    fun `a weekday never moves a prediction earlier than half an interval after the newest chapter`() {
        // The newest chapter came out yesterday, so Friday (day 2) would be only 3 days after it, under half of a week and a bit.
        val title = testUpcoming("a", nextExpectedAt = now + 6 * day, habitualWeekday = 5, latestAt = now - day)

        val row =
            plan(listOf(title))
                .days
                .single()
                .rows
                .single()

        assertTrue(row.daysAway >= 3, "moved to ${row.daysAway}")
    }

    @Test
    fun `a title past its day is late and one far past its rhythm is stalled`() {
        val lateTitle = testUpcoming("late", nextExpectedAt = now - 2 * day)
        val deadTitle = testUpcoming("dead", nextExpectedAt = now - 60 * day)

        val shown = plan(listOf(lateTitle, deadTitle), UpcomingSettings(onlyStarted = false, showStalled = true))

        assertEquals(listOf("late"), shown.late.map { it.series.mangaId })
        assertEquals(listOf("dead"), shown.stalled.map { it.series.mangaId })
    }

    @Test
    fun `the stalled section is left out until the reader asks for it`() {
        val dead = testUpcoming("dead", nextExpectedAt = now - 60 * day)

        val result = plan(listOf(dead))

        assertTrue(result.stalled.isEmpty())
        assertEquals(1, result.hidden)
    }

    @Test
    fun `a title on hiatus that is late is stalled at once`() {
        val title = testUpcoming("a", nextExpectedAt = now - 2 * day, status = "Hiatus")

        val result = plan(listOf(title), UpcomingSettings(onlyStarted = false, showStalled = true))

        assertEquals(listOf("a"), result.stalled.map { it.series.mangaId })
    }

    @Test
    fun `a slow title is stalled later than a fast one`() {
        val monthly = testUpcoming("monthly", nextExpectedAt = now - 40 * day, intervalMs = 30 * day)
        val weekly = testUpcoming("weekly", nextExpectedAt = now - 40 * day, intervalMs = 7 * day)

        val result = plan(listOf(monthly, weekly), UpcomingSettings(onlyStarted = false, showStalled = true))

        assertEquals(listOf("monthly"), result.late.map { it.series.mangaId })
        assertEquals(listOf("weekly"), result.stalled.map { it.series.mangaId })
    }

    @Test
    fun `a title its card shows on hiatus by a tracker is planned as on hiatus`() {
        val stalled =
            testUpcoming("a", nextExpectedAt = now - 2 * day, latestAt = now - 90 * day)
                .copy(trackerStatus = MangaStatus.Hiatus, trackerStatusAtEpochMillis = now)

        val result = plan(listOf(stalled), UpcomingSettings(onlyStarted = false, showStalled = true))

        assertEquals(listOf("a"), result.stalled.map { it.series.mangaId })
    }

    @Test
    fun `a title a tracker knows to be cancelled is never predicted`() {
        val dropped =
            testUpcoming("a", nextExpectedAt = now + day, latestAt = now - 90 * day)
                .copy(trackerStatus = MangaStatus.Cancelled, trackerStatusAtEpochMillis = now)
        val resumed =
            testUpcoming("b", nextExpectedAt = now + day, latestAt = now - day)
                .copy(trackerStatus = MangaStatus.Cancelled, trackerStatusAtEpochMillis = now - 90 * day)

        assertEquals(listOf("b"), plan(listOf(dropped, resumed)).ids())
    }

    @Test
    fun `completed and cancelled titles are never predicted`() {
        val done = testUpcoming("done", nextExpectedAt = now + day, status = "Completed")
        val dropped = testUpcoming("dropped", nextExpectedAt = now + day, status = "Cancelled")

        assertTrue(plan(listOf(done, dropped)).ids().isEmpty())
    }

    @Test
    fun `the horizon leaves out what is further off`() {
        val near = testUpcoming("near", nextExpectedAt = now + 5 * day)
        val far = testUpcoming("far", nextExpectedAt = now + 20 * day)

        assertEquals(listOf("near"), plan(listOf(near, far), UpcomingSettings(onlyStarted = false, horizonDays = 7)).ids())
        assertEquals(listOf("near", "far"), plan(listOf(near, far), UpcomingSettings(onlyStarted = false, horizonDays = 30)).ids())
    }

    @Test
    fun `the minimum confidence leaves out the guesses`() {
        val sure = testUpcoming("sure", nextExpectedAt = now + day, confidence = ReleaseConfidence.High)
        val fair = testUpcoming("fair", nextExpectedAt = now + 2 * day, confidence = ReleaseConfidence.Medium)
        val guess = testUpcoming("guess", nextExpectedAt = now + 3 * day, confidence = ReleaseConfidence.Low)
        val titles = listOf(sure, fair, guess)

        assertEquals(listOf("sure"), plan(titles, UpcomingSettings(onlyStarted = false, minimumConfidence = ReleaseConfidence.High)).ids())
        assertEquals(listOf("sure", "fair"), plan(titles, UpcomingSettings(onlyStarted = false)).ids())
        assertEquals(
            listOf("sure", "fair", "guess"),
            plan(titles, UpcomingSettings(onlyStarted = false, minimumConfidence = ReleaseConfidence.Low)).ids(),
        )
    }

    @Test
    fun `late titles can be switched off`() {
        val late = testUpcoming("late", nextExpectedAt = now - day)

        assertTrue(plan(listOf(late), UpcomingSettings(onlyStarted = false, showOverdue = false)).ids().isEmpty())
        assertEquals(listOf("late"), plan(listOf(late), UpcomingSettings(onlyStarted = false, showOverdue = true)).ids())
    }

    @Test
    fun `only started leaves out a title the reader never opened`() {
        val opened = testUpcoming("opened", nextExpectedAt = now + day)
        val fresh = testUpcoming("fresh", nextExpectedAt = now + day, readCount = 0, lastReadAt = 0L)

        assertEquals(listOf("opened"), plan(listOf(opened, fresh), UpcomingSettings(onlyStarted = true)).ids())
        assertEquals(2, plan(listOf(opened, fresh), UpcomingSettings(onlyStarted = false)).ids().size)
    }

    @Test
    fun `the backlog limit leaves out a title with too much unread`() {
        val caughtUp = testUpcoming("caught", nextExpectedAt = now + day, unreadCount = 1)
        val behind = testUpcoming("behind", nextExpectedAt = now + day, unreadCount = 12)

        assertEquals(listOf("caught"), plan(listOf(caughtUp, behind), UpcomingSettings(onlyStarted = false, maxBacklog = 10)).ids())
        assertEquals(2, plan(listOf(caughtUp, behind), UpcomingSettings(onlyStarted = false, maxBacklog = 0)).ids().size)
    }

    @Test
    fun `pinned only keeps the pinned titles`() {
        val pinned = testUpcoming("pinned", nextExpectedAt = now + day, pinned = true)
        val other = testUpcoming("other", nextExpectedAt = now + day)

        assertEquals(listOf("pinned"), plan(listOf(pinned, other), UpcomingSettings(onlyStarted = false, pinnedOnly = true)).ids())
    }

    @Test
    fun `a skipped shelf leaves out the titles that are only on skipped shelves`() {
        val onlySkipped = testUpcoming("a", nextExpectedAt = now + day, categoryIds = setOf("noisy"))
        val both = testUpcoming("b", nextExpectedAt = now + day, categoryIds = setOf("noisy", "keep"))
        val none = testUpcoming("c", nextExpectedAt = now + day)

        val ids = plan(listOf(onlySkipped, both, none), UpcomingSettings(onlyStarted = false, skippedCategoryIds = setOf("noisy"))).ids()

        assertEquals(listOf("b", "c"), ids)
    }

    @Test
    fun `the uncategorized switch decides titles on no shelf`() {
        val none = testUpcoming("c", nextExpectedAt = now + day)

        assertTrue(plan(listOf(none), UpcomingSettings(onlyStarted = false, includeUncategorized = false)).ids().isEmpty())
        assertEquals(listOf("c"), plan(listOf(none), UpcomingSettings(onlyStarted = false, includeUncategorized = true)).ids())
    }

    @Test
    fun `a skipped source leaves out its titles`() {
        val noisy = testUpcoming("a", nextExpectedAt = now + day, sourceId = "noisy")
        val quiet = testUpcoming("b", nextExpectedAt = now + day, sourceId = "quiet")

        assertEquals(
            listOf("b"),
            plan(listOf(noisy, quiet), UpcomingSettings(onlyStarted = false, skippedSourceIds = setOf("noisy"))).ids(),
        )
    }

    @Test
    fun `a hidden title is left out whatever else says`() {
        val title = testUpcoming("a", nextExpectedAt = now + day)

        val settings = UpcomingSettings(onlyStarted = false, hiddenTitles = mapOf("ext:a" to "Title a"))

        assertTrue(plan(listOf(title), settings).ids().isEmpty())
    }

    @Test
    fun `the plan counts what the settings left out`() {
        val kept = testUpcoming("kept", nextExpectedAt = now + day)
        val skipped = testUpcoming("skipped", nextExpectedAt = now + day, sourceId = "noisy")
        val far = testUpcoming("far", nextExpectedAt = now + 80 * day)

        val result = plan(listOf(kept, skipped, far), UpcomingSettings(onlyStarted = false, skippedSourceIds = setOf("noisy")))

        assertEquals(1, result.shown)
        assertEquals(2, result.hidden)
    }

    @Test
    fun `titles on one day are grouped and the days run soonest first`() {
        val later = testUpcoming("later", nextExpectedAt = now + 4 * day)
        val soonA = testUpcoming("a", nextExpectedAt = now + day)
        val soonB = testUpcoming("b", nextExpectedAt = now + day + 3_600_000L)

        val result = plan(listOf(later, soonB, soonA))

        assertEquals(listOf(1, 4), result.days.map { it.daysAway })
        assertEquals(
            listOf("a", "b"),
            result.days
                .first()
                .rows
                .map { it.series.mangaId },
        )
    }

    @Test
    fun `the window grows with how far the title strays from its own rhythm`() {
        val steady = testUpcoming("steady", nextExpectedAt = now + day, deviationMs = 3_600_000L)
        val loose = testUpcoming("loose", nextExpectedAt = now + 2 * day, deviationMs = 2 * day, intervalMs = 14 * day)

        val rows = plan(listOf(steady, loose)).days.flatMap { it.rows }.associateBy { it.series.mangaId }

        assertEquals(0, rows.getValue("steady").windowDays)
        assertEquals(2, rows.getValue("loose").windowDays)
    }
}
