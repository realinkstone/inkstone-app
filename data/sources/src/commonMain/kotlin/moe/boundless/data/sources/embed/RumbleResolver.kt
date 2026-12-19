package moe.boundless.data.sources.embed

import kotlinx.serialization.json.JsonObject
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.VideoStream
import moe.boundless.core.model.VideoSubtitle

/**
 * Rumble embeds. The `embedJS` call answers an HLS master at `ua.hls.auto.url`. The `.tar` files beside it cannot be played, so
 * they are never used. A browser or phone user agent is answered with a Cloudflare page, so the call goes out with a plain one.
 */
internal class RumbleResolver : EmbedResolver {
    override val name: String = "Rumble"
    override val hosts: List<String> = HOSTS

    override suspend fun resolve(
        entry: EmbedEntry,
        http: EmbedHttp,
    ): Outcome<List<VideoStream>> {
        val id = videoId(entry.url) ?: return Outcome.Failure(AppError.Source("Rumble address has no video id."))
        val headers = mapOf("User-Agent" to USER_AGENT, "Accept" to "application/json", "Referer" to entry.url)
        val body =
            when (val reply = http.text(apiUrl(id), "Rumble", headers)) {
                is Outcome.Failure -> return reply
                is Outcome.Success -> reply.value
            }
        return when (val found = parse(body)) {
            is Outcome.Failure -> found
            is Outcome.Success -> Outcome.Success(found.value.map { it.toStream(entry) })
        }
    }

    companion object {
        val HOSTS: List<String> = listOf("rumble.com")

        const val USER_AGENT: String = "Boundless/1.0"

        private val EMBED_ID = Regex("/embed/(v[A-Za-z0-9]+)")
        private val WATCH_ID = Regex("^https?://[^/]+/(v[A-Za-z0-9]+)-[^/]*\\.html")

        fun apiUrl(id: String): String = "https://rumble.com/embedJS/u3/?request=video&ver=2&v=$id"

        /** The id of an embed address, or of a watch page (`/v7hugv2-title.html`). */
        fun videoId(url: String): String? {
            val address = url.trim()
            return EMBED_ID.find(address)?.groupValues?.get(1) ?: WATCH_ID.find(address)?.groupValues?.get(1)
        }

        /** The HLS master and subtitle files of an `embedJS` reply, or why it has none. A video Rumble does not know answers `false`. */
        fun parse(body: String): Outcome<List<Found>> {
            val root =
                when (val json = parseJson(body)) {
                    is JsonObject -> json
                    null -> return Outcome.Failure(AppError.Source("Rumble answered something unreadable."))
                    else -> return Outcome.Failure(AppError.Source("Rumble does not have this video."))
                }
            val hls = (root["ua"] as? JsonObject)?.get("hls") as? JsonObject
            val master = hls?.let(::masterOf)
            if (master == null) return Outcome.Failure(AppError.Source("Rumble has no HLS stream for this video."))
            return Outcome.Success(listOf(Found(master, "hls", subtitles = subtitles(root))))
        }

        // `auto` first, then any other entry that is an address and not one of the unplayable archives.
        private fun masterOf(hls: JsonObject): String? {
            val auto = webAddress((hls["auto"] as? JsonObject)?.text("url"))
            if (auto != null) return auto
            return hls.values.firstNotNullOfOrNull { value ->
                webAddress((value as? JsonObject)?.text("url"))?.takeUnless { it.substringBefore('?').endsWith(".tar") }
            }
        }

        private fun subtitles(root: JsonObject): List<VideoSubtitle> {
            // An episode with no captions sends an empty list, not an object.
            val captions = root["cc"] as? JsonObject ?: return emptyList()
            return captions.mapNotNull { (code, value) ->
                val file = value as? JsonObject ?: return@mapNotNull null
                val address = webAddress(file.text("path") ?: file.text("url")) ?: return@mapNotNull null
                VideoSubtitle(address, file.text("language") ?: code, code.lowercase(), subtitleFormat(address))
            }
        }
    }
}
