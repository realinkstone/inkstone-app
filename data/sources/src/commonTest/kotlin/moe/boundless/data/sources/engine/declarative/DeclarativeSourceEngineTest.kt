package moe.boundless.data.sources.engine.declarative

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.sources.engine.HostAccess
import moe.boundless.data.sources.engine.HostServices
import moe.boundless.data.sources.engine.SourceEngineSpec
import moe.boundless.data.sources.fakes.FakeBrowserVerifier
import moe.boundless.data.sources.fakes.FakeHostPolicy
import moe.boundless.data.sources.fakes.FakeImageDescrambler
import moe.boundless.data.sources.fakes.FakeRateLanes
import moe.boundless.data.sources.fakes.FakeSourceHttpClient
import moe.boundless.data.sources.fakes.FakeSourceStateStore
import moe.boundless.data.sources.fakes.FakeWebViewScripts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** A source written as data, on a made up site with canned pages: what it asks for and what it hands the app, through the real request handler. */
class DeclarativeSourceEngineTest {
    private val searchHtml =
        """
        <div class="card"><a href="/manga/one"><img data-src="/c/one.jpg"><span class="t"> One </span></a></div>
        <div class="card"><a href="/manga/two"><img data-src="https://cdn.example.com/two.jpg"><span class="t">Two</span></a></div>
        <a class="next" href="?page=2">next</a>
        """.trimIndent()

    private val detailsHtml =
        """
        <h1 class="name">One</h1><img class="cover" src="/c/one.jpg"><p class="desc">About one.</p>
        <a class="genre">Action</a><a class="genre">Drama</a><span class="status">Completed</span>
        """.trimIndent()

    private val chaptersHtml =
        """
        <ul class="chapters"><li><a href="/manga/one/ch-12">Chapter 12: The end</a><time datetime="2026-11-20T10:00:00Z"></time></li>
        <li><a href="/manga/one/ch-11.5">Chapter 11.5</a><time datetime="2026-11-13T10:00:00Z"></time></li></ul>
        """.trimIndent()

    private val pagesHtml = """<div class="reader"><img data-src="/p/1.webp"><img src="https://cdn.example.com/p/2.webp"></div>"""

    private val specText =
        """
        {
          "format": "boundless-declarative/1",
          "baseUrl": "https://site.example.com",
          "headers": { "Referer": "https://site.example.com/" },
          "feeds": [ { "id": "popular", "title": "Popular", "request": "{baseUrl}/popular?page={page}",
                       "items": ".card", "fields": { "mangaId": "a@href", "title": ".t", "image": "img@data-src" } } ],
          "search": { "request": "{baseUrl}/search?q={query:url}&page={page}", "items": ".card", "hasNext": "a.next@href",
                      "fields": { "mangaId": "a@href", "title": ".t", "image": "img@data-src | absolute" } },
          "details": { "request": "{id}", "fields": { "title": "h1.name", "image": ".cover@src", "desc": ".desc",
                                                      "tags": ".genre", "status": ".status", "completed": ".status" } },
          "chapters": { "request": "{id}/chapters", "items": ".chapters li",
                        "fields": { "id": "a@href", "name": "a", "time": "time@datetime | iso" } },
          "pages": { "request": "{chapterId}", "items": ".reader img", "fields": { "url": "@data-src || @src" } }
        }
        """.trimIndent()

    private val http =
        FakeSourceHttpClient { request ->
            val url = request.url
            when {
                "/search" in url || "/popular" in url -> FakeSourceHttpClient.ok(searchHtml)
                url.endsWith("/chapters") -> FakeSourceHttpClient.ok(chaptersHtml)
                url.endsWith("/manga/one") -> FakeSourceHttpClient.ok(detailsHtml)
                url.contains("/ch-") -> FakeSourceHttpClient.ok(pagesHtml)
                else -> FakeSourceHttpClient.ok("nothing", status = 404)
            }
        }
    private val policy = FakeHostPolicy { _, host -> if (host == "site.example.com") HostAccess.Allowed else HostAccess.HostNotAllowed }
    private val services =
        HostServices(
            http,
            FakeRateLanes(),
            FakeSourceStateStore(),
            FakeImageDescrambler(),
            FakeWebViewScripts(),
            FakeBrowserVerifier(),
            policy,
            InMemoryErrorLog(),
        )

    private suspend fun engine(text: String = specText) =
        assertIs<Outcome.Success<*>>(DeclarativeEngineLoader(services).load(SourceEngineSpec("decl", "Decl", text, emptyMap())))
            .value
            .let { it as moe.boundless.data.sources.engine.SourceEngine }

    private suspend fun ok(
        method: String,
        vararg args: JsonElement?,
    ): JsonElement? = assertIs<Outcome.Success<JsonElement?>>(engine().call(method, args.toList())).value

