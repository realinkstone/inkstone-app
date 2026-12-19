package moe.boundless.data.sources.embed

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.VideoStream

/**
 * Streamtape embed pages (`/e/<id>`). The page holds decoys: hidden `ideoolink`, `botlink` and `robotlink` elements whose text has
 * another token, and an `ideoolink` script variant that builds a broken address. Only the last script assignment to the
 * `robotlink` element is the real one: `'//streamtape.com/get_video' + ('xcd?id=..&token=..').substring(2).substring(1)`. It is
 * evaluated the way the page does (see [StringSum]), nothing else is run, and the element text is never read.
 *
 * The result is `/get_video?...`, which answers a 302 to a new `*.tapecontent.net` file address on every request, so it is the
 * stream as it is (`mp4`, no headers) and the player follows the redirect. The link carries the requester's address and expires in
 * about 19 hours, so it is resolved when the viewer plays, never kept.
 *
 * A file's own page, `/v/<id>/<name>.mp4`, is the link a site's episode list gives, and it is no player: its script names the
 * download link (`norobotlink`), so it has no video link. It is read as the embed page of the same file, `/e/<id>` ([embedPage]).
 */
internal class StreamtapeResolver : EmbedResolver {
    override val name: String = "Streamtape"
    override val hosts: List<String> = HOSTS

    override suspend fun resolve(
        entry: EmbedEntry,
        http: EmbedHttp,
    ): Outcome<List<VideoStream>> {
        val page =
            when (val reply = http.text(embedPage(entry.url), "Streamtape", entry.headers)) {
                is Outcome.Failure -> return reply
                is Outcome.Success -> reply.value
            }
        return when (val found = parse(page)) {
            is Outcome.Failure -> found
            is Outcome.Success -> Outcome.Success(found.value.map { it.toStream(entry) })
        }
    }

    companion object {
        /** Page hosts. streamtape.com, .to and .net serve the same page; .xyz and streamta.pe are not checked. Add a mirror here. */
        val HOSTS: List<String> = listOf("streamtape.com", "streamtape.to", "streamtape.net", "streamtape.xyz", "streamta.pe")

        private val ROBOTLINK = Regex("""getElementById\(\s*["']robotlink["']\s*\)\s*\.innerHTML\s*=""")
        private val FILE_PAGE = Regex("""^(https?://[^/?#]+)/v/([A-Za-z0-9_-]+)(?:[/?#].*)?$""", RegexOption.IGNORE_CASE)
        private const val GET_VIDEO = "/get_video?"

        /** The page to read for [url]: a file page `/v/<id>/<name>` becomes the embed page `/e/<id>` of the file, any other address stays. */
        fun embedPage(url: String): String {
            val file = FILE_PAGE.matchEntire(url.trim()) ?: return url
            return "${file.groupValues[1]}/e/${file.groupValues[2]}"
        }

        /** The `get_video` address of the page's last `robotlink` assignment, or why there is none. */
        fun parse(page: String): Outcome<List<Found>> {
            val assignment =
                ROBOTLINK.findAll(page).lastOrNull()
                    ?: return Outcome.Failure(AppError.Source("Streamtape page has no video link."))
            val address =
                StringSum.evaluate(page, assignment.range.last + 1)?.let(::webAddress)?.takeIf { GET_VIDEO in it }
                    ?: return Outcome.Failure(AppError.Source("Streamtape video link could not be read."))
            return Outcome.Success(listOf(Found(address, "mp4")))
        }
    }
}
