package moe.boundless.core.model.reminders

import kotlin.math.floor

/** The two local reminders: what the reader turned on and the weekly target. Device local. */
public data class ReminderSettings(
    val streakEnabled: Boolean = false,
    val weeklyGoalEnabled: Boolean = false,
    val chaptersPerWeek: Int = ReminderPlanner.DEFAULT_TARGET,
)

/** Which of the two reminders a planned notification is for. */
public enum class ReminderKind { Streak, WeeklyGoal }

/** One notification to show at [HOUR] on the day [epochDay] (days since 1970-01-01 in the reader's zone). */
public data class PlannedReminder(
    val kind: ReminderKind,
    val epochDay: Int,
    val title: String,
    val body: String,
)

/**
 * When a local reminder is due. Pure, over day numbers (days since 1970-01-01 in the reader's zone) and ISO weekdays (1 Monday to
 * 7 Sunday), so the platforms feed it what they read and a test pins every rule. A reminder is one evening notification, and it
 * fires only when its condition holds at that moment: a streak reminder when nothing was read today, a weekly goal reminder when
 * the week's pace has fallen behind the target. The week starts on Sunday, as it did in the Flutter app.
 */
public object ReminderPlanner {
    public const val DEFAULT_TARGET: Int = 7
    public const val MIN_TARGET: Int = 1
    public const val MAX_TARGET: Int = 50

    /** The hour of the evening slot, local time. */
    public const val HOUR: Int = 20

    /** A chapter counts as completed in the week once the reader got this far. */
    public const val COMPLETED_FRACTION: Double = 0.9

    public fun clampTarget(target: Int): Int = target.coerceIn(MIN_TARGET, MAX_TARGET)

    /** The days since Sunday: 0 on Sunday, 6 on Saturday. */
    public fun daysIntoWeek(isoWeekday: Int): Int = isoWeekday % 7

    /** The day number of the Sunday that started the week of [todayEpochDay]. */
    public fun weekStartDay(
        todayEpochDay: Int,
        isoWeekday: Int,
    ): Int = todayEpochDay - daysIntoWeek(isoWeekday)

    /** How many of [completedDays] (the day each chapter was completed) fall in the week of [todayEpochDay], today included. */
    public fun completedThisWeek(
        completedDays: Collection<Int>,
        todayEpochDay: Int,
        isoWeekday: Int,
    ): Int {
        val start = weekStartDay(todayEpochDay, isoWeekday)
        return completedDays.count { it in start..todayEpochDay }
    }

    /** What a straight line to the target has reached by the end of the day [daysIntoWeek] days into the week. */
    public fun expectedBy(
        target: Int,
        daysIntoWeek: Int,
    ): Int = floor(clampTarget(target) * (daysIntoWeek + 1) / DAYS_IN_WEEK.toDouble()).toInt()

    /** Whether the week's pace has fallen behind its straight line. Never on the first day (Sunday): the whole week is still ahead. */
    public fun isBehind(
        completed: Int,
        target: Int,
        daysIntoWeek: Int,
    ): Boolean = daysIntoWeek >= 1 && completed < expectedBy(target, daysIntoWeek)

    /** Whether the streak reminder is due: nothing was read today. */
    public fun streakDue(readToday: Boolean): Boolean = !readToday

    /**
     * The notifications to hand a platform that cannot check a condition when the evening comes (Apple), for [horizonDays] days
     * from today. A day is planned only when its condition holds as far as can be known now: the streak reminder on every coming
     * day and on today only if nothing was read yet and the slot is still ahead, the weekly goal reminder where the pace is
     * behind with what was completed so far. The platform plans again whenever the reader reads or changes a setting, which
     * takes back what no longer holds.
     */
    public fun upcoming(
        settings: ReminderSettings,
        completedDays: Collection<Int>,
        readDays: Collection<Int>,
        todayEpochDay: Int,
        hourNow: Int,
        horizonDays: Int = HORIZON_DAYS,
    ): List<PlannedReminder> {
        val planned = ArrayList<PlannedReminder>()
        for (offset in 0 until horizonDays) {
            if (offset == 0 && hourNow >= HOUR) continue
            val day = todayEpochDay + offset
            val weekday = isoWeekdayOf(day)
            if (settings.streakEnabled && (offset > 0 || streakDue(todayEpochDay in readDays))) {
                planned += PlannedReminder(ReminderKind.Streak, day, STREAK_TITLE, STREAK_BODY)
            }
            if (settings.weeklyGoalEnabled) {
                val completed = completedThisWeek(completedDays, day, weekday)
                if (isBehind(completed, settings.chaptersPerWeek, daysIntoWeek(weekday))) {
                    planned += PlannedReminder(ReminderKind.WeeklyGoal, day, WEEKLY_TITLE, weeklyBody(completed, settings.chaptersPerWeek))
                }
            }
        }
        return planned
    }

    /** The ISO weekday (1 Monday to 7 Sunday) of a day number: day 0, 1970-01-01, was a Thursday. */
    public fun isoWeekdayOf(epochDay: Int): Int = ((epochDay + THURSDAY_OFFSET) % DAYS_IN_WEEK + DAYS_IN_WEEK) % DAYS_IN_WEEK + 1

    public const val STREAK_TITLE: String = "Don't lose your streak"
    public const val STREAK_BODY: String = "You haven't read anything today yet. Open a chapter to keep it going."
    public const val WEEKLY_TITLE: String = "Behind on your reading goal"

    public fun weeklyBody(
        completed: Int,
        target: Int,
    ): String = "You've read $completed of $target chapters this week. There's still time to catch up."

    /** How many days ahead a platform that plans in advance schedules, which keeps it well under the system's pending limit. */
    public const val HORIZON_DAYS: Int = 14

    private const val THURSDAY_OFFSET = 3
    private const val DAYS_IN_WEEK = 7
}
