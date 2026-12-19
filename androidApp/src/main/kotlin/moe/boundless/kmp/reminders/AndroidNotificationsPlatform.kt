package moe.boundless.kmp.reminders

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.net.toUri
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.boundless.core.preferences.ReminderPreferences
import moe.boundless.feature.settings.notifications.NotificationPermissionState
import moe.boundless.feature.settings.notifications.NotificationsPlatform
import moe.boundless.kmp.updates.NotificationPoster
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.bind
import org.koin.dsl.module

/** The Android half of the Notifications page: the system permission, its settings, and the reminder schedule. */
internal val androidRemindersModule =
    module {
        single { AndroidNotificationsPlatform(androidContext(), get()) } bind NotificationsPlatform::class
    }

internal class AndroidNotificationsPlatform(
    context: Context,
    private val preferences: ReminderPreferences,
) : NotificationsPlatform {
    private val appContext = context.applicationContext
    private val poster = NotificationPoster(appContext)
    private var pending: CompletableDeferred<Boolean>? = null

    /** Set by the page while it is on screen: shows the system's permission request. */
    @Volatile
    var requestLauncher: ((String) -> Unit)? = null

    /** The page hands the result of the system's request back. */
    fun onPermissionResult() {
        pending?.complete(poster.canPost())
        pending = null
    }

    override suspend fun permission(): NotificationPermissionState =
        if (poster.canPost()) NotificationPermissionState.Allowed else NotificationPermissionState.Denied

    override suspend fun requestPermission(): Boolean {
        if (poster.canPost()) return true
        // Before Android 13 there is nothing to ask: notifications are either on or switched off in the settings.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        val launcher = requestLauncher ?: return false
        val answer = CompletableDeferred<Boolean>()
        pending = answer
        withContext(Dispatchers.Main) { launcher(Manifest.permission.POST_NOTIFICATIONS) }
        return answer.await()
    }

    override fun openSystemSettings() {
        appContext.startActivity(
            Intent(
                Settings.ACTION_APP_NOTIFICATION_SETTINGS,
            ).putExtra(Settings.EXTRA_APP_PACKAGE, appContext.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    override val hasBackgroundGuide: Boolean = true

    override fun openBackgroundGuide() {
        val maker = Build.MANUFACTURER.lowercase().replace(' ', '-')
        appContext.startActivity(
            Intent(Intent.ACTION_VIEW, "https://dontkillmyapp.com/$maker".toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    override suspend fun refreshReminders() {
        ReminderScheduling.sync(appContext, preferences.current())
    }
}
