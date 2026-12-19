package moe.boundless.desktop.app

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.library.LibraryUpdateRequest
import moe.boundless.core.model.library.UpdateTrigger
import moe.boundless.core.preferences.LibraryUpdatePreferences
import moe.boundless.data.library.LibraryUpdateRunner
import moe.boundless.data.library.LibraryUpdateStatusStore
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * The automatic library checks of the Windows app. There is no background service when the window is closed, so the checks run in the
 * process: one a short while after the app starts when the last one is older than the interval, then one each interval for as long as
 * the app stays open, as long as Auto-check is on. The runner applies the same rules as on every platform (nothing runs with the
 * switch off, a launch check waits for its interval), so a check that has nothing to do touches nothing.
 */
internal object DesktopUpdateScheduling {
    /** How long after the start the launch check waits, so the first screen is not competing with it. */
    val LAUNCH_DELAY: Duration = 20.seconds

    /** The least time between two automatic checks, however stale the last one was. */
    val MIN_WAIT: Duration = 1.minutes

    /** Starts watching the settings in [scope]. A failure of a check is written to [errorLog] and never ends the watch. */
    fun start(
        scope: CoroutineScope,
        preferences: LibraryUpdatePreferences,
        statusStore: LibraryUpdateStatusStore,
        runner: LibraryUpdateRunner,
        errorLog: ErrorLog,
        clock: Clock = Clock.System,
        launchDelay: Duration = LAUNCH_DELAY,
    ) {
        scope.launch {
            delay(launchDelay)
            attempt(UpdateTrigger.Launch, runner, errorLog)
            preferences.settings
                .map { it.autoCheckEnabled to it.checkIntervalHours.coerceAtLeast(1) }
                .distinctUntilChanged()
                .collectLatest { (enabled, hours) ->
                    if (!enabled) return@collectLatest
                    while (true) {
                        delay(untilNext(statusStore.status.firstOrNull()?.atEpochMillis, hours.hours, clock.now().toEpochMilliseconds()))
                        attempt(UpdateTrigger.Background, runner, errorLog)
                    }
                }
        }
    }

    /** How long to wait for the next automatic check: what is left of the interval since the last check, at least [MIN_WAIT]. */
    fun untilNext(
        lastCheckAtEpochMillis: Long?,
        interval: Duration,
        nowEpochMillis: Long,
    ): Duration {
        if (lastCheckAtEpochMillis == null) return interval
        val left = (lastCheckAtEpochMillis + interval.inWholeMilliseconds - nowEpochMillis).coerceIn(0L, interval.inWholeMilliseconds)
        return maxOf(left.milliseconds, MIN_WAIT)
    }

    private suspend fun attempt(
        trigger: UpdateTrigger,
        runner: LibraryUpdateRunner,
        errorLog: ErrorLog,
    ) {
        try {
            val outcome = runner.run(LibraryUpdateRequest(trigger))
            if (outcome is Outcome.Failure) errorLog.record("Library update check failed: ${outcome.error.message}", LogLevel.Warning)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            errorLog.record("Library update check stopped: ${failure.message}", LogLevel.Warning)
        }
    }
}
