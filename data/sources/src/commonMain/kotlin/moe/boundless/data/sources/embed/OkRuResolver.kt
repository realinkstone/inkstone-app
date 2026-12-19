package moe.boundless.data.sources.embed

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.VideoStream

/**
 * OK.ru video embeds. The page carries `data-options="{...}"` (HTML escaped JSON) whose `flashvars.metadata` is a JSON string
 * with the `videos` (one `{name, url}` per quality) and, for some videos, an HLS manifest. An HLS master wins over the files.
 *
 * Every address the page hands out is signed for the agent family that read it (`srcAg`), playlists and segments alike, and
 * any other family gets HTTP 400. Read as Mac Safari (`SAFARI_MAC`), the addresses also let through iPhone Safari and
 * AppleCoreMedia on every Apple device; a web view's bare WebKit agent matches nothing the players send. So the page is read
 * as [AGENT] and the streams carry it. Checked live on 2026-11-18.
 */
internal class OkRuResolver : EmbedResolver {
    override val name: String = "OK.ru"
    override val hosts: List<String> = HOSTS

    override suspend fun resolve(
        entry: EmbedEntry,
        http: EmbedHttp,
    ): Outcome<List<VideoStream>> {
        val id = videoId(entry.url) ?: return Outcome.Failure(AppError.Source("OK.ru address has no video id."))
        val headers = entry.headers.filterKeys { !it.equals(USER_AGENT, ignoreCase = true) } + (USER_AGENT to AGENT)
        val page =
            when (val reply = http.text(embedUrl(id), "OK.ru", headers)) {
                is Outcome.Failure -> return reply
                is Outcome.Success -> reply.value
            }
        return when (val found = parse(page)) {
            is Outcome.Failure -> found
            is Outcome.Success -> Outcome.Success(found.value.map { it.toStream(entry) })
        }
    }

    companion object {
        val HOSTS: List<String> = listOf("ok.ru")

        const val USER_AGENT = "User-Agent"
        const val AGENT =
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Safari/605.1.15"
        private val STREAM_HEADERS = mapOf(USER_AGENT to AGENT)

        private val ID = Regex("/(?:videoembed|video)/(\\d+)")
        private val OPTIONS_DOUBLE = Regex("data-options\\s*=\\s*\"([^\"]*)\"")
        private val OPTIONS_SINGLE = Regex("data-options\\s*=\\s*'([^']*)'")

        /** Manifest keys in the order they are tried. */
        private val HLS_KEYS = listOf("hlsMasterPlaylistUrl", "hlsManifestUrl", "ondemandHls")

        /** File names from the smallest to the largest, with the height each stands for. */
        private val QUALITIES =
            listOf(
                "mobile" to "144p",
                "lowest" to "240p",
                "low" to "360p",
                "sd" to "480p",
                "hd" to "720p",
                "full" to "1080p",
                "quad" to "1440p",
                "ultra" to "2160p",
            )

        fun embedUrl(id: String): String = "https://ok.ru/videoembed/$id"

        /** The numeric id of a `videoembed` or `video` address on ok.ru or m.ok.ru, or null. */
        fun videoId(url: String): String? = ID.find(url)?.groupValues?.get(1)

        /** The HLS master when the page has one, else the best file, or why there is none. */
        fun parse(page: String): Outcome<List<Found>> {
            val options = options(page) ?: return Outcome.Failure(AppError.Source("OK.ru page has no player data."))
            val flashvars = options["flashvars"] as? JsonObject
            val metadata = flashvars?.let(::metadataOf)
            if (flashvars == null || metadata == null) return Outcome.Failure(AppError.Source("OK.ru page has no video data."))
            val manifest = HLS_KEYS.firstNotNullOfOrNull { key -> webAddress(metadata.text(key) ?: flashvars.text(key)) }
            if (manifest != null) return Outcome.Success(listOf(Found(manifest, "hls", headers = STREAM_HEADERS)))
            val file = bestFile(metadata) ?: return Outcome.Failure(AppError.Source("OK.ru has no stream for this video."))
            return Outcome.Success(listOf(file))
        }

        // The first data-options holding flashvars. Other widgets on the page have the attribute too.
        private fun options(page: String): JsonObject? =
            (OPTIONS_DOUBLE.findAll(page) + OPTIONS_SINGLE.findAll(page))
                .mapNotNull { parseJson(decodeEntities(it.groupValues[1])) as? JsonObject }
                .firstOrNull { it["flashvars"] is JsonObject }

        // `metadata` is a JSON string in the page, and an object in some copies of it.
        private fun metadataOf(flashvars: JsonObject): JsonObject? =
            when (val raw: JsonElement? = flashvars["metadata"]) {
                is JsonObject -> raw
                is JsonPrimitive -> parseJson(raw.content) as? JsonObject
                else -> null
            }

        private class VideoFile(
            val name: String,
            val url: String,
        ) {
            // An unknown name ranks below every known one.
            val rank: Int = QUALITIES.indexOfFirst { it.first == name }
        }

        private fun bestFile(metadata: JsonObject): Found? {
            val files =
                (metadata["videos"] as? JsonArray)
                    ?.mapNotNull { item ->
                        val file = item as? JsonObject ?: return@mapNotNull null
                        webAddress(file.text("url"))?.let { VideoFile(file.text("name")?.lowercase().orEmpty(), it) }
                    }.orEmpty()
            val best = files.maxByOrNull { it.rank } ?: return null
            return Found(
                best.url,
                "mp4",
                headers = STREAM_HEADERS,
                quality = QUALITIES.getOrNull(best.rank)?.second ?: best.name.ifEmpty { null },
            )
        }
    }
}
