package moe.boundless.data.sources.embed

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.VideoStream
import moe.boundless.core.model.VideoSubtitle

/**
 * Opens one family of embed player pages. [resolve] never throws for a page that is odd: a page it cannot read is a failure
 * with a sentence that says why, and a page with no stream is the same. The pure reading of a page or reply lives in the
 * resolver's companion, so it is tested on fixture text.
 */
internal interface EmbedResolver {
    /** What the log and the failure card call this player, for example `Dailymotion`. */
    val name: String

    /** Lower case domains this resolver opens. A name also covers its subdomains. */
    val hosts: List<String>

    fun matches(host: String): Boolean = hosts.any { host == it || host.endsWith(".$it") }

    /** The streams [entry] leads to, best first, with the labels and subtitles of the entry not yet applied. */
    suspend fun resolve(
        entry: EmbedEntry,
        http: EmbedHttp,
    ): Outcome<List<VideoStream>>
}

/** One stream a page or reply held, before the entry's label, subtitles and skip spans are applied. */
internal data class Found(
    val url: String,
    /** `hls` or `mp4`. */
    val type: String,
    val headers: Map<String, String> = emptyMap(),
    /** Added after the entry's label, for example `720p`. */
    val quality: String? = null,
    val subtitles: List<VideoSubtitle> = emptyList(),
)

/**
 * What a resolver answers for a page that gives its stream only after the viewer has done something on it that the app may not do
 * for them: the page itself, as a pending stream of the viewer's kind. It is offered after every other stream, opened in front of
 * the viewer when they ask, and on a device that cannot show it the entry is skipped with a sentence instead.
 */
internal fun viewerPage(entry: EmbedEntry): VideoStream =
    VideoStream(
        url = entry.url,
        label = entry.label,
        headers = entry.headers,
        subtitles = entry.subtitles,
        intro = entry.intro,
        outro = entry.outro,
        type = VideoStream.VIEWER_EMBED_TYPE,
        server = entry.server,
    )

internal fun Found.toStream(entry: EmbedEntry): VideoStream =
    VideoStream(
        url = url,
        label = listOfNotNull(entry.label, quality).joinToString(" "),
        headers = headers,
        subtitles = subtitles,
        type = type,
    )

private val SUBTITLE_EXTENSIONS = setOf("vtt", "srt", "ass", "ssa")

/** The subtitle format the address's extension names, or null (the player then reads the content). */
internal fun subtitleFormat(url: String): String? {
    val extension =
        url
            .substringBefore('?')
            .substringBefore('#')
            .substringAfterLast('.', "")
            .lowercase()
    return extension.takeIf { it in SUBTITLE_EXTENSIONS }
}
