package moe.boundless.data.sources.embed

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.VideoStream
import moe.boundless.core.model.VideoSubtitle

/**
 * The user agent of the Apple player's own loader (`StreamRequestBuilder.defaultUserAgent`, an iPhone Safari one). Keep the two the
 * same. Hosts that refuse AppleCoreMedia's agent and curl's answer it.
 */
internal const val PHONE_SAFARI_AGENT =
    "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1"

/**
 * MixDrop embed pages (`/e/<id>`). One P.A.C.K.E.R script, unpacked with [Packer], sets
 * `MDCore.wurl="//<server>.mxcontent.net/v2/<id>.mp4?..."` (good for about 4.8 hours) and maybe `MDCore.remotesub`, a subtitle
 * file, with `MDCore.remotesublabel`. A key set twice keeps its last value, as the page would.
 *
 * The page signs the address for the user agent that read it: `mxcontent.net` answers 206 to that agent and 403 to every other
 * (measured 2026-11-18 with a phone, a Mac and a Firefox agent, each read and asked crosswise), and 403 to a request whose
 * `Referer` is the embedding site, whatever the agent. So the page is read with one fixed agent, whatever identity the source's
 * session has, and the stream carries that same agent and no `Referer`: the entry's own headers (the episode site's `Referer`) go
 * to the page and are never copied to the stream.
 */
internal class MixDropResolver : EmbedResolver {
    override val name: String = "MixDrop"
    override val hosts: List<String> = HOSTS

    override suspend fun resolve(
        entry: EmbedEntry,
        http: EmbedHttp,
    ): Outcome<List<VideoStream>> {
        val page =
            when (val reply = http.text(entry.url, "MixDrop", pageHeaders(entry.headers))) {
                is Outcome.Failure -> return reply
                is Outcome.Success -> reply.value
            }
        return when (val found = parse(page)) {
            is Outcome.Failure -> found
            is Outcome.Success -> Outcome.Success(found.value.map { it.toStream(entry) })
        }
    }

    companion object {
        /** mixdrop.ag and .to answer a 302 to mxdrop.click. mixdrop.co did not answer when checked. */
        val HOSTS: List<String> =
            listOf(
                "mixdrop.top",
                "mixdrop.ag",
                "mixdrop.to",
                "mixdrop.co",
                "mixdrop.ps",
                "mixdrop.si",
                "mixdrop.bz",
                "mixdrop.ch",
                "mixdrop.cv",
                "mxdrop.click",
            )

        val STREAM_HEADERS: Map<String, String> = mapOf("User-Agent" to PHONE_SAFARI_AGENT)

        /** The entry's headers for the page, with the agent the stream will be asked with in place of any other. */
        fun pageHeaders(headers: Map<String, String>): Map<String, String> =
            headers.filterKeys { !it.equals("User-Agent", ignoreCase = true) } + STREAM_HEADERS

        private val ASSIGNMENT = Regex("""\bMDCore\.(\w+)\s*=\s*(?:"([^"\\]*(?:\\.[^"\\]*)*)"|'([^'\\]*(?:\\.[^'\\]*)*)')""")
        private const val DEFAULT_LABEL = "Subtitles"

        /** The file and the subtitle of the first script that sets `MDCore.wurl`, or why there is no file. */
        fun parse(page: String): Outcome<List<Found>> {
            val (file, values) =
                (Packer.unpackAll(page) + page)
                    .asSequence()
                    .map(::mdCore)
                    .mapNotNull { values -> address(values["wurl"])?.let { it to values } }
                    .firstOrNull()
                    ?: return Outcome.Failure(AppError.Source("MixDrop page has no video file."))
            return Outcome.Success(listOf(Found(file, "mp4", STREAM_HEADERS, subtitles = listOfNotNull(subtitle(values)))))
        }

        // What each `MDCore.<key>=` was last set to in [script], with `\/` read as `/`.
        private fun mdCore(script: String): Map<String, String> =
            ASSIGNMENT
                .findAll(script)
                .associate { match ->
                    match.groupValues[1] to match.groupValues[2].ifEmpty { match.groupValues[3] }.replace("\\/", "/")
                }

        // A web address holds no white space; a quote left open would run on into the next line.
        private fun address(value: String?): String? = webAddress(value)?.takeIf { text -> text.none { it.isWhitespace() } }

        private fun subtitle(values: Map<String, String>): VideoSubtitle? {
            val address = address(values["remotesub"]) ?: return null
            val label = values["remotesublabel"]?.trim()?.takeIf { it.isNotEmpty() } ?: DEFAULT_LABEL
            return VideoSubtitle(url = address, label = label, language = "", format = subtitleFormat(address))
        }
    }
}
