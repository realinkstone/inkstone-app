package moe.boundless.kmp.library.updatespage

import android.content.Context
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import moe.boundless.kmp.updates.NotificationPermission

private const val PREFS_NAME = "library_updates_page"
private const val KEY_ASKED = "notification_permission_asked"

/** Remembers that the page has asked for the notification permission, so it asks once. Not for the main thread. */
internal interface NotificationAsk {
    /** Whether the request was shown before. */
    fun askedBefore(): Boolean

    /** Notes that the request is being shown. */
    fun markAsked()
}

/** The [NotificationAsk] kept in the app's shared preferences. */
internal class PreferencesNotificationAsk(
    context: Context,
) : NotificationAsk {
    private val appContext = context.applicationContext

    override fun askedBefore(): Boolean = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getBoolean(KEY_ASKED, false)

    override fun markAsked() {
        appContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ASKED, true)
            .apply()
    }
}

/**
 * Shows the system's permission request through [request] when [NotificationPermission.shouldAsk] says to, and marks first that
 * it did, so a second call (or a process that dies while the dialog is up) never asks twice. The flag is read and written on
 * [io]. [canPost] is read once, after the flag, because the reader may have granted the permission in the meantime.
 */
internal suspend fun askForNotificationsOnce(
    sdkInt: Int,
    canPost: () -> Boolean,
    ask: NotificationAsk,
    io: CoroutineDispatcher,
    request: () -> Unit,
) {
    val askedBefore = withContext(io) { ask.askedBefore() }
    if (!NotificationPermission.shouldAsk(sdkInt, enabled = canPost(), askedBefore = askedBefore)) return
    withContext(io) { ask.markAsked() }
    request()
}
