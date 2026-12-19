package moe.boundless.data.sources.integration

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
import moe.boundless.data.sources.runtime.SourceClient

/**
 * A source written the way repositories publish them, and the site it reads. It lists a feed with paging, filters by text
 * and genre, reads a details page with cheerio, lists chapters, returns pages with a referer, takes a token from its
 * settings and remembers the last chapter it served in its state.
 */
internal object SampleSource {
    const val ID = "sample"
    const val API = "https://api.sample.example"
    const val CDN = "https://cdn.sample.example"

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
            const response = await this.requests.schedule({ url: 'https://api.sample.example' + path, headers: headers });
            if (response.status !== 200) throw new Error('Sample answered HTTP ' + response.status);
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
              })),
              metadata: body.hasMore ? { page: page + 1 } : undefined,
            };
          }

          async getMangaDetails(mangaId) {
            const page = cheerio.load(await this.call('/series/' + mangaId + '/page', 'text/html'));
            return {
              mangaInfo: {
                title: page('h1.title').text().trim(),
                summary: page('p.summary').text().trim(),
                image: page('img.cover').attr('src'),
                author: page('span.author').text().trim(),
                tags: page('ul.genres li').map((i, el) => page(el).text()).get(),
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
        PublishedSource(
            id = ID,
            code = code,
            name = "Sample Source",
            hosts = listOf("api.sample.example"),
            settingsSchema = tokenSetting,
        )

    private class Series(
        val id: String,
        val name: String,
        val genres: List<String>,
        val chapterCount: Int,
        val author: String,
    )

    private val series =
        listOf(
            Series("berserk", "Berserk", listOf("Action", "Drama"), 3, "Kentaro Miura"),
            Series("vagabond", "Vagabond", listOf("Action", "Drama"), 2, "Takehiko Inoue"),
            Series("monster", "Monster", listOf("Drama"), 1, "Naoki Urasawa"),
        )

    private const val PER_PAGE = 2

    /** Registers the site on [network]. */
    fun serve(network: FakeNetwork) = network.route("$API/") { request -> respond(request) }

    /** What the site answers to one request. */
    fun respond(request: TransportRequest): Outcome<TransportResponse> {
        val path = request.url.removePrefix(API)
        return when {
            path.startsWith("/series?") -> json(listPage(query(path)))
            path.endsWith("/page") -> html(detailsPage(path.substringAfter("/series/").substringBefore("/")))
            path.endsWith("/chapters") -> json(chapterList())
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
        val pool = if (query["feed"] == "popular") listOf(series[1], series[0], series[2]) else series
        val text = query["q"]
        val tag = query["tag"]
        val matching =
            pool
                .filter { text == null || it.name.contains(text, ignoreCase = true) }
                .filter { tag == null || it.genres.any { genre -> genre.equals(tag, ignoreCase = true) } }
        val page = query["page"]?.toInt() ?: 1
        return buildJsonObject {
            putJsonArray("items") {
                matching.drop((page - 1) * PER_PAGE).take(PER_PAGE).forEach { add(item(it)) }
            }
            put("hasMore", matching.size > page * PER_PAGE)
        }
    }

    private fun item(entry: Series): JsonObject =
        buildJsonObject {
            put("id", entry.id)
            put("name", entry.name)
            put("cover", "$CDN/covers/${entry.id}.jpg")
            putJsonArray("genres") { entry.genres.forEach { add(it) } }
            put("chapterCount", entry.chapterCount)
        }

    private fun detailsPage(id: String): String {
        val entry = series.first { it.id == id }
        val genres = entry.genres.joinToString("") { "<li>$it</li>" }
        return """
            <html><body>
              <h1 class="title"> ${entry.name} </h1>
              <span class="author">${entry.author}</span>
              <p class="summary">A mercenary &amp; his sword.</p>
              <img class="cover" src="$CDN/covers/${entry.id}.jpg">
              <ul class="genres">$genres</ul>
            </body></html>
            """.trimIndent()
    }

    private fun chapterList(): JsonArray =
        buildJsonArray {
            for (number in 3 downTo 1) {
                add(
                    buildJsonObject {
                        put("id", "c$number")
                        put("name", "Chapter $number")
                        put("number", number)
                        put("time", 1_700_000_000_000L + number * 100_000L)
                        if (number == 3) put("group", "Guts Scans")
                    },
                )
            }
        }

    private fun pages(chapterId: String): JsonObject =
        buildJsonObject {
            putJsonArray("pages") {
                add("$CDN/$chapterId/1.jpg")
                add("$CDN/$chapterId/2.jpg")
            }
            put("referer", "https://sample.example/")
        }

    private fun json(body: JsonElement) = FakeHttpTransport.ok(body.toString(), headers = mapOf("content-type" to "application/json"))

    private fun html(body: String) = FakeHttpTransport.ok(body, headers = mapOf("content-type" to "text/html; charset=utf-8"))

    /** The same site, one version later: it renames the first feed, so a test can tell which code answered. */
    val updatedCode: String = code.replace("name: 'Recent'", "name: 'Latest'")
}

/** Serves the sample site, publishes the sample source and installs it, then hands back its client. */
internal suspend fun IntegrationEnv.installSample(): SourceClient {
    SampleSource.serve(network)
    install(SampleSource.published)
    return client(SampleSource.ID)
}

/** The value of a header, whatever the case its name was sent in. */
internal fun TransportRequest.header(name: String): String? = headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
