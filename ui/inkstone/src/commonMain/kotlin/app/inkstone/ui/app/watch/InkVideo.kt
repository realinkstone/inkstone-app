package app.inkstone.ui.app.watch

import kotlinx.coroutines.flow.StateFlow
import moe.boundless.core.model.VideoStream

/** A track the viewer can pick: a subtitle file or an audio language. [id] is the platform's own handle for it. */
public data class InkVideoTrack(
    val id: String,
    val label: String,
)

/** A television or speaker on the network that the video can be sent to. */
public data class InkScreen(
    val id: String,
    val name: String,
)

/** What the platform player is doing, read about four times a second while something plays. */
public data class InkVideoState(
    val playing: Boolean = false,
    val buffering: Boolean = true,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val bufferedMs: Long = 0,
    val ended: Boolean = false,
    /** Why the stream stopped, in plain words, or null while it plays. */
    val error: String? = null,
    val speed: Float = 1f,
    val subtitles: List<InkVideoTrack> = emptyList(),
    /** The subtitle shown, or null for none. */
    val subtitle: String? = null,
    val audio: List<InkVideoTrack> = emptyList(),
    val audioTrack: String? = null,
    /** The picture sizes the stream offers (an HLS or DASH ladder), largest first. Empty when it has one size or the platform cannot pick. */
    val qualities: List<InkVideoTrack> = emptyList(),
    /** The size picked, or null for Auto, which follows the connection. */
    val quality: String? = null,
    /** Loudness from 0 to 1, where the platform lets the app set it. */
    val volume: Float = 1f,
    /** Whether the picture is playing on another screen (AirPlay or a TV), so nothing is drawn here. */
    val elsewhere: Boolean = false,
    /** The screen it plays on, when the app knows its name. */
    val elsewhereName: String? = null,
    /** This computer has no player of its own: the video plays once a TV is chosen. */
    val needsScreen: Boolean = false,
    /** Why this computer has no player of its own, in plain words, when that is known (a library to install). */
    val missingPlayer: String? = null,
) {
    /** How far along the episode is, 0 to 1, or 0 while the length is not known. */
    val fraction: Float get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
}

/**
 * The platform's video player, as the Inkstone watch screen drives it. The screen and its controls are shared; the platform only
 * decodes and draws (Media3 on Android). One instance plays one stream at a time.
 */
public interface InkVideo {
    public val state: StateFlow<InkVideoState>

    /** Plays [stream] from [startMs]: its headers go with every request, its subtitle files are offered as tracks. */
    public fun load(
        stream: VideoStream,
        startMs: Long,
        title: String,
        episode: String,
    )

    public fun play()

    public fun pause()

    public fun seekTo(positionMs: Long)

    public fun setSpeed(speed: Float)

    /** Shows the subtitle track [id], or none for null. */
    public fun chooseSubtitle(id: String?)

    public fun chooseAudio(id: String)

    /** Holds the picture at the size [id] from [InkVideoState.qualities], or back to Auto for null. */
    public fun chooseQuality(id: String?) {}

    /** Whether [setVolume] does anything here. Phones leave it to their own buttons. */
    public val hasVolume: Boolean get() = false

    public fun setVolume(volume: Float) {}

    /** Whether the platform can send the video to another screen, AirPlay on Apple devices. */
    public val canSendElsewhere: Boolean get() = false

    /** Opens the platform's list of screens and speakers to play on. */
    public fun pickScreen() {}

    /** TVs found on the network, or null where the app has no list of its own (then [pickScreen] opens the system's). */
    public val screens: StateFlow<List<InkScreen>>? get() = null

    /** Looks for TVs on the network again; [screens] fills in as they answer. */
    public fun findScreens() {}

    /** Plays on [screen] from where it is now, or back here for null. */
    public fun sendTo(screen: InkScreen?) {}

    /** Whether the system's own picker (AirPlay) is offered beside the TVs in [screens]. */
    public val hasSystemPicker: Boolean get() = false

    /** Stops and lets the stream go; the player itself stays for the next episode. */
    public fun stop()
}

/** How a picture height reads in the quality list: 2160 is 4K, the rest the usual 1080p and 720p. */
public fun qualityLabel(height: Int): String =
    when {
        height >= 4320 -> "8K"
        height >= 2160 -> "4K"
        height >= 1440 -> "1440p"
        else -> "${height}p"
    }
