package moe.boundless.kmp.player.logic

import androidx.annotation.OptIn
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi

/** The media type of a stream or a file, from its address, for the player and for Cast, which needs one. */
@OptIn(UnstableApi::class)
internal object StreamMime {
    private val MPD_IN_ADDRESS = Regex("""\.mpd(?![a-z0-9])""")

    /**
     * The type an address says, or null when it says nothing: an `.m3u8` anywhere in it, a file extension in the path (`.mpd` is DASH),
     * a `.mpd` elsewhere in it, then the shapes of an HLS endpoint with no extension, see [looksLikeHls]. A type the source declares
     * is read before this, by [fromType].
     */
    fun of(address: String): String? {
        val lower = address.lowercase()
        val path = lower.substringBefore('#').substringBefore('?')
        return when {
            lower.contains(".m3u8") -> MimeTypes.APPLICATION_M3U8
            path.endsWith(".mpd") -> MimeTypes.APPLICATION_MPD
            path.endsWith(".mp4") || path.endsWith(".m4v") || path.endsWith(".mov") -> MimeTypes.VIDEO_MP4
            path.endsWith(".webm") -> MimeTypes.VIDEO_WEBM
            path.endsWith(".mkv") -> MimeTypes.VIDEO_MATROSKA
            MPD_IN_ADDRESS.containsMatchIn(lower) -> MimeTypes.APPLICATION_MPD
            looksLikeHls(lower) -> MimeTypes.APPLICATION_M3U8
            else -> null
        }
    }

    // An http address with no known extension whose path has "m3u8" or a "hls" folder, or whose query has a "m3u8" or "hls" key.
    private fun looksLikeHls(lower: String): Boolean {
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
        val afterHost = lower.substringBefore('#').substringAfter("://").substringAfter('/', "")
        val path = afterHost.substringBefore('?')
        val keys = afterHost.substringAfter('?', "").split('&').map { it.substringBefore('=') }
        return "m3u8" in path || "hls" in path.split('/') || "m3u8" in keys || "hls" in keys
    }

    /** The type a source names for its stream (`hls`, `mp4`, `dash`, `mkv`), or null for `auto` and anything else: the address decides then. */
    fun fromType(type: String?): String? =
        when (type?.trim()?.lowercase()) {
            "hls" -> MimeTypes.APPLICATION_M3U8
            "mp4" -> MimeTypes.VIDEO_MP4
            "dash" -> MimeTypes.APPLICATION_MPD
            "mkv" -> MimeTypes.VIDEO_MATROSKA
            else -> null
        }

    /** Whether the type is an HLS playlist. */
    fun isHls(mime: String?): Boolean = mime == MimeTypes.APPLICATION_M3U8

    /** Whether the type is a DASH manifest. */
    fun isDash(mime: String?): Boolean = mime == MimeTypes.APPLICATION_MPD

    /** The type of a file the viewer picked: its own type when it is a video type, else what its name says, else MP4. */
    fun ofFile(
        reported: String?,
        name: String?,
    ): String = reported?.takeIf { it.startsWith("video/") } ?: name?.let { of(it) } ?: MimeTypes.VIDEO_MP4

    /** What a source's stream falls back to for Cast and for ExoPlayer when its address says nothing. */
    const val FALLBACK: String = MimeTypes.VIDEO_MP4
}
