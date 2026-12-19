package moe.boundless.kmp.downloads

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import moe.boundless.core.model.downloads.DownloadRecord
import moe.boundless.core.model.downloads.DownloadStatus
import moe.boundless.core.preferences.AppLockPreferences
import moe.boundless.data.content.ContentAccess
import moe.boundless.data.downloads.DownloadStore
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.feature.downloads.engine.DownloadEngine
import moe.boundless.feature.downloads.engine.TransferPrivacy
import moe.boundless.kmp.MainActivity
import moe.boundless.kmp.R
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import kotlin.time.Duration.Companion.seconds

private const val TAG = "DownloadService"
private const val CHANNEL_ID = "downloads"
private const val NOTIFICATION_ID = 0x0D0AD
private const val ACTION_PAUSE = "moe.boundless.kmp.downloads.PAUSE"
private val IDLE_GRACE = 8.seconds

/**
 * The foreground service that keeps the process alive while chapters download, with an ongoing notification that names the chapter
 * and shows its progress and a Pause All action. The engine does the work; the service only holds the process and draws the
 * notification, and ends itself a few seconds after the queue stops (`DownloadEngineState.busy`).
 */
internal class DownloadService :
    Service(),
    KoinComponent {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var watching: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        ensureChannel(this)
        startInForeground(notification(this, null, 0, 0))
        val engine = get<DownloadEngine>()
        if (intent?.action == ACTION_PAUSE) scope.launch { engine.pauseAll() }
        if (watching == null) watching = scope.launch { watch(engine, get<DownloadStore>()) }
        return START_NOT_STICKY
    }

    // Android 15 and later cap a data sync service at six hours a day, then call this and give the service seconds to stop. The queue
    // goes on the next time the app is in front or the retry job runs.
    override fun onTimeout(
        startId: Int,
        fgsType: Int,
    ) {
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun watch(
        engine: DownloadEngine,
        store: DownloadStore,
    ) {
        val manager = NotificationManagerCompat.from(this)
        // A chapter that starts within the grace, or a title waiting out its delay between chapters, keeps the service.
        val idle =
            scope.launch {
                engine.state
                    .map { it.busy }
                    .distinctUntilChanged()
                    .collectLatest { busy ->
                        if (!busy) {
                            delay(IDLE_GRACE)
                            if (!engine.state.value.busy) stopSelf()
                        }
                    }
            }
        val privacy = TransferPrivacy.follow(get<ContentAccess>(), get<InstalledSourceRepository>(), get<AppLockPreferences>())
        combine(engine.state, store.observeQueue(), privacy) { state, queue, hidden ->
            val head = queue.firstOrNull { it.status == DownloadStatus.Downloading }
            Snapshot(
                active = state.active.size,
                head = head,
                waiting = queue.count { it.status == DownloadStatus.Queued },
                // With App Lock on, or a series the content rules hide, the notification keeps the count and progress but names nothing.
                generic = head != null && hidden.hides(head),
            )
        }.distinctUntilChangedBy { it.shown }
            // The first post is at once; a busy download posts at most once a second, with the latest state.
            .conflate()
            .collect {
                post(manager, notification(this, it.head, it.active, it.waiting, it.generic))
                delay(POST_GAP)
            }
        idle.cancel()
    }

    /** What the notification would say: a page that moves the bar less than a percent changes nothing the reader sees. */
    internal data class Shown(
        val active: Int,
        val waiting: Int,
        val generic: Boolean,
        val title: String?,
        val label: String?,
        val percent: Int?,
    )

    internal data class Snapshot(
        val active: Int,
        val head: DownloadRecord?,
        val waiting: Int,
        val generic: Boolean = false,
    ) {
        val shown: Shown
            get() {
                val pages = head?.pageCount?.takeIf { it > 0 }
                return Shown(
                    active = active,
                    waiting = waiting,
                    generic = generic,
                    title = head?.mangaTitle?.takeIf { !generic },
                    label = head?.chapterLabel?.takeIf { !generic },
                    percent = if (head != null && pages != null) head.downloadedPageCount.coerceIn(0, pages) * PERCENT / pages else null,
                )
            }
    }

    @SuppressLint("MissingPermission")
    private fun post(
        manager: NotificationManagerCompat,
        notification: Notification,
    ) {
        if (manager.areNotificationsEnabled()) manager.notify(NOTIFICATION_ID, notification)
    }

    private fun startInForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    internal companion object {
        /** Starts the service. A start the system refuses (the app is in the background and has no exemption) is logged: downloads go on while the process lives. */
        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java))
            } catch (e: IllegalStateException) {
                Log.w(TAG, "The downloads could not start their service.", e)
            }
        }

        private fun ensureChannel(context: Context) {
            val channel =
                NotificationChannelCompat
                    .Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW)
                    .setName(context.getString(R.string.downloads_channel_name))
                    .setDescription(context.getString(R.string.downloads_channel_description))
                    .build()
            NotificationManagerCompat.from(context).createNotificationChannel(channel)
        }

        private fun notification(
            context: Context,
            head: DownloadRecord?,
            active: Int,
            waiting: Int,
            generic: Boolean = false,
        ): Notification {
            val open =
                PendingIntent.getActivity(
                    context,
                    0,
                    Intent(Intent.ACTION_VIEW, "boundless://downloads".toUri(), context, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
            val pause =
                PendingIntent.getService(
                    context,
                    1,
                    Intent(context, DownloadService::class.java).setAction(ACTION_PAUSE),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
            val builder =
                NotificationCompat
                    .Builder(context, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_stat_downloads)
                    .setContentTitle(context.getString(R.string.downloads_notification_title))
                    .setContentIntent(open)
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                    .addAction(0, context.getString(R.string.downloads_notification_pause), pause)
                    // On Android 16 an ongoing progress notification may be promoted: a chip in the status bar, and the progress on the
                    // lock screen. Older versions draw it as an ordinary progress notification.
                    .setRequestPromotedOngoing(true)
            if (waiting > 0) {
                builder.setSubText(context.getString(R.string.downloads_notification_more, waiting))
            }
            val pages = head?.pageCount?.takeIf { it > 0 }
            val style = NotificationCompat.ProgressStyle()
            if (head != null && generic) {
                builder.setContentText(context.getString(R.string.downloads_notification_generic))
            } else if (head != null) {
                builder.setContentText(context.getString(R.string.downloads_notification_chapter, head.mangaTitle, head.chapterLabel))
            } else {
                builder.setContentText(
                    context.resources.getQuantityString(
                        R.plurals.downloads_notification_waiting,
                        active.coerceAtLeast(1),
                        active.coerceAtLeast(1),
                    ),
                )
            }
            if (head != null && pages != null) {
                val done = head.downloadedPageCount.coerceIn(0, pages)
                style.addProgressSegment(NotificationCompat.ProgressStyle.Segment(pages)).setProgress(done).setProgressIndeterminate(false)
                builder.setProgress(pages, done, false)
                // The chip in the status bar has room for a few characters.
                builder.setShortCriticalText("${done * PERCENT / pages}%")
            } else {
                style.addProgressSegment(NotificationCompat.ProgressStyle.Segment(PERCENT)).setProgressIndeterminate(true)
                builder.setProgress(0, 0, true)
            }
            return builder.setStyle(style).build()
        }

        private const val PERCENT = 100
        private val POST_GAP = 1.seconds
    }
}

/** Starts [DownloadService] whenever a chapter begins moving, so the process lives as long as the queue does. */
internal object DownloadServiceController {
    fun install(
        context: Context,
        scope: CoroutineScope,
        engine: DownloadEngine,
    ) {
        val app = context.applicationContext
        scope.launch {
            engine.state
                .map { it.active.isNotEmpty() }
                .distinctUntilChanged()
                .filter { it }
                .collect { DownloadService.start(app) }
        }
    }
}
