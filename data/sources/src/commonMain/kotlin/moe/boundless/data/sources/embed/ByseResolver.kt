package moe.boundless.data.sources.embed

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.VideoStream
import moe.boundless.core.model.parseWebUrl

/**
 * Byse player pages (`/e/<code>`, on domains that change: bysekoze.com, byselapuix.com, bysezoxexe.com). The page is an empty shell
 * whose script asks the site's API for the stream, and the API answers only after the browser has attested itself and, for every
 * video seen on 2026-11-18, after a person has passed a picture check. The app does neither for the viewer, so no stream is read
 * here. The resolver asks the API's `settings` what the video wants and says it at once, where the hidden web view would wait out
 * its whole time and find nothing: a video that is gone, a video its owner keeps to one site. A video behind the picture check is
 * the viewer's to open ([viewerPage]): the page is shown to them, they pass the check, and the stream the page then asks for is
 * played. A video with no picture check is left to the hidden web view, whose page attests itself.
 */
internal class ByseResolver : EmbedResolver {
    override val name: String = "Byse"
    override val hosts: List<String> = HOSTS

    override fun matches(host: String): Boolean = super.matches(host) || looksLikeByse(host)

    override suspend fun resolve(
        entry: EmbedEntry,
        http: EmbedHttp,
    ): Outcome<List<VideoStream>> {
        val page = parseWebUrl(entry.url) ?: return Outcome.Failure(AppError.Source("Byse address has no host."))
        val code = codeOf(entry.url) ?: return Outcome.Failure(AppError.Source("Byse address has no video code."))
        val reply =
            when (val sent = http.get(settingsUrl(page.origin, code), parentHeaders(entry.headers))) {
                is Outcome.Failure -> return sent
                is Outcome.Success -> sent.value
            }
        return when (val read = verdict(page.host, reply.status, reply.body)) {
            null -> Outcome.Success(listOf(viewerPage(entry)))
            else -> Outcome.Failure(read)
        }
    }

    companion object {
        val HOSTS: List<String> = listOf("bysekoze.com", "byselapuix.com", "bysezoxexe.com")

        private val CODE = Regex("""/e/([A-Za-z0-9]{6,})""")
        private val NAME = Regex("""^(?:www\.)?byse[a-z0-9]{4,}\.com$""")
        private const val NOT_FOUND = 404
        private const val FORBIDDEN = 403
        private const val OK_FROM = 200
        private const val OK_UNTIL = 299

        /** A domain of the family not seen yet: the names are `byse` and a made up word. */
        fun looksLikeByse(host: String): Boolean = NAME.matches(host)

        /** The video code of an embed address, or null. */
        fun codeOf(url: String): String? =
            CODE
                .find(url.substringBefore('?').substringBefore('#'))
                ?.groupValues
                ?.get(1)

        /** The call that says what a video wants. [origin] is `scheme://host`, with no slash after it. */
        fun settingsUrl(
            origin: String,
            code: String,
        ): String = "$origin/api/videos/$code/embed/settings"

        /** The site the page is embedded in, as the page's own script sends it: the API checks it against the video's allowed sites. */
        fun parentHeaders(headers: Map<String, String>): Map<String, String> {
            val parent = headers.entries.firstOrNull { it.key.equals("Referer", ignoreCase = true) }?.value
            val host = parent?.let(::parseWebUrl)?.host
            val named = if (parent != null && host != null) mapOf("X-Embed-Referer" to parent, "X-Embed-Origin" to host) else emptyMap()
            return mapOf("Accept" to "application/json") + named
        }

        /**
         * Why the page gives no stream, from the API's answer about the video, or null for a video behind the picture check, which
         * the viewer can open. Only an answer that leaves the hidden web view a chance is a [AppError.Source]: the opener tries the
         * page there for that kind alone.
         */
        fun verdict(
            host: String,
            status: Int,
            body: String,
        ): AppError? {
            val answer = parseJson(body) as? JsonObject
            return when {
                status == NOT_FOUND -> {
                    AppError.NotFound("The player at $host no longer has this video.")
                }

                status == FORBIDDEN -> {
                    AppError.Blocked("The player at $host shows this video only inside its own site.")
                }

                status !in OK_FROM..OK_UNTIL || answer == null -> {
                    AppError.Source("The player at $host did not say what the video needs.")
                }

                (answer["captcha_required"] as? JsonPrimitive)?.booleanOrNull == true -> {
                    null
                }

                else -> {
                    AppError.Source("The player at $host gives its stream only to its own page.")
                }
            }
        }
    }
}
