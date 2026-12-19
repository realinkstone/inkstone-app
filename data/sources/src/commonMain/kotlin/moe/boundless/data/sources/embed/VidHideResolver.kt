package moe.boundless.data.sources.embed

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.VideoStream

/**
 * The VidHide template: one packed script that, unpacked, holds `links={"hls3":"https://.../master.txt","hls2":"https://.../master.m3u8?..."}`
 * and a JW Player `tracks` list of caption files. The page plays the highest numbered link and falls back to the next when its
 * server is down, which happens (2026-11-18: an `hls3` domain refused TLS, an `hls2` answered 502), so every link is a stream, the
 * highest first, and the player moves on the same way. `hls3` and its segments answer 404 without the page as Referer. A path link
 * is on the page's host. The stream hosts are random domains, so a source lists a wildcard for them. A page is read by the
 * script's shape, not by its host, but only [HOSTS] are opened: add a family host once its pages are checked.
 */
internal class VidHideResolver : EmbedResolver {
    override val name: String = "VidHide"
    override val hosts: List<String> = HOSTS

    override suspend fun resolve(
        entry: EmbedEntry,
        http: EmbedHttp,
    ): Outcome<List<VideoStream>> {
        val page =
            when (val reply = http.text(entry.url, "VidHide", entry.headers)) {
                is Outcome.Failure -> return reply
                is Outcome.Success -> reply.value
            }
        val origin = originOf(entry.url) ?: return Outcome.Failure(AppError.Source("VidHide address has no host."))
        return when (val found = parse(page, origin)) {
            is Outcome.Failure -> found
            is Outcome.Success -> Outcome.Success(found.value.map { it.toStream(entry) })
        }
    }

    companion object {
        /** Only morencius.com is checked live. The others share its template. */
        val HOSTS: List<String> = listOf("morencius.com", "vidhide.com", "earnvids.com")

        private val LINKS = Regex("""\blinks\s*=\s*\{([^}]*)\}""")
        private val HLS = Regex("""["']hls(\d+)["']\s*:\s*["']([^"']+)["']""")

        /** Every HLS link in the page's `links`, the highest numbered first, with its captions and the page as Referer, or why there is none. */
        fun parse(
            page: String,
            origin: String,
        ): Outcome<List<Found>> {
            val texts = (Packer.unpackAll(page) + page).map { it.replace("\\/", "/") }
            val links =
                texts
                    .flatMap { text -> LINKS.findAll(text).toList() }
                    .flatMap { links -> HLS.findAll(links.groupValues[1]).toList() }
                    .mapNotNull { match ->
                        val number = match.groupValues[1].toIntOrNull() ?: return@mapNotNull null
                        absoluteLink(match.groupValues[2], origin)?.let { number to it }
                    }.sortedByDescending { it.first }
                    .map { it.second }
                    .distinct()
            if (links.isEmpty()) return Outcome.Failure(AppError.Source("VidHide page has no stream link."))
            val subtitles = texts.firstNotNullOfOrNull { text -> jwSubtitles(text, origin).ifEmpty { null } }.orEmpty()
            val headers = mapOf("Referer" to origin)
            return Outcome.Success(
                links.mapIndexed { index, url ->
                    Found(url, "hls", headers = headers, quality = backupLabel(index), subtitles = subtitles)
                },
            )
        }
    }
}

/** What a server after the first of the same video is called after its label: none for the first, then `backup`, `backup 2`. */
internal fun backupLabel(index: Int): String? =
    when (index) {
        0 -> null
        1 -> "backup"
        else -> "backup $index"
    }
