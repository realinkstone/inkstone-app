package moe.boundless.data.sources.embed

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.VideoStream

/**
 * StreamWish embed pages and their mirrors. One packed script that, unpacked, holds `links={"hls4":"/stream/...","hls2":"https://..."}`
 * (the VidHide template) or, on older pages, `file:"https://.../master.m3u8"`, beside a JW Player `tracks` list of caption files.
 * Every link is a stream, the highest numbered first as the page plays them, so a server that is down falls back to the next
 * (see [VidHideResolver]); `hls4` is often a path on the page's own host. The stream is HLS and wants the page as its Referer.
 * As the Inkstone sources read it on 2026-11-18.
 */
internal class StreamWishResolver : EmbedResolver {
    override val name: String = "StreamWish"
    override val hosts: List<String> = HOSTS

    override suspend fun resolve(
        entry: EmbedEntry,
        http: EmbedHttp,
    ): Outcome<List<VideoStream>> {
        val page =
            when (val reply = http.text(entry.url, "StreamWish", entry.headers)) {
                is Outcome.Failure -> return reply
                is Outcome.Success -> reply.value
            }
        val origin = originOf(entry.url) ?: return Outcome.Failure(AppError.Source("StreamWish address has no host."))
        val found = parse(page, origin).ifEmpty { return Outcome.Failure(AppError.Source("StreamWish page has no stream link.")) }
        return Outcome.Success(found.map { it.toStream(entry) })
    }

    companion object {
        val HOSTS: List<String> =
            listOf(
                "streamwish.com",
                "streamwish.to",
                "streamwish.site",
                "playerwish.com",
                "wishonly.site",
                "swhoi.com",
                "swdyu.com",
                "strwish.com",
                "wishembed.pro",
                "embedwish.com",
            )

        private val LINK = Regex("""["']hls(\d+)["']\s*:\s*["']([^"']+)["']""")
        private val FILE = Regex("""file\s*:\s*["'](https?:[^"']+?\.m3u8[^"']*)["']""")

        /** The HLS masters of a player page, the best first, with the captions and the Referer they want; empty when it has none. */
        fun parse(
            page: String,
            origin: String,
        ): List<Found> {
            val texts = (Packer.unpackAll(page) + page).map { it.replace("\\/", "/") }
            val linked =
                texts
                    .flatMap { text -> LINK.findAll(text).toList() }
                    .mapNotNull { match ->
                        val number = match.groupValues[1].toIntOrNull() ?: return@mapNotNull null
                        absoluteLink(match.groupValues[2], origin)?.let { number to it }
                    }.sortedByDescending { it.first }
                    .map { it.second }
            val addresses =
                linked
                    .ifEmpty {
                        listOfNotNull(
                            texts.firstNotNullOfOrNull { FILE.find(it)?.groupValues?.get(1) }?.let(::webAddress),
                        )
                    }.distinct()
            val subtitles = texts.firstNotNullOfOrNull { text -> jwSubtitles(text, origin).ifEmpty { null } }.orEmpty()
            val headers = mapOf("Referer" to origin)
            return addresses.mapIndexed { index, address ->
                Found(address, "hls", headers = headers, quality = backupLabel(index), subtitles = subtitles)
            }
        }
    }
}