    @Test
    fun `a search asks the templated address with the query made safe and reads the cards`() =
        runTest {
            val e = engine()
            val result =
                assertIs<Outcome.Success<JsonElement?>>(
                    e.call("getSearchResults", listOf(buildJsonObject { put("title", "a b&c") }, null)),
                ).value!!.jsonObject

            assertEquals("https://site.example.com/search?q=a%20b%26c&page=1", http.requests.single().url)
            val results = result["results"]!!.jsonArray
            assertEquals(2, results.size)
            assertEquals("https://site.example.com/manga/one", results[0].jsonObject["mangaId"]!!.jsonPrimitive.content)
            assertEquals("One", results[0].jsonObject["title"]!!.jsonPrimitive.content)
            assertEquals("https://site.example.com/c/one.jpg", results[0].jsonObject["image"]!!.jsonPrimitive.content)
            assertEquals("https://cdn.example.com/two.jpg", results[1].jsonObject["image"]!!.jsonPrimitive.content)
        }

    @Test
    fun `a next page marker moves the paging state to the next page and its absence ends the list`() =
        runTest {
            val e = engine()
            val first =
                assertIs<Outcome.Success<JsonElement?>>(
                    e.call(
                        "getSearchResults",
                        listOf(
                            buildJsonObject {
                                put("title", "x")
                            },
                            null,
                        ),
                    ),
                ).value!!.jsonObject
            assertEquals(
                2,
                first["metadata"]!!
                    .jsonObject["page"]!!
                    .jsonPrimitive.content
                    .toInt(),
            )

            val second =
                assertIs<Outcome.Success<JsonElement?>>(
                    e.call(
                        "getSearchResults",
                        listOf(
                            buildJsonObject {
                                put("title", "x")
                            },
                            first["metadata"],
                        ),
                    ),
                ).value!!.jsonObject
            assertEquals("https://site.example.com/search?q=x&page=2", http.requests.last().url)
            assertEquals(
                3,
                second["metadata"]!!
                    .jsonObject["page"]!!
                    .jsonPrimitive.content
                    .toInt(),
            )
        }

    @Test
    fun `no search text browses the feed that was asked for`() =
        runTest {
            val result = engine().call("getSearchResults", listOf(buildJsonObject { put("feed", "popular") }, null))

            assertIs<Outcome.Success<JsonElement?>>(result)
            assertEquals("https://site.example.com/popular?page=1", http.requests.single().url)
        }

    @Test
    fun `details read the title the cover the tags and the completed state`() =
        runTest {
            val info = ok("getMangaDetails", JsonPrimitive("https://site.example.com/manga/one"))!!.jsonObject["mangaInfo"]!!.jsonObject

            assertEquals("One", info["title"]!!.jsonPrimitive.content)
            assertEquals("https://site.example.com/c/one.jpg", info["image"]!!.jsonPrimitive.content)
            assertEquals("About one.", info["desc"]!!.jsonPrimitive.content)
            assertEquals(listOf("Action", "Drama"), info["tags"]!!.jsonArray.map { it.jsonPrimitive.content })
            assertEquals("true", info["completed"]!!.jsonPrimitive.content)
        }

    @Test
    fun `chapters read their address name number and release time`() =
        runTest {
            val list = ok("getChapters", JsonPrimitive("https://site.example.com/manga/one"))!!.jsonArray

            assertEquals("https://site.example.com/manga/one/chapters", http.requests.single().url)
            assertEquals(2, list.size)
            assertEquals("https://site.example.com/manga/one/ch-12", list[0].jsonObject["id"]!!.jsonPrimitive.content)
            assertEquals("Chapter 12: The end", list[0].jsonObject["name"]!!.jsonPrimitive.content)
            assertEquals(
                12.0,
                list[0]
                    .jsonObject["number"]!!
                    .jsonPrimitive.content
                    .toDouble(),
            )
            assertEquals(
                11.5,
                list[1]
                    .jsonObject["number"]!!
                    .jsonPrimitive.content
                    .toDouble(),
            )
            assertEquals(
                1_795_168_800_000.0,
                list[0]
                    .jsonObject["time"]!!
                    .jsonPrimitive.content
                    .toDouble(),
            )
        }

    @Test
    fun `pages are read from the first way that finds an address and the referer is the site's`() =
        runTest {
            val content =
                ok(
                    "getChapterDetails",
                    JsonPrimitive("m"),
                    JsonPrimitive("https://site.example.com/manga/one/ch-12"),
                )!!.jsonObject

            assertEquals(
                listOf("https://site.example.com/p/1.webp", "https://cdn.example.com/p/2.webp"),
                content["pages"]!!.jsonArray.map { it.jsonPrimitive.content },
            )
            assertEquals("https://site.example.com/", content["referer"]!!.jsonPrimitive.content)
            assertEquals("https://site.example.com/", http.requests.single().headers["Referer"])
        }

