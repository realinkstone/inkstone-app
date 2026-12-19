package moe.boundless.core.model

/** A stretch of an episode to skip, in seconds from its start. A source sends milliseconds; the client converts. */
public data class SkipSpan(
    val start: Double,
    val end: Double,
)

/** A subtitle file a stream comes with. [url] is WebVTT or SRT. */
public data class VideoSubtitle(
    val url: String,
    val label: String,
    val language: String,
    /** What the file is, as the source says: `vtt`, `srt`, `ass` or `ssa`. Null: the address decides. */
    val format: String? = null,
    /**
     * How far the source says the file is off the video, in whole milliseconds. Positive shows every cue later, negative earlier; 0 shows the
     * file as it is. A value past [MAX_OFFSET_MILLIS] either way is not taken (the parser leaves it at 0).
     */
    val offsetMillis: Int = 0,
) {
    public companion object {
        /** The most a subtitle may be moved, as the sites' own players clamp a viewer's delay at ten minutes. */
        public const val MAX_OFFSET_MILLIS: Int = 600_000
    }
}

/** A separate audio track a stream comes with (dub, commentary), when the video file has no audio of that language. */
public data class VideoAudio(
    val url: String,
    val label: String,
    val language: String,
)

/**
 * One way to watch an episode, as a video source's `getVideos` lists it. [label] names the quality, language and server the
 * source describes. [headers] are the request headers the stream needs (a referer, most often).
 */
public data class VideoStream(
    val url: String,
    val label: String,
    val headers: Map<String, String> = emptyMap(),
    val subtitles: List<VideoSubtitle> = emptyList(),
    val intro: SkipSpan? = null,
    val outro: SkipSpan? = null,
    /** Separate audio tracks to play with the video. Empty when the stream carries its own. */
    val audio: List<VideoAudio> = emptyList(),
    /**
     * What the stream is, as the source says: `hls`, `mp4`, `dash`, `mkv` or `auto`. Null is `auto`: the address and content type decide.
     * `embed` marks a pending stream: [url] is a player page the app has no resolver for, to be opened with `SourceClient.openEmbed`
     * when the viewer chooses it. It is never played as it is. `embed-viewer` is a pending stream too, for a page that gives its
     * stream only after the viewer has done something on it the app may not do for them (a picture check): it is opened in front
     * of the viewer, and only when they ask for it.
     */
    val type: String? = null,
    /** The server or player the source got this stream from (`Dailymotion`, `Rumble`), as it names it. Null when it does not say. */
    val server: String? = null,
    /**
     * The 16 byte AES-128 key of the stream as 32 hex characters, for a stream whose key address returns the key wrapped or behind a
     * script. The player answers every `EXT-X-KEY` (AES-128) request of the stream with these bytes and never fetches the key address.
     * Null: the playlist's own key address is used. Ignored when the playlist names no key.
     */
    val hlsKey: String? = null,
) {
    /** True for a pending stream: [url] is a player page that must be opened first, not a media address. */
    public val isPendingEmbed: Boolean get() = type == EMBED_TYPE || type == VIEWER_EMBED_TYPE

    /** True for a pending stream whose page the viewer has to see and act on: it is never opened unseen, nor without being asked. */
    public val needsViewer: Boolean get() = type == VIEWER_EMBED_TYPE

    public companion object {
        /** The [type] of a pending stream. */
        public const val EMBED_TYPE: String = "embed"

        /** The [type] of a pending stream that only the viewer can open, on the page itself. */
        public const val VIEWER_EMBED_TYPE: String = "embed-viewer"
    }
}
