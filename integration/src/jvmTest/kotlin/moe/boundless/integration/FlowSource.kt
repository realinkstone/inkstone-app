package moe.boundless.integration

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import moe.boundless.core.common.Outcome
import moe.boundless.core.network.TransportRequest
import moe.boundless.core.network.TransportResponse
import moe.boundless.core.testing.FakeHttpTransport

/**
 * A source written the way repositories publish them, for the flow tests: two feeds, a tag filter, paging by a cursor,
 * a details page read with cheerio, a chapter list, and a token it takes from a secure setting. The site it reads is
 * [FlowSite]. Shaped after the sample source of the data layer's own tests, with the age ratings the content gate needs.
 */
internal object FlowSource {
    const val ID = "flow"
    const val HOST = "api.flow.example"
    const val API = "https://api.flow.example"
    const val CDN = "https://cdn.flow.example"

    /** The setting the source reads its token from, secure because a token is a credential. */
    val tokenSetting: JsonArray =
        buildJsonArray {
            add(
                buildJsonObject {
                    put("type", "text")
                    put("key", "token")
                    put("label", "Token")
                    put("secure", true)
                },
            )
        }

    val code: String =
        """
        module.exports.Source = class {
          constructor() {
            this.requests = App.createRequestManager({ rateLimit: { requestsPerSecond: 50 } });
          }

          getSourceFeeds() { return [{ id: 'recent', name: 'Recent' }, { id: 'popular', name: 'Popular' }]; }

          async getSearchTags() { return [{ id: 'action', label: 'Action' }, { id: 'drama', label: 'Drama' }]; }

          async call(path, accept) {
            const headers = { Accept: accept };
            const token = App.getSourceSetting('token');
            if (token) headers.Authorization = 'Bearer ' + token;
            const response = await this.requests.schedule({ url: 'https://api.flow.example' + path, headers: headers });
            if (response.status !== 200) throw new Error('Flow answered HTTP ' + response.status);
            return response.data;
          }

          async getSearchResults(request, metadata) {
            const page = metadata && metadata.page ? metadata.page : 1;
            let path = '/series?feed=' + request.feed + '&page=' + page;
            if (request.title) path += '&q=' + encodeURIComponent(request.title);
            if (request.includedTags && request.includedTags.length) path += '&tag=' + request.includedTags[0].id;
            const body = JSON.parse(await this.call(path, 'application/json'));
            return {
              results: body.items.map((item) => ({
                mangaId: item.id, title: item.name, image: item.cover, tags: item.genres, chapters: item.chapterCount,
                ageRating: item.age,
              })),
              metadata: body.hasMore ? { page: page + 1 } : undefined,
            };
          }

          async getMangaDetails(mangaId) {
            const page = cheerio.load(await this.call('/series/' + mangaId + '/page', 'text/html'));
            const age = page('meta.age').attr('content');
            return {
              mangaInfo: {
                title: page('h1.title').text().trim(),
                summary: page('p.summary').text().trim(),
                image: page('img.cover').attr('src'),
                author: page('span.author').text().trim(),
                tags: page('ul.genres li').map((i, el) => page(el).text()).get(),
                ageRating: age ? Number(age) : undefined,
              },
            };
          }

          async getChapters(mangaId) {
            return JSON.parse(await this.call('/series/' + mangaId + '/chapters', 'application/json'));
          }

          async getChapterDetails(mangaId, chapterId) {
            const body = JSON.parse(await this.call('/chapters/' + chapterId, 'application/json'));
            await App.createSourceStateManager().store('lastChapter', chapterId);
            return { pages: body.pages, referer: body.referer };
          }
        };
        """.trimIndent()

    val published: PublishedSource =
        PublishedSource(id = ID, code = code, name = "Flow Source", hosts = listOf(HOST), settingsSchema = tokenSetting)

    /** The same site, one version later: it renames the first feed, so a test can tell which code answered. */
    val updatedCode: String = code.replace("name: 'Recent'", "name: 'Latest'")

    /** A second site, [SECOND_API] and [SECOND_CDN], so a search across two real sources has two places to ask. */
    const val SECOND_ID = "flow2"
    const val SECOND_HOST = "api.two.example"
    const val SECOND_API = "https://api.two.example"
    const val SECOND_CDN = "https://cdn.two.example"

