package moe.boundless.kmp.tts

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.media.app.NotificationCompat.MediaStyle
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.data.tts.ListenStatus
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.listen.ListenUi
import moe.boundless.kmp.MainActivity
import moe.boundless.kmp.R

/**
 * What the lock screen and the notification shade show while Read Aloud runs: the chapter, how far the voice is, and play or pause,
 * the previous and next paragraph and stop. The reader screen tells this where the voice is ([update]) and what to do with a button
 * ([controls]); the service keeps the process alive with the screen off and owns the media session.
 */
internal object ReadAloudMedia {
    /** The facts the notification draws. */
    data class Snapshot(
        val status: ListenStatus,
        val index: Int,
        val count: Int,
        val chapter: String,
        val series: String,
        val cover: moe.boundless.core.images.ImageRef? = null,
    )

    /** Where the buttons go: the reader screen's event sink, or null when there is no reader. */
    @Volatile
    var controls: ((ReaderEvent) -> Unit)? = null

    @Volatile
    internal var snapshot: Snapshot? = null
        private set

    @Volatile
    internal var changed: (() -> Unit)? = null

    /** Shows the player for [listen], or removes it when nothing is being read. */
    fun update(
        context: Context,
        listen: ListenUi,
        chapter: String,
        series: String,
        cover: moe.boundless.core.images.ImageRef? = null,
    ) {
        val live = listen.available && listen.status in LIVE
        val next = if (live) Snapshot(listen.status, listen.index, listen.count, chapter, series, cover) else null
        val before = snapshot
        snapshot = next
        when {
            next == null && before != null -> {
                context.stopService(Intent(context, ReadAloudPlaybackService::class.java))
            }

            next != null && before == null -> {
                ContextCompat.startForegroundService(context, Intent(context, ReadAloudPlaybackService::class.java))
            }

            next != null -> {
                changed?.invoke()
            }
        }
    }

    private val LIVE = setOf(ListenStatus.Buffering, ListenStatus.Playing, ListenStatus.Paused)

    const val ACTION_TOGGLE = "moe.boundless.kmp.readaloud.TOGGLE"
    const val ACTION_STOP = "moe.boundless.kmp.readaloud.STOP"
    const val ACTION_NEXT = "moe.boundless.kmp.readaloud.NEXT"
    const val ACTION_PREVIOUS = "moe.boundless.kmp.readaloud.PREVIOUS"
}

