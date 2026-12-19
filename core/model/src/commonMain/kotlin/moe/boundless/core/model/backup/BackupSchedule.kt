package moe.boundless.core.model.backup

import moe.boundless.core.model.library.SchedulePlan

/** When an automatic backup is due and what a platform scheduler registers for it: one pure rule for both platforms. */
public object BackupSchedule {
    private const val MINUTES_PER_HOUR: Long = 60L
    private const val MILLIS_PER_HOUR: Long = 3_600_000L

    /**
     * Whether a backup is due at [nowEpochMillis]: automatic backup is on and none ever ran, or the last one is at least the
     * interval old, or it is dated in the future (a clock that moved back). An interval below one hour counts as one hour.
     */
    public fun isDue(
        settings: BackupScheduleSettings,
        nowEpochMillis: Long,
    ): Boolean {
        if (!settings.enabled) return false
        val last = settings.lastAtEpochMillis ?: return true
        val age = nowEpochMillis - last
        return age < 0 || age >= settings.intervalHours.coerceAtLeast(1) * MILLIS_PER_HOUR
    }

    /** The work to register for [settings]. It has no network or unmetered constraint: a snapshot is local file work. */
    public fun plan(settings: BackupScheduleSettings): SchedulePlan =
        SchedulePlan(
            enabled = settings.enabled,
            repeatMinutes = settings.intervalHours.coerceAtLeast(1) * MINUTES_PER_HOUR,
            requiresUnmetered = false,
        )
}
