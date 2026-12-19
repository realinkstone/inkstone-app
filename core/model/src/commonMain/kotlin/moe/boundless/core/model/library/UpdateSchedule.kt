package moe.boundless.core.model.library

/** What a platform scheduler registers for the periodic check. */
public data class SchedulePlan(
    /** False cancels the work. */
    val enabled: Boolean,
    /** The least time between two checks. The system may run it later: the interval is a minimum, not a promise. */
    val repeatMinutes: Long,
    /** The check wants a connection that is not metered (Android WorkManager's unmetered constraint). */
    val requiresUnmetered: Boolean,
)

/**
 * When a check runs and when it does not: one pure rule for both platforms, the schedulers and the launch check (the Flutter
 * `launchSweepDue`, `runLibraryUpdateBackgroundCheck`'s early returns and `LibraryUpdateBackgroundScheduler._sync`).
 * A manual check always runs. A background or launch check does nothing while Battery Saver or Low Power Mode is on, and
 * obeys the Wi-Fi Only and Unmetered Only switches.
 */
public object UpdateSchedule {
    private const val MINUTES_PER_HOUR: Long = 60L
    private const val MILLIS_PER_HOUR: Long = 3_600_000L

    /** The work to register for [settings]. */
    public fun plan(settings: LibraryUpdateSettings): SchedulePlan =
        SchedulePlan(
            enabled = settings.autoCheckEnabled,
            repeatMinutes = settings.checkIntervalHours.coerceAtLeast(1) * MINUTES_PER_HOUR,
            requiresUnmetered = settings.unmeteredOnly,
        )

    /**
     * Whether a launch check is due: nothing ran yet, or the last check of any kind is older than the interval. A last check
     * dated in the future (a clock that moved back) does not block it.
     */
    public fun launchDue(
        lastCheckAtEpochMillis: Long?,
        intervalHours: Int,
        nowEpochMillis: Long,
    ): Boolean {
        if (lastCheckAtEpochMillis == null) return true
        val age = nowEpochMillis - lastCheckAtEpochMillis
        return age < 0 || age >= intervalHours.coerceAtLeast(1) * MILLIS_PER_HOUR
    }

    /**
     * Why a check of [trigger] must not start now, or null when it may. Checked in this order: automatic checks off, power
     * saving, no connection, Wi-Fi Only on a cellular connection, Unmetered Only on a metered one, and for a launch check
     * that the last check is recent enough.
     */
    public fun reasonNotToRun(
        trigger: UpdateTrigger,
        settings: LibraryUpdateSettings,
        conditions: DeviceConditions,
        lastCheckAtEpochMillis: Long?,
        nowEpochMillis: Long,
    ): NotRunReason? {
        if (trigger == UpdateTrigger.Manual) return null
        return when {
            !settings.autoCheckEnabled -> {
                NotRunReason.AutoCheckOff
            }

            conditions.powerSaving -> {
                NotRunReason.PowerSaving
            }

            conditions.network == NetworkKind.None -> {
                NotRunReason.NoConnection
            }

            settings.wifiOnly && conditions.network != NetworkKind.Wifi -> {
                NotRunReason.WifiOnly
            }

            settings.unmeteredOnly && conditions.metered -> {
                NotRunReason.UnmeteredOnly
            }

            trigger == UpdateTrigger.Launch && !launchDue(lastCheckAtEpochMillis, settings.checkIntervalHours, nowEpochMillis) -> {
                NotRunReason.NotDue
            }

            else -> {
                null
            }
        }
    }
}
