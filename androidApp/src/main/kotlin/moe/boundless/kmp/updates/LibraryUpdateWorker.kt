package moe.boundless.kmp.updates

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import moe.boundless.core.common.runDetached
import org.koin.core.component.KoinComponent
import org.koin.core.component.get

/**
 * The periodic library check. WorkManager builds the worker itself, so this is one of the places outside a module definition
 * that ask Koin for a type (ARCHITECTURE.md): the runner contract and the error log. A thin shell over [BackgroundCheck].
 */
internal class LibraryUpdateWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params),
    KoinComponent {
    override suspend fun doWork(): Result {
        val reader = AndroidDeviceConditionsReader(applicationContext)
        val poster = NotificationPoster(applicationContext)
        // Resolving the runner can fail if the graph is not up, and that must not end the job with an error either.
        runDetached(onFailure = { failure -> Log.w(TAG, "The background library check could not start.", failure) }) {
            BackgroundCheck.run(runner = get(), errorLog = get(), readConditions = reader::read, post = poster::post)
        }
        return Result.success()
    }

    private companion object {
        const val TAG = "LibraryUpdateWorker"
    }
}
