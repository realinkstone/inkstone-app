package moe.boundless.data.sources.embed

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.VideoStream
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * VOE embed pages (`voe.sx/e/<id>`). The page usually only sends the browser on, by `window.location.href = '...'`, to a mirror with a
 * random domain; that page is read once, with VOE as the Referer. The mirror holds the player data in `<script type="application/json">`
 * as a one item array of encoded text, read the way the page does: ROT13, the noise markers taken out, base64, every character three
 * back, reversed, base64 again, which gives JSON whose `source` is the HLS master (`direct_access_url` the MP4). An older page holds
 * `'hls': '...'`, plain or in base64. As the Inkstone sources read it on 2026-11-18.
 */
internal class VoeResolver : EmbedResolver {
    override val name: String = "VOE"
    override val hosts: List<String> = HOSTS

    override suspend fun resolve(
        entry: EmbedEntry,
        http: EmbedHttp,
    ): Outcome<List<VideoStream>> {
        val first =
            when (val reply = http.text(entry.url, "VOE", entry.headers)) {
                is Outcome.Failure -> return reply
                is Outcome.Success -> reply.value
            }
        val origin = originOf(entry.url) ?: return Outcome.Failure(AppError.Source("VOE address has no host."))
        // A mirror the source does not allow, or one that fails, leaves the page to the web view.
        val page =
            redirectOf(first)?.let { mirror -> (http.text(mirror, "VOE mirror", mapOf("Referer" to origin)) as? Outcome.Success)?.value }
                ?: first
        val found = parse(page, origin) ?: return Outcome.Failure(AppError.Source("VOE page has no stream link."))
        return Outcome.Success(listOf(found.toStream(entry)))
    }

    @OptIn(ExperimentalEncodingApi::class)
    companion object {
        val HOSTS: List<String> = listOf("voe.sx")

        private val REDIRECT = Regex("""window\.location\.href\s*=\s*['"]([^'"]+)['"]""")
        private val DATA = Regex("""<script\s+type\s*=\s*["']application/json["']\s*>([\s\S]*?)</script>""", RegexOption.IGNORE_CASE)
        private val OLD_HLS = Regex("""["']hls["']\s*:\s*["']([^"']+)["']""")
        private val MARKERS = listOf("@$", "^^", "~@", "%?", "*~", "!!", "#&")
        private const val SHIFT = 3

        /** Where the first page sends the browser, or null when it is the player itself. */
        fun redirectOf(page: String): String? =
            REDIRECT
                .find(page)
                ?.groupValues
                ?.get(1)
                ?.let(::webAddress)

        /** The stream of a VOE player page with the Referer it wants, or null. [origin] is `https://host/` of the VOE page. */
        fun parse(
            page: String,
            origin: String,
        ): Found? {
            val data =
                DATA
                    .findAll(page)
                    .mapNotNull { match ->
                        ((parseJson(match.groupValues[1].trim()) as? JsonArray)?.firstOrNull() as? JsonPrimitive)?.content
                    }.firstNotNullOfOrNull(::decode)
            val address =
                data?.let { it.text("source")?.let(::webAddress) ?: it.text("direct_access_url")?.let(::webAddress) }
                    ?: OLD_HLS
                        .find(page)
                        ?.groupValues
                        ?.get(1)
                        ?.let { webAddress(it) ?: decodeBase64(it)?.let(::webAddress) }
                    ?: return null
            val type = if (".m3u8" in address.substringBefore('?')) "hls" else "mp4"
            return Found(address, type, headers = mapOf("Referer" to origin))
        }

        /** The player data an encoded payload holds, or null when it does not decode. */
        fun decode(payload: String): JsonObject? {
            val clean = MARKERS.fold(rot13(payload)) { text, marker -> text.replace(marker, "") }
            val shifted = decodeBase64(clean)?.map { (it.code - SHIFT).toChar() }?.joinToString("") ?: return null
            return parseJson(decodeBase64(shifted.reversed()) ?: return null) as? JsonObject
        }

        private fun rot13(text: String): String =
            text
                .map { char ->
                    when (char) {
                        in 'a'..'z' -> 'a' + (char - 'a' + 13) % 26
                        in 'A'..'Z' -> 'A' + (char - 'A' + 13) % 26
                        else -> char
                    }
                }.joinToString("")

        private fun decodeBase64(text: String): String? = runCatching { Base64.decode(text.trim()).decodeToString() }.getOrNull()
    }
}
