package moe.boundless.kmp.push

import android.Manifest
import android.annotation.SuppressLint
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
import moe.boundless.core.model.push.PushChannel
import moe.boundless.core.model.push.PushMessage
import moe.boundless.kmp.MainActivity
import moe.boundless.kmp.R

/** Shows a pushed message while the app is open or when the message carries data only, and opens its link on a tap. */
internal object PushNotifier {
    fun ensureChannel(context: Context) {
        val channel =
            NotificationChannelCompat
                .Builder(PushChannel.ID, NotificationManagerCompat.IMPORTANCE_HIGH)
                .setName(PushChannel.NAME)
                .setDescription(PushChannel.DESCRIPTION)
                .build()
        NotificationManagerCompat.from(context).createNotificationChannel(channel)
    }

    @SuppressLint("MissingPermission")
    fun show(
        context: Context,
        id: Int,
        message: PushMessage,
    ) {
        if (message.title == null && message.body == null) return
        val granted =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        val manager = NotificationManagerCompat.from(context)
        if (!granted || !manager.areNotificationsEnabled()) return
        ensureChannel(context)
        val open =
            Intent(context, MainActivity::class.java)
                .setAction(Intent.ACTION_VIEW)
                .setData(message.link?.toUri())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val tap = PendingIntent.getActivity(context, id, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification =
            NotificationCompat
                .Builder(context, PushChannel.ID)
                .setSmallIcon(R.drawable.ic_notification_chapters)
                .setContentTitle(message.title)
                .setContentText(message.body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(message.body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(tap)
                .build()
        manager.notify(id, notification)
    }
}
