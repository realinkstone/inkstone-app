package moe.boundless.data.sources.embed

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.VideoStream
import moe.boundless.core.model.VideoSubtitle

/**
 * Dailymotion players and watch pages. The player's metadata call answers an HLS master (`qualities.auto[0].url`) and the
 * subtitle files (`subtitles.data`). The master answers 403 without the site's `Referer` and `Origin`, so both go on the stream.
 */
internal class DailymotionResolver : EmbedResolver {
    override val name: String = "Dailymotion"
    override val hosts: List<String> = HOSTS

    override suspend fun resolve(
        entry: EmbedEntry,
        http: EmbedHttp,
    ): Outcome<List<VideoStream>> {
        val id = videoId(entry.url) ?: return Outcome.Failure(AppError.Source("Dailymotion address has no video id."))
        val body =
            when (val reply = http.text(metadataUrl(id), "Dailymotion", mapOf("Accept" to "application/json", "Referer" to entry.url))) {
                is Outcome.Failure -> return reply
                is Outcome.Success -> reply.value
            }
        return when (val found = parse(body)) {
            is Outcome.Failure -> found
            is Outcome.Success -> Outcome.Success(found.value.map { it.toStream(entry) })
        }
    }

    companion object {
        val HOSTS: List<String> = listOf("dailymotion.com", "dai.ly")

        // Referer and Origin of dailymotion.com on the stream: a manifest that answered 403 without them answered 200 with them.
        val STREAM_HEADERS: Map<String, String> =
            mapOf("Referer" to "https://www.dailymotion.com/", "Origin" to "https://www.dailymotion.com")

        private val ID = Regex("[A-Za-z0-9]+")
        private val QUERY_ID = Regex("[?&]video=([A-Za-z0-9]+)")
        private val PATH_ID = Regex("/(?:embed/)?video/([A-Za-z0-9]+)")
        private val SHORT_ID = Regex("^https?://dai\\.ly/([A-Za-z0-9]+)")

        fun metadataUrl(id: String): String = "https://www.dailymotion.com/player/metadata/video/$id"

        /** The video id of a player (`?video=`), embed, watch or `dai.ly` address, or null. */
        fun videoId(url: String): String? {
            val address = url.trim()
            val id =
                QUERY_ID.find(address)?.groupValues?.get(1)
                    ?: SHORT_ID.find(address)?.groupValues?.get(1)
                    ?: PATH_ID.find(address)?.groupValues?.get(1)
            return id?.takeIf { ID.matches(it) }
        }

        /** The stream and subtitles of a metadata reply, or why it has none. */
        fun parse(body: String): Outcome<List<Found>> {
            val root =
                parseJson(body) as? JsonObject ?: return Outcome.Failure(AppError.Source("Dailymotion answered something unreadable."))
            (root["error"] as? JsonObject)?.let { error ->
                val reason = error.text("message") ?: error.text("title") ?: error.text("type") ?: "refused this video"
                return Outcome.Failure(AppError.Source("Dailymotion: $reason."))
            }
            val auto = ((root["qualities"] as? JsonObject)?.get("auto") as? JsonArray)
            val master = auto?.firstNotNullOfOrNull { webAddress((it as? JsonObject)?.text("url")) }
            if (master == null) return Outcome.Failure(AppError.Source("Dailymotion has no stream for this video."))
            return Outcome.Success(listOf(Found(master, "hls", STREAM_HEADERS, subtitles = subtitles(root))))
        }

        private fun subtitles(root: JsonObject): List<VideoSubtitle> {
            val data = (root["subtitles"] as? JsonObject)?.get("data") as? JsonObject ?: return emptyList()
            return data.mapNotNull { (code, value) ->
                val file = value as? JsonObject ?: return@mapNotNull null
                val urls = file["urls"] as? JsonArray
                val address = webAddress(urls?.firstNotNullOfOrNull { (it as? JsonPrimitive)?.content }) ?: return@mapNotNull null
                VideoSubtitle(
                    url = address,
                    label = file.text("label") ?: code,
                    language = code.substringBefore('-').substringBefore('_').lowercase(),
                    format = subtitleFormat(address),
                )
            }
        }
    }
}
