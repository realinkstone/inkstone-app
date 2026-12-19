package moe.boundless.core.model.reminders

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReminderPlannerTest {
    @Test
    fun `the week starts on Sunday`() {
        assertEquals(0, ReminderPlanner.daysIntoWeek(7))
        assertEquals(1, ReminderPlanner.daysIntoWeek(1))
        assertEquals(6, ReminderPlanner.daysIntoWeek(6))
        assertEquals(100, ReminderPlanner.weekStartDay(todayEpochDay = 103, isoWeekday = 3))
        assertEquals(103, ReminderPlanner.weekStartDay(todayEpochDay = 103, isoWeekday = 7))
    }

    @Test
    fun `only completions of this week count`() {
        // Today is a Wednesday (day 103), so the week began on Sunday day 100.
        val days = listOf(99, 100, 101, 103, 104)
        assertEquals(3, ReminderPlanner.completedThisWeek(days, todayEpochDay = 103, isoWeekday = 3))
    }

    @Test
    fun `the straight line is a share of the target by the end of each day`() {
        assertEquals(1, ReminderPlanner.expectedBy(7, 0))
        assertEquals(3, ReminderPlanner.expectedBy(7, 2))
        assertEquals(7, ReminderPlanner.expectedBy(7, 6))
        assertEquals(1, ReminderPlanner.expectedBy(10, 0))
        assertEquals(2, ReminderPlanner.expectedBy(10, 1))
    }

    @Test
    fun `behind means under the line and never on Sunday`() {
        assertFalse(ReminderPlanner.isBehind(0, 7, daysIntoWeek = 0))
        assertTrue(ReminderPlanner.isBehind(1, 7, daysIntoWeek = 2))
        assertFalse(ReminderPlanner.isBehind(3, 7, daysIntoWeek = 2))
        assertFalse(ReminderPlanner.isBehind(9, 7, daysIntoWeek = 6))
        assertTrue(ReminderPlanner.isBehind(6, 7, daysIntoWeek = 6))
    }

    @Test
    fun `the target is held to its range`() {
        assertEquals(1, ReminderPlanner.clampTarget(-5))
        assertEquals(50, ReminderPlanner.clampTarget(500))
        assertEquals(7, ReminderPlanner.clampTarget(7))
    }

    @Test
    fun `the streak is due only when nothing was read today`() {
        assertTrue(ReminderPlanner.streakDue(readToday = false))
        assertFalse(ReminderPlanner.streakDue(readToday = true))
    }

    @Test
    fun `the words use no dashes`() {
        val texts =
            listOf(
                ReminderPlanner.STREAK_TITLE,
                ReminderPlanner.STREAK_BODY,
                ReminderPlanner.WEEKLY_TITLE,
                ReminderPlanner.weeklyBody(2, 7),
            )
        for (text in texts) {
            assertFalse("—" in text || "–" in text || "--" in text, text)
        }
        assertEquals("You've read 2 of 7 chapters this week. There's still time to catch up.", ReminderPlanner.weeklyBody(2, 7))
    }

    // Day 20748 is Thursday 2026-10-22, so the week began on Sunday day 20744.
    private val thursday = 20748
    private val streakOnly = ReminderSettings(streakEnabled = true)
    private val goalOnly = ReminderSettings(weeklyGoalEnabled = true, chaptersPerWeek = 7)

    @Test
    fun `a day number knows its weekday`() {
        assertEquals(4, ReminderPlanner.isoWeekdayOf(0))
        assertEquals(3, ReminderPlanner.isoWeekdayOf(-1))
        assertEquals(4, ReminderPlanner.isoWeekdayOf(thursday))
        assertEquals(7, ReminderPlanner.isoWeekdayOf(thursday + 3))
        assertEquals(1, ReminderPlanner.isoWeekdayOf(thursday + 4))
    }

    @Test
    fun `nothing is planned while both reminders are off`() {
        assertEquals(emptyList(), ReminderPlanner.upcoming(ReminderSettings(), emptyList(), emptyList(), thursday, hourNow = 9))
    }

    @Test
    fun `the streak reminder is planned for today and every coming day`() {
        val days = ReminderPlanner.upcoming(streakOnly, emptyList(), emptyList(), thursday, hourNow = 9).map { it.epochDay }
        assertEquals((thursday until thursday + ReminderPlanner.HORIZON_DAYS).toList(), days)
    }

    @Test
    fun `reading today takes today's streak reminder back`() {
        val days = ReminderPlanner.upcoming(streakOnly, emptyList(), listOf(thursday), thursday, hourNow = 9).map { it.epochDay }
        assertEquals((thursday + 1 until thursday + ReminderPlanner.HORIZON_DAYS).toList(), days)
    }

    @Test
    fun `an evening that has passed plans nothing for today`() {
        val days =
            ReminderPlanner
                .upcoming(
                    streakOnly,
                    emptyList(),
                    emptyList(),
                    thursday,
                    hourNow = ReminderPlanner.HOUR,
                ).map { it.epochDay }
        assertEquals(thursday + 1, days.first())
        assertEquals(ReminderPlanner.HORIZON_DAYS - 1, days.size)
    }

    @Test
    fun `the weekly goal is planned only where the pace is behind and never on a Sunday`() {
        // Five chapters finished Monday to Thursday: level with the line on Thursday, behind from Friday, and a fresh week after.
        val completed = listOf(thursday - 3, thursday - 3, thursday - 2, thursday - 1, thursday)
        val planned = ReminderPlanner.upcoming(goalOnly, completed, emptyList(), thursday, hourNow = 9)
        val days = planned.map { it.epochDay }
        assertEquals(listOf(thursday + 1, thursday + 2), days.take(2))
        assertTrue(days.none { ReminderPlanner.isoWeekdayOf(it) == 7 })
        assertEquals("You've read 5 of 7 chapters this week. There's still time to catch up.", planned.first().body)
        assertTrue(planned.all { it.kind == ReminderKind.WeeklyGoal })
    }

    @Test
    fun `both reminders on one day are two notifications`() {
        val both = ReminderSettings(streakEnabled = true, weeklyGoalEnabled = true)
        val planned = ReminderPlanner.upcoming(both, emptyList(), emptyList(), thursday, hourNow = 9)
        assertEquals(
            setOf(ReminderKind.Streak, ReminderKind.WeeklyGoal),
            planned.filter { it.epochDay == thursday }.map { it.kind }.toSet(),
        )
    }
}