/** The foreground service of Read Aloud: a media session and an ongoing media notification, and audio focus while the voice speaks. */
internal class ReadAloudPlaybackService : Service() {
    private lateinit var session: MediaSessionCompat
    private val audio by lazy { getSystemService(AUDIO_SERVICE) as AudioManager }
    private var focus: AudioFocusRequest? = null
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
    private var art: android.graphics.Bitmap? = null
    private var artFor: moe.boundless.core.images.ImageRef? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.read_aloud_channel), NotificationManager.IMPORTANCE_LOW),
        )
        session =
            MediaSessionCompat(this, "ReadAloud").apply {
                setCallback(
                    object : MediaSessionCompat.Callback() {
                        override fun onPlay() = send(ReaderEvent.ToggleReadAloud)

                        override fun onPause() = send(ReaderEvent.ToggleReadAloud)

                        override fun onStop() = send(ReaderEvent.StopReadAloud)

                        override fun onSkipToNext() = send(ReaderEvent.SkipReadAloud(1, paragraph = true))

                        override fun onSkipToPrevious() = send(ReaderEvent.SkipReadAloud(-1, paragraph = true))
                    },
                )
                isActive = true
            }
        ReadAloudMedia.changed = { refresh() }
        refresh(first = true)
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        when (intent?.action) {
            ReadAloudMedia.ACTION_TOGGLE -> send(ReaderEvent.ToggleReadAloud)
            ReadAloudMedia.ACTION_STOP -> send(ReaderEvent.StopReadAloud)
            ReadAloudMedia.ACTION_NEXT -> send(ReaderEvent.SkipReadAloud(1, paragraph = true))
            ReadAloudMedia.ACTION_PREVIOUS -> send(ReaderEvent.SkipReadAloud(-1, paragraph = true))
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        ReadAloudMedia.changed = null
        abandonFocus()
        session.isActive = false
        session.release()
        super.onDestroy()
    }

    private fun send(event: ReaderEvent) {
        ReadAloudMedia.controls?.invoke(event)
    }

    private fun refresh(first: Boolean = false) {
        val shot = ReadAloudMedia.snapshot
        if (shot == null) {
            if (first) {
                // Started for the foreground, the service goes there once even when the voice stopped before it was made: stopping
                // without it ends the app on Android 12 and later (ForegroundServiceDidNotStartInTimeException).
                startInForeground(notificationOf(ReadAloudMedia.Snapshot(ListenStatus.Paused, 0, 0, "", ""), playing = false))
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            return
        }
        val playing = shot.status == ListenStatus.Playing || shot.status == ListenStatus.Buffering
        loadArt(shot.cover)
        session.setMetadata(
            MediaMetadataCompat
                .Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, shot.chapter)
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, shot.series)
                .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, getString(R.string.read_aloud_channel))
                .putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, art)
                .build(),
        )
        session.setPlaybackState(
            PlaybackStateCompat
                .Builder()
                .setActions(
                    PlaybackStateCompat.ACTION_PLAY or PlaybackStateCompat.ACTION_PAUSE or PlaybackStateCompat.ACTION_PLAY_PAUSE or
                        PlaybackStateCompat.ACTION_STOP or PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
                        PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS,
                ).setState(
                    when (shot.status) {
                        ListenStatus.Playing -> PlaybackStateCompat.STATE_PLAYING
                        ListenStatus.Buffering -> PlaybackStateCompat.STATE_BUFFERING
                        else -> PlaybackStateCompat.STATE_PAUSED
                    },
                    PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN,
                    if (playing) 1f else 0f,
                ).build(),
        )
        val notification = notificationOf(shot, playing)
        if (first) {
            startInForeground(notification)
        } else {
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(ID, notification)
        }
        if (playing) requestFocus() else abandonFocus()
    }

    private fun startInForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(ID, notification)
        }
    }

    // The cover of the title, fetched once for the notification and the lock screen, and shown when it arrives.
    private fun loadArt(cover: moe.boundless.core.images.ImageRef?) {
        if (cover == artFor) return
        artFor = cover
        art = null
        if (cover == null) return
        scope.launch {
            val request =
                coil3.request.ImageRequest
                    .Builder(applicationContext)
                    .data(cover)
                    .size(512)
                    .allowHardware(false)
                    .build()
            val image = (coil3.SingletonImageLoader.get(applicationContext).execute(request) as? coil3.request.SuccessResult)?.image
            val bitmap = image?.let { runCatching { it.toBitmap() }.getOrNull() } ?: return@launch
            if (artFor == cover) {
                art = bitmap
                withContext(kotlinx.coroutines.Dispatchers.Main) { refresh() }
            }
        }
    }

    private fun notificationOf(
        shot: ReadAloudMedia.Snapshot,
        playing: Boolean,
    ): Notification {
        fun action(
            icon: Int,
            label: Int,
            name: String,
        ) = NotificationCompat.Action(icon, getString(label), pending(name))
        val open =
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        return NotificationCompat
            .Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_read_aloud)
            .setContentTitle(shot.chapter)
            .setContentText(shot.series)
            .setLargeIcon(art)
            .setSubText(if (shot.count > 0) "${shot.index + 1} / ${shot.count}" else null)
            .setContentIntent(open)
            .setOngoing(playing)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .addAction(action(android.R.drawable.ic_media_previous, R.string.read_aloud_previous, ReadAloudMedia.ACTION_PREVIOUS))
            .addAction(
                if (playing) {
                    action(android.R.drawable.ic_media_pause, R.string.read_aloud_pause, ReadAloudMedia.ACTION_TOGGLE)
                } else {
                    action(android.R.drawable.ic_media_play, R.string.read_aloud_play, ReadAloudMedia.ACTION_TOGGLE)
                },
            ).addAction(action(android.R.drawable.ic_media_next, R.string.read_aloud_next, ReadAloudMedia.ACTION_NEXT))
            .addAction(action(android.R.drawable.ic_menu_close_clear_cancel, R.string.read_aloud_stop, ReadAloudMedia.ACTION_STOP))
            .setStyle(MediaStyle().setMediaSession(session.sessionToken).setShowActionsInCompactView(0, 1, 2))
            .build()
    }

    private fun pending(action: String): PendingIntent =
        PendingIntent.getService(
            this,
            action.hashCode(),
            Intent(this, ReadAloudPlaybackService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    // Other apps' sound lowers while the voice speaks, and a call or another player that takes the focus pauses reading.
    private fun requestFocus() {
        if (focus != null) return
        val request =
            AudioFocusRequest
                .Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(
                    AudioAttributes
                        .Builder()
                        .setUsage(
                            AudioAttributes.USAGE_MEDIA,
                        ).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                ).setOnAudioFocusChangeListener { change ->
                    if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                        if (ReadAloudMedia.snapshot?.status == ListenStatus.Playing) send(ReaderEvent.ToggleReadAloud)
                    }
                }.build()
        focus = request
        audio.requestAudioFocus(request)
    }

    private fun abandonFocus() {
        focus?.let { audio.abandonAudioFocusRequest(it) }
        focus = null
    }

    private companion object {
        const val CHANNEL = "read_aloud"
        const val ID = 4207
    }
}
