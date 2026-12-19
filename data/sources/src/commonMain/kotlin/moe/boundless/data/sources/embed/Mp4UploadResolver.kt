package moe.boundless.data.sources.embed

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.VideoStream

/**
 * mp4upload embed pages (`/embed-<id>.html`). The page is static and holds `player.src({type: "video/mp4", src: "..."})`. The
 * file is on `aN.mp4upload.com` with port 183, and its request needs the site's `Referer` (403 without it).
 */
internal class Mp4UploadResolver : EmbedResolver {
    override val name: String = "mp4upload"
    override val hosts: List<String> = HOSTS

    override suspend fun resolve(
        entry: EmbedEntry,
        http: EmbedHttp,
    ): Outcome<List<VideoStream>> {
        val page =
            when (val reply = http.text(entry.url, "mp4upload", entry.headers)) {
                is Outcome.Failure -> return reply
                is Outcome.Success -> reply.value
            }
        return when (val found = parse(page)) {
            is Outcome.Failure -> found
            is Outcome.Success -> Outcome.Success(found.value.map { it.toStream(entry) })
        }
    }

    companion object {
        val HOSTS: List<String> = listOf("mp4upload.com")

        val STREAM_HEADERS: Map<String, String> = mapOf("Referer" to "https://www.mp4upload.com/")

        private val PLAYER_SOURCE = Regex("""player\.src\(\{\s*type:\s*"video/mp4",\s*src:\s*"([^"]+)"""")
        private val LOOSE_SOURCE = Regex("""(?:src|file)\s*:\s*["'](https?://[^"']+\.mp4[^"']*)["']""")

        /** The media address of an embed page, or why there is none. A packed script is read too, in case the page ever packs it. */
        fun parse(page: String): Outcome<List<Found>> {
            val address =
                (listOf(page) + Packer.unpackAll(page)).firstNotNullOfOrNull { text ->
                    webAddress((PLAYER_SOURCE.find(text) ?: LOOSE_SOURCE.find(text))?.groupValues?.get(1))
                }
            if (address == null) return Outcome.Failure(AppError.Source("mp4upload page has no video file."))
            return Outcome.Success(listOf(Found(address, "mp4", STREAM_HEADERS)))
        }
    }
}
