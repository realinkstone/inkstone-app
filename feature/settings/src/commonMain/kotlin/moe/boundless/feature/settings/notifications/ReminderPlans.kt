package moe.boundless.feature.settings.notifications

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.reminders.PlannedReminder
import moe.boundless.core.model.reminders.ReminderKind
import moe.boundless.core.model.reminders.ReminderPlanner
import moe.boundless.core.model.reminders.ReminderSettings
import moe.boundless.core.preferences.ReminderPreferences
import kotlin.time.Clock
import kotlin.time.Instant

/** One notification a platform that plans ahead hands to the system: [id] is stable, so planning again replaces it. */
public data class ScheduledReminder(
    val id: String,
    val year: Int,
    val month: Int,
    val day: Int,
    val hour: Int,
    val title: String,
    val body: String,
)

/**
 * The reminders to have scheduled for the coming days, from what the reader turned on and read. For Apple, which cannot check the
 * condition when the evening comes: the plan is made again every time a setting or the history changes, and when the app comes
 * to the front, so a day the reader has read is taken back.
 */
public class ReminderPlans internal constructor(
    private val preferences: ReminderPreferences,
    private val historyRecords: Flow<List<HistoryRecord>>,
    private val clock: Clock,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) {
    /** The plan now and after every change to a setting or the history. */
    public val changes: Flow<List<ScheduledReminder>> =
        combine(preferences.settings, historyRecords) { settings, records -> plan(settings, records) }

    /** The plan as it stands at this moment. */
    public suspend fun current(): List<ScheduledReminder> = plan(preferences.current(), historyRecords.first())

    internal fun plan(
        settings: ReminderSettings,
        records: List<HistoryRecord>,
    ): List<ScheduledReminder> {
        val zone = zone()
        val now = clock.now().toLocalDateTime(zone)
        val completed = records.filter { it.progressFraction >= ReminderPlanner.COMPLETED_FRACTION }.map { dayOf(it, zone) }
        val read = records.map { dayOf(it, zone) }
        return ReminderPlanner
            .upcoming(settings, completed, read, now.date.toEpochDays().toInt(), now.hour)
            .map { it.scheduled() }
    }

    private fun dayOf(
        record: HistoryRecord,
        zone: TimeZone,
    ): Int =
        Instant
            .fromEpochMilliseconds(record.timestampEpochMillis)
            .toLocalDateTime(zone)
            .date
            .toEpochDays()
            .toInt()

    private fun PlannedReminder.scheduled(): ScheduledReminder {
        val date = LocalDate.fromEpochDays(epochDay)
        val name = if (kind == ReminderKind.Streak) "streak" else "weekly"
        return ScheduledReminder("reminder.$name.$epochDay", date.year, date.month.number, date.day, ReminderPlanner.HOUR, title, body)
    }
}