    @Test
    fun `a request to a host the source may not reach is blocked before it is sent`() =
        runTest {
            val text = specText.replace("https://site.example.com\",\n  \"headers\"", "https://other.example.org\",\n  \"headers\"")
            val result = engine(text).call("getSearchResults", listOf(buildJsonObject { put("title", "x") }, null))

            assertIs<AppError.Blocked>(assertIs<Outcome.Failure>(result).error)
            assertEquals(emptyList(), http.requests)
        }

    @Test
    fun `a status that is not success is an http failure and a missing page says so`() =
        runTest {
            val result = engine().call("getMangaDetails", listOf(JsonPrimitive("https://site.example.com/missing")))

            val error = assertIs<AppError.Http>(assertIs<Outcome.Failure>(result).error)
            assertEquals(404, error.status)
        }

    @Test
    fun `a method the format does not have is not implemented and a closed engine is gone`() =
        runTest {
            val e = engine()
            assertTrue(e.hasMethod("getChapters"))
            assertEquals(false, e.hasMethod("getSearchTags"))
            assertIs<AppError.Source>(assertIs<Outcome.Failure>(e.call("getSomethingElse", emptyList())).error)

            e.close()

            assertIs<AppError.NotFound>(assertIs<Outcome.Failure>(e.call("getChapters", listOf(JsonPrimitive("x")))).error)
        }

    @Test
    fun `a source file that is missing a part fails to load with the reason`() =
        runTest {
            val loaded =
                DeclarativeEngineLoader(
                    services,
                ).load(SourceEngineSpec("d", "D", specText.replace("\"pages\"", "\"pagez\""), emptyMap()))

            val error = assertIs<Outcome.Failure>(loaded).error
            assertTrue(error.message.contains("pages"), error.message)
            assertIs<Outcome.Failure>(DeclarativeEngineLoader(services).load(SourceEngineSpec("d", "D", "not json", emptyMap())))
        }

    @Test
    fun `only a file that names the format counts as one and a script does not`() {
        assertTrue(DeclarativeSpec.looksDeclarative(specText))
        assertEquals(false, DeclarativeSpec.looksDeclarative("class Source { }"))
        assertEquals(false, DeclarativeSpec.looksDeclarative("""{"name": "not it"}"""))
    }

    @Test
    fun `a json answer is read by paths`() =
        runTest {
            val jsonSpec =
                """
                {
                  "format": "boundless-declarative/1", "baseUrl": "https://site.example.com",
                  "search": { "request": "{baseUrl}/api/search?q={query:url}", "type": "json", "items": "data.items",
                              "fields": { "mangaId": "slug", "title": "name", "image": "cover.url", "tags": "genres" } },
                  "details": { "request": "{baseUrl}/api/{id}", "type": "json", "fields": { "title": "data.name" } },
                  "chapters": { "request": "{baseUrl}/api/{id}/c", "type": "json", "items": "data", "fields": { "id": "id", "name": "title" } },
                  "pages": { "request": "{baseUrl}/api/c/{chapterId}", "type": "json", "items": "data.pages", "fields": { "url": "" } }
                }
                """.trimIndent()
            val jsonHttp =
                FakeSourceHttpClient {
                    FakeSourceHttpClient.ok(
                        """{"data":{"items":[{"slug":"a-b","name":"A B","cover":{"url":"/c.jpg"},"genres":["X","Y"]}]}}""",
                    )
                }
            val jsonServices =
                HostServices(
                    jsonHttp,
                    FakeRateLanes(),
                    FakeSourceStateStore(),
                    FakeImageDescrambler(),
                    FakeWebViewScripts(),
                    FakeBrowserVerifier(),
                    policy,
                    InMemoryErrorLog(),
                )
            val e = (DeclarativeEngineLoader(jsonServices).load(SourceEngineSpec("j", "J", jsonSpec, emptyMap())) as Outcome.Success).value

            val result =
                (
                    e.call(
                        "getSearchResults",
                        listOf(buildJsonObject { put("title", "ab") }, null),
                    ) as Outcome.Success
                ).value!!.jsonObject
            val first = result["results"]!!.jsonArray.single().jsonObject

            assertEquals("https://site.example.com/a-b", first["mangaId"]!!.jsonPrimitive.content)
            assertEquals("A B", first["title"]!!.jsonPrimitive.content)
            assertEquals("https://site.example.com/c.jpg", first["image"]!!.jsonPrimitive.content)
            assertEquals(listOf("X", "Y"), first["tags"]!!.jsonArray.map { it.jsonPrimitive.content })
        }
}
