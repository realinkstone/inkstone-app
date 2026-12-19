package moe.boundless.kmp.downloads

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import moe.boundless.data.downloads.RetryScheduler
import moe.boundless.kmp.updates.networkTypeFor
import java.util.concurrent.TimeUnit

/**
 * Wakes the download queue through WorkManager when a failed chapter's automatic retry is due, so it is tried again with the app
 * closed. One job at a time: a new time replaces the last. It waits for a link, an unmetered one when the gates would not let the
 * chapter go on mobile data. The rule of when and what is the engine's, so this is only the hand over to WorkManager.
 */
internal class WorkManagerRetryScheduler(
    context: Context,
    private val now: () -> Long = System::currentTimeMillis,
) : RetryScheduler {
    private val appContext = context.applicationContext

    override fun schedule(
        atEpochMillis: Long,
        unmeteredOnly: Boolean,
    ) {
        val constraints =
            Constraints
                .Builder()
                .setRequiredNetworkType(networkTypeFor(unmeteredOnly))
                .build()
        val request =
            OneTimeWorkRequestBuilder<DownloadRetryWorker>()
                .setInitialDelay((atEpochMillis - now()).coerceAtLeast(0L), TimeUnit.MILLISECONDS)
                .setConstraints(constraints)
                .build()
        try {
            WorkManager.getInstance(appContext).enqueueUniqueWork(UNIQUE_NAME, ExistingWorkPolicy.REPLACE, request)
        } catch (e: IllegalStateException) {
            // WorkManager is not up: the retry then waits for the timer of the process or the next launch.
            Log.w(TAG, "The download retry could not be scheduled.", e)
        }
    }

    override fun cancel() {
        try {
            WorkManager.getInstance(appContext).cancelUniqueWork(UNIQUE_NAME)
        } catch (e: IllegalStateException) {
            Log.w(TAG, "The download retry could not be cancelled.", e)
        }
    }

    internal companion object {
        const val UNIQUE_NAME = "download_retry"
        private const val TAG = "WorkManagerRetry"
    }
}
