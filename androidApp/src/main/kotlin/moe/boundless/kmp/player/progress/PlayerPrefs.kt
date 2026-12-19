package moe.boundless.kmp.player.progress

import android.content.Context
import androidx.core.content.edit
import moe.boundless.kmp.player.logic.BufferAhead
import moe.boundless.kmp.player.logic.RememberedServer
import moe.boundless.kmp.player.logic.SubtitleChoice
import moe.boundless.kmp.player.logic.VideoCacheSize

/**
 * What the viewer set in the player and wants kept: Minimize on Back, the subtitle choice of each source, the server that last
 * played for each source, how much video the disk cache keeps, how far ahead the player loads, the cap on video quality and whether
 * episodes start on the fastest server. A few bytes each.
 */
internal class PlayerPrefs(
    context: Context,
) {
    private val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** Whether Back sends a playing video to the small window instead of ending it. On unless the viewer turned it off. */
    var minimizeOnBack: Boolean
        get() = prefs.getBoolean(MINIMIZE_ON_BACK, true)
        set(value) = prefs.edit { putBoolean(MINIMIZE_ON_BACK, value) }

    /** How much video the disk cache may keep; Off keeps nothing. */
    var videoCacheSize: VideoCacheSize
        get() = VideoCacheSize.fromStored(prefs.getString(VIDEO_CACHE, null))
        set(value) = prefs.edit { putString(VIDEO_CACHE, value.stored) }

    /** How far ahead of the playhead the player loads. */
    var bufferAhead: BufferAhead
        get() = BufferAhead.fromStored(prefs.getString(BUFFER_AHEAD, null))
        set(value) = prefs.edit { putString(BUFFER_AHEAD, value.stored) }

    /** The tallest video the viewer allows, in pixels of height, on every stream; 0 is Auto, no cap. */
    var qualityMaxHeight: Int
        get() = prefs.getInt(QUALITY_MAX_HEIGHT, 0).coerceAtLeast(0)
        set(value) = prefs.edit { if (value > 0) putInt(QUALITY_MAX_HEIGHT, value) else remove(QUALITY_MAX_HEIGHT) }

    /** Whether every episode starts on the fastest server: they are measured first, which adds a few seconds. Off until the viewer says. */
    var autoFastest: Boolean
        get() = prefs.getBoolean(AUTO_FASTEST, false)
        set(value) = prefs.edit { putBoolean(AUTO_FASTEST, value) }

    /** The subtitle the viewer chose last for episodes of [sourceId], or null when they never chose. */
    fun subtitleChoice(sourceId: String): SubtitleChoice? = SubtitleChoice.decode(prefs.getString(subtitleKey(sourceId), null))

    fun setSubtitleChoice(
        sourceId: String,
        choice: SubtitleChoice,
    ) {
        prefs.edit { putString(subtitleKey(sourceId), SubtitleChoice.encode(choice)) }
    }

    private fun subtitleKey(sourceId: String) = "subtitle|$sourceId"

    /** The server and quality of the stream that last reached play for episodes of [sourceId], or null when none has. */
    fun rememberedServer(sourceId: String): RememberedServer? = RememberedServer.decode(prefs.getString(serverKey(sourceId), null))

    fun setRememberedServer(
        sourceId: String,
        value: RememberedServer,
    ) {
        val text = RememberedServer.encode(value)
        if (prefs.getString(serverKey(sourceId), null) != text) prefs.edit { putString(serverKey(sourceId), text) }
    }

    /** The stream that last played named no server: the next episode starts in the source's own order. */
    fun forgetServer(sourceId: String) {
        prefs.edit { remove(serverKey(sourceId)) }
    }

    private fun serverKey(sourceId: String) = "server|$sourceId"

    private companion object {
        const val FILE = "player_prefs"
        const val MINIMIZE_ON_BACK = "minimizeOnBack"
        const val VIDEO_CACHE = "videoCacheSize"
        const val BUFFER_AHEAD = "bufferAhead"
        const val QUALITY_MAX_HEIGHT = "quality_max_height"
        const val AUTO_FASTEST = "auto_fastest"
    }
}
