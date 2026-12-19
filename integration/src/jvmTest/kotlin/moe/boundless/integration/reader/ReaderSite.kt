package moe.boundless.integration.reader

import kotlinx.coroutines.CompletableDeferred
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import moe.boundless.core.common.Outcome
import moe.boundless.core.network.TransportRequest
import moe.boundless.core.network.TransportResponse
import moe.boundless.core.testing.FakeHttpTransport
import moe.boundless.integration.FakeNetwork
import moe.boundless.integration.PublishedSource
import java.util.concurrent.CopyOnWriteArrayList

/**
 * A source written the way repositories publish them, for the reader flows: the title page, the chapter list and one chapter's
 * pages or text are plain JSON the script passes through, so a site decides everything a chapter says (its pages, a scrambled
 * flag, a novel's text) and the script is the same for comics and novels. It runs on real QuickJS. The site it reads is [ReaderSite].
 */
internal object ReaderSource {
    const val ID = "reader"
    const val HOST = "api.reader.example"
    const val API = "https://api.reader.example"
    const val CDN = "https://cdn.reader.example"

    val code: String =
        """
        module.exports.Source = class {
          constructor() {
            this.requests = App.createRequestManager({ rateLimit: { requestsPerSecond: 500 } });
          }

          getSourceFeeds() { return [{ id: 'recent', name: 'Recent' }]; }

          async call(path) {
            const response = await this.requests.schedule({ url: 'https://api.reader.example' + path, headers: { Accept: 'application/json' } });
            if (response.status !== 200) throw new Error('Reader site answered HTTP ' + response.status);
            return JSON.parse(response.data);
          }

          async getSearchResults(request, metadata) { return { results: [], metadata: undefined }; }

          async getMangaDetails(mangaId) { return { mangaInfo: await this.call('/series/' + mangaId) }; }

          async getChapters(mangaId) { return await this.call('/series/' + mangaId + '/chapters'); }

          async getChapterDetails(mangaId, chapterId) { return await this.call('/series/' + mangaId + '/chapter/' + chapterId); }
        };
        """.trimIndent()

    val published: PublishedSource = PublishedSource(id = ID, code = code, name = "Reader Source", hosts = listOf(HOST))
}

/** One chapter the site lists. [pages] pictures, or [text] for a novel. */
internal class SiteChapter(
    val id: String,
    val number: Int,
    val pages: Int = 3,
    val name: String = "Chapter $number",
    val scrambled: Boolean = false,
    val text: String? = null,
)

/** One series the site lists. [medium] is `novel` for a novel; [age] is the minimum age the site declares. */
internal class SiteTitle(
    val id: String,
    val name: String,
    val chapters: List<SiteChapter>,
    val medium: String? = null,
    val age: Int? = null,
)

/** The site [ReaderSource] reads, listing every chapter newest first as a real site does. */
internal class ReaderSite(
    private val titles: List<SiteTitle>,
) {
    private val asked = CopyOnWriteArrayList<String>()

    /** True while the whole site answers 503, as a site that is down does. */
    @Volatile
    var down: Boolean = false

    /** True while only the chapter bodies answer 503, so the title opens and its pages do not. */
    @Volatile
    var chaptersDown: Boolean = false

    /** While set, a chapter body is not answered until it completes, as a slow site does. */
    @Volatile
    var hold: CompletableDeferred<Unit>? = null

    /** The `title/chapter` of every chapter body the source asked for, in order. */
    val chapterRequests: List<String> get() = asked.toList()

    /** Registers the site on [network]. */
    fun serve(network: FakeNetwork) = network.route("${ReaderSource.API}/") { request -> respond(request) }

    private suspend fun respond(request: TransportRequest): Outcome<TransportResponse> {
        if (down) return FakeHttpTransport.ok("down", status = 503)
        val path = request.url.removePrefix(ReaderSource.API).removePrefix("/series/")
        val id = path.substringBefore("/")
        val title = titles.firstOrNull { it.id == id } ?: return FakeHttpTransport.ok("not found", status = 404)
        val rest = path.removePrefix(id).removePrefix("/")
        return when {
            rest.isEmpty() -> {
                json(details(title))
            }

            rest == "chapters" -> {
                json(list(title))
            }

            rest.startsWith("chapter/") -> {
                val chapterId = rest.removePrefix("chapter/")
                asked += "$id/$chapterId"
                hold?.await()
                if (chaptersDown) return FakeHttpTransport.ok("down", status = 503)
                val chapter = title.chapters.firstOrNull { it.id == chapterId } ?: return FakeHttpTransport.ok("not found", status = 404)
                json(body(title, chapter))
            }

            else -> {
                FakeHttpTransport.ok("not found", status = 404)
            }
        }
    }

    private fun details(title: SiteTitle) =
        buildJsonObject {
            put("title", title.name)
            put("summary", "A story of ${title.name}.")
            put("image", "${ReaderSource.CDN}/covers/${title.id}.jpg")
            put("author", "An Author")
            putJsonArray("tags") { add("Drama") }
            title.age?.let { put("ageRating", it) }
            title.medium?.let { put("medium", it) }
        }

    private fun list(title: SiteTitle) =
        buildJsonArray {
            title.chapters.sortedByDescending { it.number }.forEach { chapter ->
                add(
                    buildJsonObject {
                        put("id", chapter.id)
                        put("name", chapter.name)
                        put("number", chapter.number)
                        put("time", BASE_TIME + chapter.number * DAY)
                    },
                )
            }
        }

    private fun body(
        title: SiteTitle,
        chapter: SiteChapter,
    ) = buildJsonObject {
        putJsonArray("pages") { repeat(chapter.pages) { add("${ReaderSource.CDN}/${title.id}/${chapter.id}/${it + 1}.jpg") } }
        put("referer", "https://reader.example/")
        if (chapter.scrambled) put("scrambled", true)
        chapter.text?.let { put("text", it) }
    }

    private fun json(body: JsonElement) = FakeHttpTransport.ok(body.toString(), headers = mapOf("content-type" to "application/json"))

    private companion object {
        const val BASE_TIME = 1_700_000_000_000L
        const val DAY = 86_400_000L
    }
}

/** [count] chapters numbered from 1, each with [pages] pictures, as ids `c1` and on. */
internal fun chaptersOf(
    count: Int,
    pages: Int = 3,
): List<SiteChapter> = List(count) { SiteChapter("c${it + 1}", it + 1, pages) }
