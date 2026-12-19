package moe.boundless.kmp.player.engine

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import moe.boundless.kmp.player.model.PlaybackItem
import moe.boundless.kmp.player.progress.PlayerPrefs

/**
 * The one player of the process. ExoPlayer plays on this device; the Cast player wraps it and moves playback to a receiver when a
 * Cast session starts and back when it ends; [player] wraps both with the episode buttons. The media session of the playback
 * service holds [player], so the notification and the lock screen control the same playback the screen shows. One player is kept for
 * the life of the process: idle, it holds no decoder.
 */
@OptIn(UnstableApi::class)
internal class PlayerHub(
    private val context: Context,
    private val videoCache: VideoCache,
    private val prefs: PlayerPrefs,
) {
    private val http =
        DefaultHttpDataSource
            .Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(TIMEOUT_MS)
            .setReadTimeoutMs(TIMEOUT_MS)
            .setUserAgent(BrowserAgent.DEFAULT)

    // The headers of the stream being played; the Cookie is kept to the stream's own host (see StreamHeaders).
    private val streamHeaders = StreamHeaders()

    /** The ExoPlayer that decodes and draws on this device. The video surface attaches to this one. */
    val local: ExoPlayer by lazy { buildLocal() }

    /** The player every control talks to: Cast aware, with the episode buttons. */
    val player: EpisodePlayer by lazy { EpisodePlayer(local) }

    private fun buildLocal(): ExoPlayer {
        // A stream whose address has a query its playlists leave out is asked for with it once a host refuses the address without.
        val network = QueryCarryDataSource.Factory(DefaultDataSource.Factory(context, http), streamHeaders)
        val upstream =
            ResolvingDataSource.Factory(network) { spec ->
                val extra = streamHeaders.forRequest(spec.uri.toString())
                if (extra.isEmpty()) spec else spec.withAdditionalHeaders(extra)
            }
        // The disk cache, then the network with the stream's headers. Playlists and keys skip the disk cache (see SubtitleSafeSources).
        val data = videoCache.wrap(upstream)
        val uncached = upstream
        val sources = SubtitleSafeSources(DefaultMediaSourceFactory(data), data, uncached)
        // The viewer's height is on the player as a cap before anything plays; the rendition is forced once the tracks are known.
        return ExoPlayer
            .Builder(context, SubtitleRenderers(context))
            .setMediaSourceFactory(sources)
            .setLoadControl(loadControl())
            .setAudioAttributes(
                AudioAttributes
                    .Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                true,
            ).setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setSeekBackIncrementMs(SEEK_MS)
            .setSeekForwardIncrementMs(SEEK_MS)
            .build()
            .also { VideoQuality.apply(it, prefs.qualityMaxHeight, maxBitrate = 0) }
    }

    // How far ahead of the playhead the player loads, as the viewer set it; read when the player is built.
    private fun loadControl(): DefaultLoadControl {
        val plan = prefs.bufferAhead.plan
        return DefaultLoadControl
            .Builder()
            .setBufferDurationsMs(plan.minMs, plan.maxMs, plan.forPlaybackMs, plan.forPlaybackAfterRebufferMs)
            .build()
    }

    /**
     * Starts [item] at [startMs]. [saved] is the saved copy to play from the download cache, if there is one. The stream's headers
     * go to every request of the local player, except the Cookie, which only the stream's own host and its subdomains get; a Cast
     * receiver cannot send them, which the caller tells the viewer.
     */
    fun load(
        item: PlaybackItem,
        saved: MediaItem?,
        startMs: Long,
        playWhenReady: Boolean,
        mimeOverride: String? = null,
    ) {
        applyHeaders(item.url, item.headers)
        player.setMediaItem(MediaItems.build(item, saved, mimeOverride), startMs)
        player.prepare()
        player.playWhenReady = playWhenReady
    }

    /** Stops playback and empties the player, keeping the player itself. */
    fun stop() {
        player.hooks = null
        player.stop()
        player.clearMediaItems()
    }

    /** Starts the playback service, which gives the session its notification. Safe to call again. */
    fun startService() {
        try {
            context.startService(Intent(context, PlaybackService::class.java))
        } catch (failure: Exception) {
            Log.w(TAG, "The playback service could not start.", failure)
        }
    }

    fun stopService() {
        context.stopService(Intent(context, PlaybackService::class.java))
    }

    private fun applyHeaders(
        streamUrl: String,
        headers: Map<String, String>,
    ) {
        http.setUserAgent(BrowserAgent.of(headers))
        streamHeaders.set(streamUrl, headers)
    }

    companion object {
        private const val TAG = "PlayerHub"
        private const val TIMEOUT_MS = 20_000
        private const val SEEK_MS = 10_000L
    }
}
