package moe.boundless.kmp.backup

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import moe.boundless.core.common.runDetached
import moe.boundless.core.model.backup.BackupSchedule
import moe.boundless.core.preferences.backup.BackupSchedulePreferences
import moe.boundless.feature.backup.auto.AutoBackupRunner
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds

private const val TAG = "BackupScheduling"
private const val UNIQUE_NAME = "auto-backup"

/** The periodic automatic backup. WorkManager builds it, so it is one of the places outside a module that asks Koin for the runner. */
internal class AutoBackupWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params),
    KoinComponent {
    override suspend fun doWork(): Result {
        runDetached(onFailure = { failure ->
            Log.w(TAG, "The automatic backup could not start.", failure)
        }) { get<AutoBackupRunner>().runIfDue() }
        return Result.success()
    }
}

/**
 * Keeps the WorkManager job in step with the Automatic Backup settings and checks once shortly after launch. The job needs a battery
 * that is not low and storage that is not low, and no network: a snapshot is local file work.
 */
internal object BackupScheduling {
    private val LAUNCH_DELAY = 15.seconds

    fun install(
        app: Application,
        scope: CoroutineScope,
        schedule: BackupSchedulePreferences,
        runner: AutoBackupRunner,
    ) {
        scope.launch {
            schedule.settings.map { BackupSchedule.plan(it) }.distinctUntilChanged().collect { plan ->
                val manager = WorkManager.getInstance(app)
                if (!plan.enabled) {
                    manager.cancelUniqueWork(UNIQUE_NAME)
                } else {
                    val constraints =
                        Constraints
                            .Builder()
                            .setRequiresBatteryNotLow(true)
                            .setRequiresStorageNotLow(true)
                            .build()
                    val request =
                        PeriodicWorkRequestBuilder<AutoBackupWorker>(
                            plan.repeatMinutes,
                            TimeUnit.MINUTES,
                        ).setConstraints(constraints).build()
                    manager.enqueueUniquePeriodicWork(UNIQUE_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
                }
            }
        }
        scope.launch {
            delay(LAUNCH_DELAY)
            runDetached(onFailure = { failure -> Log.w(TAG, "The launch backup check failed.", failure) }) { runner.runIfDue() }
        }
    }
}
