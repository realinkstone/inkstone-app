package moe.boundless.kmp.updates

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/** Where a [ScheduleAction] goes. WorkManager in the app, a recording sink in the tests. */
internal fun interface WorkScheduler {
    /** Carries out [action]. */
    fun apply(action: ScheduleAction)
}

/** The network a check needs: an unmetered one when the reader asked for it, otherwise any connection. */
internal fun networkTypeFor(requiresUnmetered: Boolean): NetworkType =
    if (requiresUnmetered) NetworkType.UNMETERED else NetworkType.CONNECTED

/** The few lines that hand an action to WorkManager. The rule is in [SchedulePlanMapping] and the constraint in [networkTypeFor]. */
internal class WorkManagerScheduler(
    context: Context,
) : WorkScheduler {
    private val appContext = context.applicationContext

    override fun apply(action: ScheduleAction) {
        val manager = WorkManager.getInstance(appContext)
        when (action) {
            is ScheduleAction.Register -> {
                val spec = action.spec
                val constraints =
                    Constraints
                        .Builder()
                        .setRequiredNetworkType(networkTypeFor(spec.requiresUnmetered))
                        .build()
                val request =
                    PeriodicWorkRequestBuilder<LibraryUpdateWorker>(spec.repeatMinutes, TimeUnit.MINUTES)
                        .setConstraints(constraints)
                        .build()
                val policy =
                    when (spec.policy) {
                        WorkPolicy.Update -> ExistingPeriodicWorkPolicy.UPDATE
                    }
                manager.enqueueUniquePeriodicWork(spec.uniqueName, policy, request)
            }

            is ScheduleAction.Cancel -> {
                manager.cancelUniqueWork(action.uniqueName)
            }
        }
    }
}
