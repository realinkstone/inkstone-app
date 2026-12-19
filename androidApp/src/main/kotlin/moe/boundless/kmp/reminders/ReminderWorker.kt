package moe.boundless.kmp.reminders

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.flow.first
import moe.boundless.core.common.runDetached
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.reminders.ReminderPlanner
import moe.boundless.core.preferences.ReminderPreferences
import moe.boundless.data.library.ReadingHistory
import moe.boundless.kmp.R
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * The evening check of a reminder. When it fires it reads the reader's settings and history, so the condition is judged at that
 * moment (nothing read today, or a week behind its pace) and a notification is shown only then. WorkManager builds the worker
 * itself, so this asks Koin for the two stores, like the library check does.
 */
internal class ReminderWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params),
    KoinComponent {
    override suspend fun doWork(): Result {
        val kind =
            inputData.getString(KIND)?.let { name -> ReminderKind.entries.firstOrNull { it.name == name } } ?: return Result.success()
        runDetached(onFailure = { failure -> Log.w(TAG, "A reminder check failed.", failure) }) {
            val settings = get<ReminderPreferences>().current()
            val records = get<ReadingHistory>().records.first()
            val notifier = ReminderNotifier(applicationContext)
            when (kind) {
                ReminderKind.Streak -> {
                    if (settings.streakEnabled && ReminderPlanner.streakDue(readToday(records))) {
                        notifier.post(
                            kind,
                            applicationContext.getString(R.string.reminder_streak_title),
                            applicationContext.getString(R.string.reminder_streak_body),
                        )
                    }
                }

                ReminderKind.WeeklyGoal -> {
                    if (settings.weeklyGoalEnabled) weeklyGoal(records, settings.chaptersPerWeek, notifier)
                }
            }
        }
        // The next evening is queued from here, so a clock change cannot leave the schedule an hour off.
        runDetached(onFailure = { failure -> Log.w(TAG, "A reminder could not be queued again.", failure) }) {
            val settings = get<ReminderPreferences>().current()
            val on = if (kind == ReminderKind.Streak) settings.streakEnabled else settings.weeklyGoalEnabled
            ReminderScheduling.rearm(applicationContext, kind, on)
        }
        return Result.success()
    }

    private fun weeklyGoal(
        records: List<HistoryRecord>,
        target: Int,
        notifier: ReminderNotifier,
    ) {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val days = records.filter { it.progressFraction >= ReminderPlanner.COMPLETED_FRACTION }.map { dayOf(it, zone) }
        val weekday = today.dayOfWeek.value
        val completed = ReminderPlanner.completedThisWeek(days, today.toEpochDay().toInt(), weekday)
        if (ReminderPlanner.isBehind(completed, target, ReminderPlanner.daysIntoWeek(weekday))) {
            notifier.post(
                ReminderKind.WeeklyGoal,
                applicationContext.getString(R.string.reminder_weekly_title),
                applicationContext.resources.getQuantityString(R.plurals.reminder_weekly_body, completed, completed, target),
            )
        }
    }

    private fun readToday(records: List<HistoryRecord>): Boolean {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone).toEpochDay().toInt()
        return records.any { dayOf(it, zone) == today }
    }

    private fun dayOf(
        record: HistoryRecord,
        zone: ZoneId,
    ): Int =
        Instant
            .ofEpochMilli(record.timestampEpochMillis)
            .atZone(zone)
            .toLocalDate()
            .toEpochDay()
            .toInt()

    companion object {
        const val KIND = "kind"
        private const val TAG = "ReminderWorker"
    }
}
