package moe.boundless.kmp.reminders

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import moe.boundless.kmp.MainActivity
import moe.boundless.kmp.R
import moe.boundless.kmp.updates.NotificationPoster

/** Which reminder a notification is for: its channel and its fixed id, so a second one replaces the first. */
internal enum class ReminderKind(
    val channelId: String,
    val notificationId: Int,
) {
    Streak("streak_reminder", 9001),
    WeeklyGoal("weekly_goal_reminder", 9201),
}

/** Shows a reminder: the channel, the permission check and the tap that opens the app. Its words come from `ReminderPlanner`. */
internal class ReminderNotifier(
    context: Context,
) {
    private val appContext = context.applicationContext

    @SuppressLint("MissingPermission")
    fun post(
        kind: ReminderKind,
        title: String,
        text: String,
    ) {
        if (!NotificationPoster(appContext).canPost()) return
        val manager = NotificationManagerCompat.from(appContext)
        manager.createNotificationChannel(channel(kind))
        val open =
            PendingIntent.getActivity(
                appContext,
                kind.notificationId,
                Intent(appContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        val notification =
            NotificationCompat
                .Builder(appContext, kind.channelId)
                .setSmallIcon(R.drawable.ic_notification_chapters)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(open)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .build()
        manager.notify(kind.notificationId, notification)
    }

    private fun channel(kind: ReminderKind): NotificationChannelCompat {
        val (name, description) =
            when (kind) {
                ReminderKind.Streak -> R.string.reminder_streak_channel to R.string.reminder_streak_channel_description
                ReminderKind.WeeklyGoal -> R.string.reminder_weekly_channel to R.string.reminder_weekly_channel_description
            }
        return NotificationChannelCompat
            .Builder(kind.channelId, NotificationManagerCompat.IMPORTANCE_DEFAULT)
            .setName(appContext.getString(name))
            .setDescription(appContext.getString(description))
            .build()
    }
}
