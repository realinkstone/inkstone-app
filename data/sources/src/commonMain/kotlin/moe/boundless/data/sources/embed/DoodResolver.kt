package moe.boundless.data.sources.embed

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.VideoStream
import kotlin.random.Random
import kotlin.time.Clock

/**
 * Doodstream embed pages (`/e/<id>`) and their many domains. The page's script asks `/pass_md5/<a>/<token>` on its own host, which
 * answers the start of the file address; the player adds ten random characters and `?token=<token>&expiry=<now in ms>`, as the page
 * does. The file is MP4 and wants the page as its Referer. The address expires, so it is made when the viewer plays. As the Inkstone
 * sources read it on 2026-11-18.
 *
 * Every domain of the family now answers a 301 to the same page on [HOME], which the request follows without saying so. The pass
 * call and the file's Referer belong to the host the page really came from, so when the entry's own host answers no file address the
 * pass is asked once more on [HOME]: asked on the old domain it is refused (the sweep of 2026-11-18, veranime, 4 of 4).
 */
internal class DoodResolver(
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val filler: () -> String = ::randomFiller,
) : EmbedResolver {
    override val name: String = "Doodstream"
    override val hosts: List<String> = HOSTS

    override suspend fun resolve(
        entry: EmbedEntry,
        http: EmbedHttp,
    ): Outcome<List<VideoStream>> {
        val page =
            when (val reply = http.text(entry.url, "Doodstream", entry.headers)) {
                is Outcome.Failure -> return reply
                is Outcome.Success -> reply.value
            }
        val origin = originOf(entry.url) ?: return Outcome.Failure(AppError.Source("Doodstream address has no host."))
        val path = passPath(page) ?: return Outcome.Failure(AppError.Source("Doodstream page has no pass link."))
        // A refused or failed pass call leaves the page to the web view, which runs the page's own script.
        for (home in homes(origin)) {
            val base =
                (http.text("${home}pass_md5/$path", "Doodstream pass", mapOf("Referer" to home)) as? Outcome.Success)
                    ?.value
                    ?.trim()
                    ?.let(::webAddress)
                    ?: continue
            val found = Found(streamUrl(base, path, now(), filler()), "mp4", headers = mapOf("Referer" to home))
            return Outcome.Success(listOf(found.toStream(entry)))
        }
        return Outcome.Failure(AppError.Source("Doodstream pass answered no file address."))
    }

    companion object {
        val HOSTS: List<String> =
            listOf(
                "dood.la",
                "dood.li",
                "dood.pm",
                "dood.re",
                "dood.so",
                "dood.to",
                "dood.watch",
                "dood.ws",
                "dood.wf",
                "dood.yt",
                "dood.cx",
                "doodstream.com",
                "ds2play.com",
                "ds2video.com",
                "d000d.com",
                "d0000d.com",
                "dooood.com",
                "playmogo.com",
            )

        /** Where every domain of the family sends its pages since 2026-11. Ends with a slash, as an origin here does. */
        const val HOME: String = "https://playmogo.com/"

        /** The origins to ask the pass on, in order: the entry's own, then [HOME] when that is another. */
        fun homes(origin: String): List<String> = listOf(origin, HOME).distinct()

        private val PASS = Regex("""/pass_md5/([^'"\s]+)['"]""")
        private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
        private const val FILLER_LENGTH = 10

        /** The `<a>/<token>` after `/pass_md5/` in the page's script, or null. */
        fun passPath(page: String): String? =
            PASS
                .find(page)
                ?.groupValues
                ?.get(1)
                ?.takeIf { '/' in it }

        /** The file address the page builds: [base], [filler], then the token (the last part of [path]) and the expiry. */
        fun streamUrl(
            base: String,
            path: String,
            nowMillis: Long,
            filler: String,
        ): String = "$base$filler?token=${path.substringAfterLast('/')}&expiry=$nowMillis"

        private fun randomFiller(): String = CharArray(FILLER_LENGTH) { ALPHABET[Random.nextInt(ALPHABET.length)] }.concatToString()
    }
}
