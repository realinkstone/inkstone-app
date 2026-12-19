package moe.boundless.kmp.reminders

import android.content.Context
import android.content.SharedPreferences
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import moe.boundless.core.model.reminders.ReminderPlanner
import moe.boundless.core.model.reminders.ReminderSettings
import moe.boundless.core.preferences.ReminderPreferences
import java.time.Duration
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/**
 * Keeps the evening reminders scheduled to match what the reader turned on. Each reminder is a job at the next evening
 * slot (inexact, so no exact alarm permission is needed) and judges its condition when it fires; one that is turned on after the
 * slot has passed gets a single catch up check a minute later, once a day.
 */
internal object ReminderScheduling {
    private const val CATCH_UP_MINUTES = 1L
    private const val STATE = "reminder_schedule"

    /** Applies once at launch and again every time the reader changes a reminder. */
    fun install(
        context: Context,
        scope: CoroutineScope,
        preferences: ReminderPreferences,
    ) {
        scope.launch { preferences.settings.collect { sync(context, it) } }
    }

    fun sync(
        context: Context,
        settings: ReminderSettings,
        now: ZonedDateTime = ZonedDateTime.now(ZoneId.systemDefault()),
    ) {
        val work = WorkManager.getInstance(context)
        val state = context.getSharedPreferences(STATE, Context.MODE_PRIVATE)
        schedule(work, state, ReminderKind.Streak, settings.streakEnabled, now)
        schedule(work, state, ReminderKind.WeeklyGoal, settings.weeklyGoalEnabled, now)
    }

    private fun schedule(
        work: WorkManager,
        state: SharedPreferences,
        kind: ReminderKind,
        enabled: Boolean,
        now: ZonedDateTime,
    ) {
        val name = periodicName(kind)
        // Whether it was on before, so a launch or a change to another setting is not taken for turning it on.
        val wasOn = state.getBoolean(name, false)
        if (wasOn != enabled) state.edit().putBoolean(name, enabled).apply()
        if (!enabled) {
            work.cancelUniqueWork(name)
            return
        }
        enqueueNext(work, kind, now)
        if (catchesUp(wasOn, now)) {
            val catchUp =
                OneTimeWorkRequestBuilder<ReminderWorker>()
                    .setInitialDelay(CATCH_UP_MINUTES, TimeUnit.MINUTES)
                    .setInputData(Data.Builder().putString(ReminderWorker.KIND, kind.name).build())
                    .build()
            work.enqueueUniqueWork("${name}_${now.toLocalDate()}", ExistingWorkPolicy.KEEP, catchUp)
        }
    }

    /**
     * The next evening check as one job, not a 24 hour period: a period keeps its length across a clock change, so after daylight saving
     * or a trip it would fire an hour off. Each check queues the next one when it ends (see [rearm]), and a launch queues it again.
     */
    private fun enqueueNext(
        work: WorkManager,
        kind: ReminderKind,
        now: ZonedDateTime,
    ) {
        val input = Data.Builder().putString(ReminderWorker.KIND, kind.name).build()
        val next =
            OneTimeWorkRequestBuilder<ReminderWorker>()
                .setInitialDelay(untilNextEvening(now), TimeUnit.MILLISECONDS)
                .setInputData(input)
                .build()
        work.enqueueUniqueWork(periodicName(kind), ExistingWorkPolicy.REPLACE, next)
    }

    /** Queues the next evening check of [kind] after one has run, when the reminder is still on. */
    fun rearm(
        context: Context,
        kind: ReminderKind,
        enabled: Boolean,
        now: ZonedDateTime = ZonedDateTime.now(ZoneId.systemDefault()),
    ) {
        if (enabled) enqueueNext(WorkManager.getInstance(context), kind, now)
    }

    private fun periodicName(kind: ReminderKind): String = "reminder_${kind.channelId}"

    /** The milliseconds until the next evening slot: today's when it is still ahead, tomorrow's after. */
    internal fun untilNextEvening(now: ZonedDateTime): Long {
        var slot = now.toLocalDate().atTime(ReminderPlanner.HOUR, 0).atZone(now.zone)
        if (!slot.isAfter(now)) slot = slot.plusDays(1)
        return Duration.between(now, slot).toMillis()
    }

    internal fun pastEvening(now: ZonedDateTime): Boolean = now.hour >= ReminderPlanner.HOUR

    /** A reminder turned on after today's slot is checked once a minute later; one that was on already waits for the next slot. */
    internal fun catchesUp(
        wasOn: Boolean,
        now: ZonedDateTime,
    ): Boolean = !wasOn && pastEvening(now)
}
