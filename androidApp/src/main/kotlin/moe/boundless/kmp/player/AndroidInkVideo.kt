package moe.boundless.kmp.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import app.inkstone.ui.app.watch.InkVideo
import app.inkstone.ui.app.watch.InkVideoState
import app.inkstone.ui.app.watch.InkVideoTrack
import app.inkstone.ui.app.watch.qualityLabel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import moe.boundless.core.model.VideoStream
import moe.boundless.kmp.player.engine.PlayerHub
import moe.boundless.kmp.player.logic.StreamMime
import moe.boundless.kmp.player.model.AudioSource
import moe.boundless.kmp.player.model.PlaybackItem
import moe.boundless.kmp.player.model.SubtitleSource

/** The watch screen's player on Android: the Media3 hub, read a few times a second while the screen is open. */
@OptIn(UnstableApi::class)
internal class AndroidInkVideo(
    private val hub: PlayerHub,
    private val scope: CoroutineScope,
) : InkVideo {
    private val player: Player get() = hub.player
    private val mutable = MutableStateFlow(InkVideoState())
    override val state: StateFlow<InkVideoState> = mutable.asStateFlow()

    private var ticker: Job? = null

    // The size the viewer holds the picture at, as "q:<short side>", or null for Auto. It carries over to the next episode.
    private var wanted: String? = null

    private val listener =
        object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                mutable.update { it.copy(error = describe(error), playing = false, buffering = false) }
            }

            override fun onTracksChanged(tracks: Tracks) {
                mutable.update { it.copy(subtitles = tracksOf(tracks, C.TRACK_TYPE_TEXT), subtitle = chosen(tracks, C.TRACK_TYPE_TEXT)) }
                mutable.update { it.copy(audio = tracksOf(tracks, C.TRACK_TYPE_AUDIO), audioTrack = chosen(tracks, C.TRACK_TYPE_AUDIO)) }
                val sizes = rungs(tracks)
                mutable.update { it.copy(qualities = if (sizes.size < 2) emptyList() else sizes.map { r -> r.track }) }
                // A new episode's tracks: hold it at the size chosen before, once.
                val held =
                    player.trackSelectionParameters.overrides.keys
                        .any { it.type == C.TRACK_TYPE_VIDEO }
                if (wanted != null && !held) applyQuality(sizes)
            }

            override fun onEvents(
                player: Player,
                events: Player.Events,
            ) = read()
        }

    init {
        player.addListener(listener)
    }

    override fun load(
        stream: VideoStream,
        startMs: Long,
        title: String,
        episode: String,
    ) {
        mutable.value = InkVideoState(speed = mutable.value.speed)
        // The last episode's size override points at its own tracks; the new one gets its own when its tracks are known.
        player.trackSelectionParameters =
            player.trackSelectionParameters
                .buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                .build()
        hub.load(item(stream, title, episode), saved = null, startMs = startMs, playWhenReady = true)
        player.setPlaybackParameters(PlaybackParameters(mutable.value.speed))
        hub.startService()
        startTicker()
    }

    override fun play() {
        player.play()
    }

    override fun pause() {
        player.pause()
    }

    override fun seekTo(positionMs: Long) {
        player.seekTo(positionMs.coerceAtLeast(0))
        read()
    }

    override fun setSpeed(speed: Float) {
        player.setPlaybackParameters(PlaybackParameters(speed))
        mutable.update { it.copy(speed = speed) }
    }

    override fun chooseSubtitle(id: String?) {
        val builder = player.trackSelectionParameters.buildUpon()
        if (id == null) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        } else {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            override(C.TRACK_TYPE_TEXT, id)?.let(builder::setOverrideForType)
        }
        player.trackSelectionParameters = builder.build()
    }

    override fun chooseAudio(id: String) {
        val chosen = override(C.TRACK_TYPE_AUDIO, id) ?: return
        player.trackSelectionParameters =
            player.trackSelectionParameters
                .buildUpon()
                .setOverrideForType(chosen)
                .build()
    }

    override fun chooseQuality(id: String?) {
        wanted = id
        applyQuality(rungs(player.currentTracks))
    }

    // Auto lets the player follow the connection; a size pins the best track of that size.
    private fun applyQuality(sizes: List<Rung>) {
        val pick = sizes.firstOrNull { it.track.id == wanted }
        val builder = player.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_VIDEO)
        if (pick != null) {
            player.currentTracks.groups
                .getOrNull(pick.group)
                ?.let { builder.setOverrideForType(TrackSelectionOverride(it.mediaTrackGroup, pick.index)) }
        }
        player.trackSelectionParameters = builder.build()
        mutable.update { it.copy(quality = pick?.track?.id) }
    }

    private class Rung(
        val group: Int,
        val index: Int,
        val bitrate: Int,
        val track: InkVideoTrack,
    )

    // One rung per picture size, named by its short side, the best bitrate of each, largest first.
    private fun rungs(tracks: Tracks): List<Rung> =
        tracks.groups
            .withIndex()
            .filter { it.value.type == C.TRACK_TYPE_VIDEO }
            .flatMap { (g, group) ->
                (0 until group.length).filter { group.isTrackSupported(it) }.mapNotNull { t ->
                    val f = group.getTrackFormat(t)
                    val tier = minOf(f.width, f.height).takeIf { f.width > 0 && f.height > 0 } ?: return@mapNotNull null
                    Rung(g, t, f.bitrate, InkVideoTrack("q:$tier", qualityLabel(tier)))
                }
            }.groupBy { it.track.id }
            .map { (_, same) -> same.maxBy { it.bitrate } }
            .sortedByDescending {
                it.track.id
                    .removePrefix("q:")
                    .toInt()
            }

    override fun stop() {
        ticker?.cancel()
        hub.stop()
        hub.stopService()
        player.removeListener(listener)
    }

    private fun startTicker() {
        if (ticker?.isActive == true) return
        ticker =
            scope.launch {
                while (isActive) {
                    read()
                    delay(TICK_MS)
                }
            }
    }

    private fun read() {
        val p = player
        val duration = p.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0L
        mutable.update {
            it.copy(
                playing = p.isPlaying,
                buffering = p.playbackState == Player.STATE_BUFFERING || (p.playbackState == Player.STATE_IDLE && it.error == null),
                positionMs = p.currentPosition.coerceAtLeast(0),
                durationMs = duration,
                bufferedMs = p.bufferedPosition.coerceAtLeast(0),
                ended = p.playbackState == Player.STATE_ENDED,
            )
        }
    }

    // A track id is "group:track", the place of the format in the player's current tracks.
    private fun tracksOf(
        tracks: Tracks,
        type: Int,
    ): List<InkVideoTrack> =
        tracks.groups.withIndex().filter { it.value.type == type }.flatMap { (g, group) ->
            (0 until group.length).filter { group.isTrackSupported(it) }.map { t ->
                val format = group.getTrackFormat(t)
                val label = format.label ?: format.language?.let(::languageName) ?: "Track ${t + 1}"
                InkVideoTrack("$g:$t", label)
            }
        }

    private fun chosen(
        tracks: Tracks,
        type: Int,
    ): String? {
        if (type == C.TRACK_TYPE_TEXT && player.trackSelectionParameters.disabledTrackTypes.contains(type)) return null
        tracks.groups.forEachIndexed { g, group ->
            if (group.type != type) return@forEachIndexed
            for (t in 0 until group.length) if (group.isTrackSelected(t)) return "$g:$t"
        }
        return null
    }

    private fun override(
        type: Int,
        id: String,
    ): TrackSelectionOverride? {
        val (g, t) = id.split(':').mapNotNull { it.toIntOrNull() }.takeIf { it.size == 2 } ?: return null
        val group =
            player.currentTracks.groups
                .getOrNull(g)
                ?.takeIf { it.type == type } ?: return null
        return TrackSelectionOverride(group.mediaTrackGroup, t)
    }

    private companion object {
        const val TICK_MS = 250L

        fun item(
            stream: VideoStream,
            title: String,
            episode: String,
        ) = PlaybackItem(
            id = stream.url,
            url = stream.url,
            title = title,
            headers = stream.headers,
            subtitles =
                stream.subtitles.map {
                    SubtitleSource(it.label, it.language, it.url, headers = stream.headers, offsetMs = it.offsetMillis)
                },
            audioFiles = stream.audio.map { AudioSource(it.label, it.language, it.url) },
            mimeType = StreamMime.fromType(stream.type),
            episodeTitle = episode.ifBlank { null },
            hlsKey = stream.hlsKey,
        )

        fun languageName(code: String): String =
            java.util.Locale
                .forLanguageTag(code)
                .displayLanguage
                .ifBlank { code }

        // What the viewer reads when a stream stops: short, and about what they can do.
        fun describe(error: PlaybackException): String =
            when (error.errorCode) {
                PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> "the server refused the video."

                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
                -> "the connection dropped."

                PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
                PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
                -> "the video file was damaged."

                PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
                -> "this phone cannot play its format."

                else -> "it stopped (${error.errorCodeName})."
            }
    }
}
