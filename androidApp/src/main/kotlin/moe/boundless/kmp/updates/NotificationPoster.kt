package moe.boundless.kmp.updates

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import moe.boundless.core.model.library.NewChaptersNotification
import moe.boundless.kmp.MainActivity
import moe.boundless.kmp.R

/**
 * Turns the shared notification content into system notifications: it owns the channel, the permission check and the tap. Not
 * JVM tested: every value it uses comes from [NotificationSpecs], which is.
 */
internal class NotificationPoster(
    context: Context,
) {
    private val appContext = context.applicationContext

    /**
     * Whether a notification can be shown now: on Android 13 and later the permission is granted, and the reader has not turned
     * the app's notifications off. The Library Updates page asks this to know if it should ask for the permission.
     */
    fun canPost(): Boolean {
        val needsPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        val granted =
            !needsPermission ||
                ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        return granted && NotificationManagerCompat.from(appContext).areNotificationsEnabled()
    }

    /**
     * Posts [content], or does nothing when [canPost] says no. A later check posting the same ids replaces what is shown.
     *
     * The permission and the switch are checked by [canPost] just before. `NotificationPermission` is suppressed because the
     * manifest does not declare POST_NOTIFICATIONS until android-shell adds it.
     */
    @SuppressLint("MissingPermission", "NotificationPermission")
    fun post(content: NewChaptersNotification) {
        if (!canPost()) return
        val manager = NotificationManagerCompat.from(appContext)
        manager.createNotificationChannel(channel())
        for (spec in NotificationSpecs.of(content)) {
            manager.notify(spec.id, build(spec))
        }
    }

    private fun channel(): NotificationChannelCompat =
        NotificationChannelCompat
            .Builder(UpdatesChannel.ID, NotificationManagerCompat.IMPORTANCE_DEFAULT)
            .setName(appContext.getString(R.string.updates_channel_name))
            .setDescription(appContext.getString(R.string.updates_channel_description))
            .build()

    private fun build(spec: AndroidNotificationSpec): Notification {
        val builder =
            NotificationCompat
                .Builder(appContext, UpdatesChannel.ID)
                .setSmallIcon(R.drawable.ic_notification_chapters)
                .setContentTitle(spec.title)
                .setContentText(spec.text)
                .setVisibility(
                    when (spec.visibility) {
                        LockScreenVisibility.Private -> NotificationCompat.VISIBILITY_PRIVATE
                        LockScreenVisibility.Secret -> NotificationCompat.VISIBILITY_SECRET
                    },
                ).setGroup(spec.groupKey)
                .setContentIntent(contentIntent(spec.contentLink))
                .setAutoCancel(true)
        spec.inbox?.let { inbox ->
            val style = NotificationCompat.InboxStyle().setBigContentTitle(inbox.contentTitle).setSummaryText(inbox.summaryText)
            inbox.lines.forEach { line -> style.addLine(line) }
            builder.setStyle(style)
        }
        return builder.build()
    }

    // A view of the link in the app's one activity. New task and single top deliver it to the running activity instead of
    // starting a second one.
    private fun contentIntent(link: String): PendingIntent {
        val intent =
            Intent(Intent.ACTION_VIEW, link.toUri(), appContext, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(appContext, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
}
