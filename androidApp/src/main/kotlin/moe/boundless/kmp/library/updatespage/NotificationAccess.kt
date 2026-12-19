package moe.boundless.kmp.library.updatespage

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import moe.boundless.kmp.updates.NotificationPoster

/**
 * Where the Library Updates page stands with notifications. [canPost] is whether a notification can be shown now (the permission
 * on Android 13 and later, and the app's notifications switched on). [askOnce] shows the system's request the first time it is
 * called on a version that needs one and never again; a refusal leaves [canPost] false and the page says so. [openSettings] opens
 * the app's notification settings.
 */
@Stable
internal class NotificationAccess(
    private val poster: NotificationPoster,
    private val ask: NotificationAsk,
    private val scope: CoroutineScope,
    private val postable: MutableState<Boolean>,
    private val requestPermission: (String) -> Unit,
    showSettings: () -> Unit,
) {
    /** Whether a notification can be shown now. */
    val canPost: Boolean get() = postable.value

    /** Reads the state again, after the reader may have changed it in the system settings. */
    fun refresh() {
        postable.value = poster.canPost()
    }

    /** Asks for the permission by the rule of [askForNotificationsOnce]: on a version that needs it, and once. */
    val askOnce: () -> Unit = {
        scope.launch {
            askForNotificationsOnce(
                sdkInt = Build.VERSION.SDK_INT,
                canPost = poster::canPost,
                ask = ask,
                io = Dispatchers.IO,
                request = { requestPermission(Manifest.permission.POST_NOTIFICATIONS) },
            )
        }
    }

    /** Opens the notification settings of this app. */
    val openSettings: () -> Unit = showSettings
}

/** Remembers the [NotificationAccess] of the page and keeps `canPost` fresh when the page comes back from the system settings. */
@Composable
internal fun rememberNotificationAccess(): NotificationAccess {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val poster = remember(context) { NotificationPoster(context) }
    val postable = remember(poster) { mutableStateOf(poster.canPost()) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { postable.value = poster.canPost() }
    val access =
        remember(context, scope, poster, postable, launcher) {
            NotificationAccess(
                poster = poster,
                ask = PreferencesNotificationAsk(context),
                scope = scope,
                postable = postable,
                requestPermission = { permission -> launcher.launch(permission) },
                showSettings = { context.startActivity(notificationSettingsIntent(context)) },
            )
        }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { access.refresh() }
    return access
}

private fun notificationSettingsIntent(context: Context): Intent =
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
