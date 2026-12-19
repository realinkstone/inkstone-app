package moe.boundless.kmp.downloads

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import moe.boundless.core.common.runDetached
import moe.boundless.feature.downloads.engine.DownloadEngine
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import kotlin.time.Duration.Companion.minutes

/**
 * The wake of a failed chapter's automatic retry. WorkManager builds the worker itself, so this asks Koin for the engine. It wakes
 * the queue, which puts the chapters that came due back in line, and stays until nothing is transferring so the process lives while
 * they download. A thin shell over [DownloadEngine.runUntilIdle].
 */
internal class DownloadRetryWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params),
    KoinComponent {
    override suspend fun doWork(): Result {
        runDetached(onFailure = { failure -> Log.w(TAG, "The download retry could not run.", failure) }) {
            get<DownloadEngine>().runUntilIdle(HOLD_LIMIT)
        }
        return Result.success()
    }

    private companion object {
        const val TAG = "DownloadRetryWorker"

        // WorkManager ends a job after about ten minutes.
        val HOLD_LIMIT = 9.minutes
    }
}