    /** The same code reading the second site. */
    val second: PublishedSource =
        PublishedSource(
            id = SECOND_ID,
            code = code.replace(API, SECOND_API),
            name = "Second Source",
            hosts = listOf(SECOND_HOST),
            settingsSchema = tokenSetting,
        )
}

/** One chapter the site lists, in the shape the source's own JSON has. */
internal class FlowChapter(
    val id: String,
    val name: String,
    val number: Int,
    val group: String? = null,
    val time: Long? = null,
)

/** One series the site lists. [age] is the minimum age the site declares, which the app turns into a title rating. */
internal class FlowTitle(
    val id: String,
    val name: String,
    val genres: List<String>,
    val age: Int? = null,
    val chapters: List<FlowChapter> = emptyList(),
)

/** The site [FlowSource] reads: [titles] served [perPage] to a page. */
internal class FlowSite(
    private val titles: List<FlowTitle>,
    private val perPage: Int = 2,
    private val api: String = FlowSource.API,
    private val cdn: String = FlowSource.CDN,
) {
    /** Registers the site on [network]. */
    fun serve(network: FakeNetwork) = network.route("$api/") { request -> respond(request) }

    /** What the site answers to one request. */
    fun respond(request: TransportRequest): Outcome<TransportResponse> {
        val path = request.url.removePrefix(api)
        return when {
            path.startsWith("/series?") -> json(listPage(query(path)))
            path.endsWith("/page") -> html(detailsPage(path.substringAfter("/series/").substringBefore("/")))
            path.endsWith("/chapters") -> json(chapterList(path.substringAfter("/series/").substringBefore("/")))
            path.startsWith("/chapters/") -> json(pages(path.removePrefix("/chapters/")))
            else -> FakeHttpTransport.ok("not found", status = 404)
        }
    }

    private fun query(path: String): Map<String, String> =
        path
            .substringAfter('?')
            .split('&')
            .associate { it.substringBefore('=') to it.substringAfter('=').replace("%20", " ") }

    private fun listPage(query: Map<String, String>): JsonObject {
        val pool = if (query["feed"] == "popular") titles.reversed() else titles
        val text = query["q"]
        val tag = query["tag"]
        val matching =
            pool
                .filter { text == null || it.name.contains(text, ignoreCase = true) }
                .filter { tag == null || it.genres.any { genre -> genre.equals(tag, ignoreCase = true) } }
        val page = query["page"]?.toInt() ?: 1
        return buildJsonObject {
            putJsonArray("items") {
                matching.drop((page - 1) * perPage).take(perPage).forEach { add(item(it)) }
            }
            put("hasMore", matching.size > page * perPage)
        }
    }

    private fun item(title: FlowTitle): JsonObject =
        buildJsonObject {
            put("id", title.id)
            put("name", title.name)
            put("cover", "$cdn/covers/${title.id}.jpg")
            putJsonArray("genres") { title.genres.forEach { add(it) } }
            put("chapterCount", title.chapters.size)
            title.age?.let { put("age", it) }
        }

    private fun detailsPage(id: String): String {
        val title = titles.first { it.id == id }
        val genres = title.genres.joinToString("") { "<li>$it</li>" }
        val age = title.age?.let { """<meta class="age" content="$it">""" }.orEmpty()
        return """
            <html><head>$age</head><body>
              <h1 class="title"> ${title.name} </h1>
              <span class="author">An Author</span>
              <p class="summary">A story &amp; its hero.</p>
              <img class="cover" src="$cdn/covers/${title.id}.jpg">
              <ul class="genres">$genres</ul>
            </body></html>
            """.trimIndent()
    }

    private fun chapterList(id: String): JsonArray =
        buildJsonArray {
            titles.first { it.id == id }.chapters.forEach { chapter ->
                add(
                    buildJsonObject {
                        put("id", chapter.id)
                        put("name", chapter.name)
                        put("number", chapter.number)
                        chapter.time?.let { put("time", it) }
                        chapter.group?.let { put("group", it) }
                    },
                )
            }
        }

    private fun pages(chapterId: String): JsonObject =
        buildJsonObject {
            putJsonArray("pages") {
                add("$cdn/$chapterId/1.jpg")
                add("$cdn/$chapterId/2.jpg")
            }
            put("referer", "https://flow.example/")
        }

    private fun json(body: JsonElement) = FakeHttpTransport.ok(body.toString(), headers = mapOf("content-type" to "application/json"))

    private fun html(body: String) = FakeHttpTransport.ok(body, headers = mapOf("content-type" to "text/html; charset=utf-8"))
}
