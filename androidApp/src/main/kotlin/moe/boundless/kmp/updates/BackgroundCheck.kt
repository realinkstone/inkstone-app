package moe.boundless.kmp.updates

import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.runDetached
import moe.boundless.core.model.library.DeviceConditions
import moe.boundless.core.model.library.LibraryUpdateRequest
import moe.boundless.core.model.library.NewChaptersNotification
import moe.boundless.core.model.library.UpdateTrigger
import moe.boundless.data.library.LibraryUpdateRunner
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/** What the periodic worker does, apart from the framework so a test can drive it with a fake runner. */
internal object BackgroundCheck {
    /** How long a check may keep picking up titles. Under the ten minutes WorkManager gives a job. */
    val BUDGET: Duration = 9.minutes

    /**
     * Runs one background check and posts what it found. Nothing escapes except cancellation: a failed or skipped check is
     * tried again by the next period, and the worker reports success either way, because a retry would pile work up behind a
     * source that is down.
     */
    suspend fun run(
        runner: LibraryUpdateRunner,
        errorLog: ErrorLog,
        readConditions: () -> DeviceConditions,
        post: (NewChaptersNotification) -> Unit,
    ) {
        runDetached(onFailure = { failure -> errorLog.record("Background library update check crashed: ${failure.message}") }) {
            val request = LibraryUpdateRequest(UpdateTrigger.Background, readConditions(), BUDGET)
            when (val outcome = runner.run(request)) {
                is Outcome.Success -> {
                    val report = outcome.value
                    report.notification?.let(post)
                    if (report.failed > 0) {
                        errorLog.record(
                            "Background library update check failed for ${report.failed} of ${report.checked} checked titles.",
                            LogLevel.Warning,
                        )
                    }
                }

                is Outcome.Failure -> {
                    errorLog.record("Background library update check failed: ${outcome.error.message}")
                }
            }
        }
    }
}
