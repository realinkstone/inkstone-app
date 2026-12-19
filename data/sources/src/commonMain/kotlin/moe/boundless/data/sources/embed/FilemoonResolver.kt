package moe.boundless.data.sources.embed

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.VideoStream
import moe.boundless.core.model.parseWebUrl

/**
 * Filemoon embed pages (`/e/<id>`). One packed script that, unpacked, holds the JW Player setup: `file:"https://.../master.m3u8?..."`
 * or, on the newer template, `links={"hls2":"..."}`. A page that holds only an iframe to the player is followed once. The stream is
 * HLS and wants the page's Origin and Referer. As the Inkstone sources read it on 2026-11-18.
 */
internal class FilemoonResolver : EmbedResolver {
    override val name: String = "Filemoon"
    override val hosts: List<String> = HOSTS

    override suspend fun resolve(
        entry: EmbedEntry,
        http: EmbedHttp,
    ): Outcome<List<VideoStream>> {
        val page =
            when (val reply = http.text(entry.url, "Filemoon", entry.headers)) {
                is Outcome.Failure -> return reply
                is Outcome.Success -> reply.value
            }
        val origin = originOf(entry.url) ?: return Outcome.Failure(AppError.Source("Filemoon address has no host."))
        parse(page, origin)?.let { return Outcome.Success(listOf(it.toStream(entry))) }
        // The player sits in an iframe on some mirrors: its page is read once, with this one as the Referer.
        val inner = iframeOf(page, origin) ?: return Outcome.Failure(AppError.Source("Filemoon page has no stream link."))
        val innerPage = (http.text(inner, "Filemoon player", mapOf("Referer" to origin)) as? Outcome.Success)?.value
        val innerOrigin = originOf(inner) ?: origin
        val found =
            innerPage?.let { parse(it, innerOrigin) } ?: return Outcome.Failure(AppError.Source("Filemoon player has no stream link."))
        return Outcome.Success(listOf(found.toStream(entry)))
    }

    companion object {
        val HOSTS: List<String> = listOf("filemoon.sx", "filemoon.to", "filemoon.in", "filemoon.nl", "filemoon.wf", "filemoon.lat")

        private val FILE = Regex("""file\s*:\s*["'](https?:[^"']+?\.m3u8[^"']*)["']""")
        private val HLS2 = Regex("""["']hls2["']\s*:\s*["'](https?:[^"']+)["']""")
        private val IFRAME = Regex("""<iframe[^>]+src\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)

        /** The HLS master of a player page, with the headers it wants, or null. [origin] is `https://host/`. */
        fun parse(
            page: String,
            origin: String,
        ): Found? {
            val texts = (Packer.unpackAll(page) + page).map { it.replace("\\/", "/") }
            val address =
                texts
                    .firstNotNullOfOrNull { text -> FILE.find(text)?.groupValues?.get(1) ?: HLS2.find(text)?.groupValues?.get(1) }
                    ?.let(::webAddress) ?: return null
            return Found(address, "hls", headers = mapOf("Origin" to origin.trimEnd('/'), "Referer" to origin))
        }

        /** The address of the page's first iframe, made absolute, or null. */
        fun iframeOf(
            page: String,
            origin: String,
        ): String? {
            val src =
                IFRAME
                    .find(page)
                    ?.groupValues
                    ?.get(1)
                    ?.trim() ?: return null
            return webAddress(src) ?: if (src.startsWith("/")) origin.trimEnd('/') + src else null
        }
    }
}

/** `https://host/` of a web address, with the trailing slash the embed players want in a Referer, or null. */
internal fun originOf(url: String): String? = parseWebUrl(url)?.let { "${it.origin}/" }
