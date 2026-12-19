package moe.boundless.data.sources.embed

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.VideoStream
import moe.boundless.core.model.VideoSubtitle

/**
 * Vidmoly embed pages (`/embed-<id>.html`). The page is a plain JW Player setup, not packed: `sources:[{file:'<master>'}]` holds
 * the HLS master on `*.vmget.online`, which answers with no headers. The address is good for about 12 hours and is tied to the
 * address that asked for it, so it is resolved when the viewer plays, never kept. Caption tracks (`kind: 'captions'`) become
 * subtitles; the thumbnails track is ignored.
 */
internal class VidmolyResolver : EmbedResolver {
    override val name: String = "Vidmoly"
    override val hosts: List<String> = HOSTS

    override suspend fun resolve(
        entry: EmbedEntry,
        http: EmbedHttp,
    ): Outcome<List<VideoStream>> {
        val page =
            when (val reply = http.text(entry.url, "Vidmoly", entry.headers)) {
                is Outcome.Failure -> return reply
                is Outcome.Success -> reply.value
            }
        return when (val found = parse(page)) {
            is Outcome.Failure -> found
            is Outcome.Success -> Outcome.Success(found.value.map { it.toStream(entry) })
        }
    }

    companion object {
        /** vidmoly.net answers a 301 to vidmoly.org. The other mirrors seen (.to a stub, .me 404) are not opened. */
        val HOSTS: List<String> = listOf("vidmoly.org", "vidmoly.biz", "vidmoly.net")

        private val SOURCE = Regex("""\bsources["']?\s*:\s*\[\s*\{\s*["']?file["']?\s*:\s*["']([^"'\s]+)["']""")
        private val TRACK = Regex("""\{[^{}]*\}""")
        private val CAPTIONS = Regex("""\bkind["']?\s*:\s*["']captions["']""")
        private val FIELDS =
            listOf("file", "src", "label", "language", "srclang").associateWith {
                Regex("""(?:^|[\s,{])["']?$it["']?\s*:\s*["']([^"']*)["']""")
            }
        private const val DEFAULT_LABEL = "Subtitles"

        /** The HLS master and caption files of a page, or why there is no stream. */
        fun parse(page: String): Outcome<List<Found>> {
            val master =
                SOURCE.findAll(page).firstNotNullOfOrNull { webAddress(unescape(it.groupValues[1])) }
                    ?: return Outcome.Failure(AppError.Source("Vidmoly page has no stream."))
            return Outcome.Success(listOf(Found(master, "hls", subtitles = captions(page))))
        }

        // The flat `{...}` tracks of kind captions. A track with no file address is left out, and one address is listed once.
        private fun captions(page: String): List<VideoSubtitle> =
            TRACK
                .findAll(page)
                .map { it.value }
                .filter { CAPTIONS.containsMatchIn(it) }
                .mapNotNull { track ->
                    val address = webAddress(field(track, "file") ?: field(track, "src")) ?: return@mapNotNull null
                    val language = field(track, "language") ?: field(track, "srclang")
                    VideoSubtitle(
                        url = address,
                        label = field(track, "label") ?: language ?: DEFAULT_LABEL,
                        language = language?.lowercase().orEmpty(),
                        format = subtitleFormat(address),
                    )
                }.distinctBy { it.url }
                .toList()

        private fun field(
            track: String,
            key: String,
        ): String? =
            FIELDS
                .getValue(key)
                .find(track)
                ?.groupValues
                ?.get(1)
                ?.let(::unescape)
                ?.trim()
                ?.takeIf { it.isNotEmpty() }

        private fun unescape(text: String): String = text.replace("\\/", "/")
    }
}
