package moe.boundless.data.sources.embed

import moe.boundless.core.model.SkipSpan
import moe.boundless.core.model.VideoSubtitle
import moe.boundless.core.model.parseWebUrl

/**
 * A `getVideos` entry of `type: 'embed'`: the address of a player page for the app to open itself. [headers] go on the
 * request for that page (a `Referer`), not on the stream it leads to. [label] is the entry's `quality`.
 */
internal data class EmbedEntry(
    val url: String,
    val label: String,
    val headers: Map<String, String> = emptyMap(),
    val subtitles: List<VideoSubtitle> = emptyList(),
    val intro: SkipSpan? = null,
    val outro: SkipSpan? = null,
    /** The entry's `server`, kept on every stream it resolves to. */
    val server: String? = null,
) {
    /** Lower case host of [url], or null when it is not an http or https address. */
    val host: String? get() = parseWebUrl(url)?.host
}
