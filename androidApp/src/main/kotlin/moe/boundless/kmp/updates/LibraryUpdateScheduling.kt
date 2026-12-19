package moe.boundless.kmp.updates

import android.app.Application
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.runDetached
import moe.boundless.core.model.library.DeviceConditions
import moe.boundless.core.model.library.UpdateSchedule
import moe.boundless.core.preferences.LibraryUpdatePreferences
import moe.boundless.data.library.LibraryUpdateRunner
import moe.boundless.data.library.LibraryUpdateStatusStore
import moe.boundless.kmp.launchUpdateSweepAfterDelay
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Starts the library's background work for the process: keeps the WorkManager job in step with the Library Updates settings
 * and runs the check a few seconds after launch. The composition root asks Koin for the collaborators and hands them in, so
 * nothing here asks Koin for anything.
 */
internal object LibraryUpdateScheduling {
    /** How long after the app starts the launch check runs. */
    val LAUNCH_DELAY: Duration = 10.seconds

    private const val TAG = "LibraryUpdateScheduling"

    /** Wires the real WorkManager and the real device. Both hold no rule, so [start] is what the tests drive. */
    fun install(
        app: Application,
        scope: CoroutineScope,
        preferences: LibraryUpdatePreferences,
        statusStore: LibraryUpdateStatusStore,
        runner: LibraryUpdateRunner,
        errorLog: ErrorLog,
    ) {
        val reader = AndroidDeviceConditionsReader(app)
        start(scope, preferences, statusStore, runner, errorLog, WorkManagerScheduler(app), reader::read, Clock.System)
    }

    /**
     * Applies the plan of the settings now and after each change that alters it, and schedules the launch check. A plan equal
     * to the one just applied is not applied again, so a change to a setting the job does not use asks WorkManager for nothing.
     * Nothing it does can end the scope: a failure is written to [errorLog].
     */
    fun start(
        scope: CoroutineScope,
        preferences: LibraryUpdatePreferences,
        statusStore: LibraryUpdateStatusStore,
        runner: LibraryUpdateRunner,
        errorLog: ErrorLog,
        scheduler: WorkScheduler,
        readConditions: () -> DeviceConditions,
        clock: Clock,
        launchDelay: Duration = LAUNCH_DELAY,
    ) {
        scope.launch {
            runDetached(onFailure = { failure ->
                errorLog.record("Library update scheduling stopped: ${failure.message}", LogLevel.Warning)
            }) {
                preferences.settings
                    .map { settings -> SchedulePlanMapping.of(UpdateSchedule.plan(settings)) }
                    .distinctUntilChanged()
                    .collect { action ->
                        runDetached(
                            onFailure = { failure ->
                                errorLog.record("Library update scheduling failed: ${failure.message}", LogLevel.Warning)
                            },
                        ) { scheduler.apply(action) }
                    }
            }
        }
        val launchCheck = LaunchCheckPolicy(preferences, statusStore, runner, errorLog, readConditions, clock)
        scope.launchUpdateSweepAfterDelay(
            startDelay = launchDelay,
            onFailure = { failure -> Log.w(TAG, "The library check at launch failed.", failure) },
        ) {
            launchCheck.runIfDue()
        }
    }
}
