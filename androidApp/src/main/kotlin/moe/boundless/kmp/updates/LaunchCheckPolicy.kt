package moe.boundless.kmp.updates

import kotlinx.coroutines.flow.firstOrNull
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.library.DeviceConditions
import moe.boundless.core.model.library.LibraryUpdateRequest
import moe.boundless.core.model.library.UpdateSchedule
import moe.boundless.core.model.library.UpdateTrigger
import moe.boundless.core.preferences.LibraryUpdatePreferences
import moe.boundless.data.library.LibraryUpdateRunner
import moe.boundless.data.library.LibraryUpdateStatusStore
import kotlin.time.Clock

/**
 * The check a few seconds after the app starts. It asks [UpdateSchedule] whether a launch check may start (automatic checks on,
 * no power saving, a connection the settings allow, the last check older than the interval) and only then wakes the runner.
 * The runner applies the same rule again; asking first keeps a launch that has nothing to do from touching the library.
 */
internal class LaunchCheckPolicy(
    private val preferences: LibraryUpdatePreferences,
    private val statusStore: LibraryUpdateStatusStore,
    private val runner: LibraryUpdateRunner,
    private val errorLog: ErrorLog,
    private val readConditions: () -> DeviceConditions,
    private val clock: Clock,
) {
    /** Runs the launch check when it is due and returns whether it ran. A failed run is written to the error log. */
    suspend fun runIfDue(): Boolean {
        val settings = preferences.settings.firstOrNull() ?: return false
        val lastCheck = statusStore.status.firstOrNull()?.atEpochMillis
        val conditions = readConditions()
        val reason =
            UpdateSchedule.reasonNotToRun(UpdateTrigger.Launch, settings, conditions, lastCheck, clock.now().toEpochMilliseconds())
        if (reason != null) return false
        val outcome = runner.run(LibraryUpdateRequest(UpdateTrigger.Launch, conditions))
        if (outcome is Outcome.Failure) {
            errorLog.record("Library update check at launch failed: ${outcome.error.message}", LogLevel.Warning)
        }
        return true
    }
}
