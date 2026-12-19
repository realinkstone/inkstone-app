package moe.boundless.kmp.player.engine

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import moe.boundless.kmp.MainActivity
import org.koin.android.ext.android.inject

/**
 * Holds the media session for the player: the notification with the transport buttons, the lock screen controls, the headset
 * buttons, and the foreground service that lets the sound go on when the app is left. The player itself belongs to [PlayerHub];
 * this service only gives it a session.
 */
@OptIn(UnstableApi::class)
internal class PlaybackService : MediaSessionService() {
    private val hub: PlayerHub by inject()
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val open =
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        val created =
            MediaSession
                .Builder(this, hub.player)
                .setId(SESSION_ID)
                .setSessionActivity(open)
                .build()
        session = created
        addSession(created)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    // The app swiped away from Recents while paused ends the service; one that is playing keeps going.
    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!hub.player.playWhenReady) stopSelf()
    }

    override fun onDestroy() {
        session?.release()
        session = null
        super.onDestroy()
    }

    private companion object {
        const val SESSION_ID = "boundless-player"
    }
}
