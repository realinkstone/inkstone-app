package moe.boundless.feature.settings.notifications

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.reminders.ReminderPlanner
import moe.boundless.core.model.reminders.ReminderSettings
import moe.boundless.core.preferences.ReminderPreferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

private class StoredReminders(
    initial: ReminderSettings,
) : ReminderPreferences {
    val value = MutableStateFlow(initial)
    override val settings: Flow<ReminderSettings> = value

    override suspend fun update(change: (ReminderSettings) -> ReminderSettings) {
        value.value = change(value.value)
    }

    override suspend fun current(): ReminderSettings = value.value
}

private fun read(
    at: String,
    progress: Double = 1.0,
) = HistoryRecord(
    series = SeriesRef("s", "a"),
    chapterId = at,
    sourceLabel = "S",
    title = "A",
    chapterLabel = "1",
    chapterIndex = 0,
    chapterNumber = 1.0,
    progressFraction = progress,
    timeReadMs = 1_000,
    isNovel = false,
    timestampEpochMillis = Instant.parse(at).toEpochMilliseconds(),
    updatedAtEpochMillis = 1L,
    coverUrl = null,
)

class ReminderPlansTest {
    // Thursday 2026-10-22, nine in the morning UTC.
    private val clock =
        object : Clock {
            override fun now(): Instant = Instant.parse("2026-10-22T09:00:00Z")
        }

    private fun plans(settings: ReminderSettings): ReminderPlans =
        ReminderPlans(StoredReminders(settings), MutableStateFlow(emptyList()), clock) {
            TimeZone.UTC
        }

    @Test
    fun `a streak reminder is set for the evening of each day with its date in parts`() {
        val plan = plans(ReminderSettings(streakEnabled = true)).plan(ReminderSettings(streakEnabled = true), emptyList())
        assertEquals(ReminderPlanner.HORIZON_DAYS, plan.size)
        val first = plan.first()
        assertEquals("reminder.streak.20748", first.id)
        assertEquals(listOf(2026, 10, 22, ReminderPlanner.HOUR), listOf(first.year, first.month, first.day, first.hour))
        assertEquals(ReminderPlanner.STREAK_TITLE, first.title)
        assertEquals(2026, plan[10].year)
        assertEquals(listOf(11, 1), listOf(plan[10].month, plan[10].day))
    }

    @Test
    fun `reading today takes today's reminder out of the plan`() {
        val settings = ReminderSettings(streakEnabled = true)
        val plan = plans(settings).plan(settings, listOf(read("2026-10-22T07:30:00Z", progress = 0.2)))
        assertEquals("reminder.streak.20749", plan.first().id)
        assertEquals(listOf(10, 23), listOf(plan.first().month, plan.first().day))
    }

    @Test
    fun `only chapters read to the end count toward the weekly goal`() {
        val settings = ReminderSettings(weeklyGoalEnabled = true, chaptersPerWeek = 7)
        val records = listOf(18, 19, 20, 21, 22).map { read("2026-10-${it}T08:00:00Z") } + read("2026-10-21T20:00:00Z", progress = 0.3)
        val plan = plans(settings).plan(settings, records)
        // Five finished chapters keep Thursday level with the line, so the first reminder is Friday's.
        assertEquals("reminder.weekly.20749", plan.first().id)
        assertEquals(ReminderPlanner.weeklyBody(5, 7), plan.first().body)
        assertFalse(plan.any { it.id == "reminder.weekly.20751" })
    }

    @Test
    fun `the plan follows the settings and the history`() =
        runTest {
            val prefs = StoredReminders(ReminderSettings())
            val history = MutableStateFlow(emptyList<HistoryRecord>())
            val plans = ReminderPlans(prefs, history, clock) { TimeZone.UTC }
            assertTrue(plans.current().isEmpty())
            prefs.update { it.copy(streakEnabled = true) }
            assertEquals(ReminderPlanner.HORIZON_DAYS, plans.changes.first().size)
            history.value = listOf(read("2026-10-22T07:30:00Z"))
            assertEquals(ReminderPlanner.HORIZON_DAYS - 1, plans.current().size)
        }
}
