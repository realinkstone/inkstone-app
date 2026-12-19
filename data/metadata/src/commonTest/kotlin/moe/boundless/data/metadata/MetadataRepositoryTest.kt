package moe.boundless.data.metadata

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.testing.FakeClock
import moe.boundless.core.testing.FakeHttpTransport
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

private const val SEARCH =
    """{"data":[
  {"id":1,"title":"Solo Leveling: Ragnarok","titles":[{"title":"SL Ragnarok","language":"en"}]},
  {"id":2,"state":"merged","merged_with":3,"title":"Only I Level Up"},
  {"id":3,"title":"Solo Leveling","native_title":"나 혼자만 레벨업","titles":[{"title":"Only I Level Up"}]}
]}"""

private const val SERIES =
    """{"data":{"id":3,"title":"Solo Leveling","native_title":"나 혼자만 레벨업","romanized_title":"Na Honjaman Level-up",
  "titles":[{"title":"Only I Level Up","language":"en"}],"type":"manhwa","status":"finished","original_language":"ko",
  "content_rating":"suggestive","description":"A hunter rises.","published":{"start_date":"2018-03-04","end_date":"2021-12-27"},
  "total_chapters":200,"final_volume":14,"is_licensed":true,"rating":84.6,"rating_count":1200,"popularity":{"global":{"current":12}},
  "canonical_url":"https://mangabaka.org/3","authors":["Chugong"],"artists":["Dubu"],
  "publishers":[{"name":"Kakao"},{"name":"Yen Press"}],
  "tags":[{"name":"Action","is_genre":true},{"name":"Dungeon","is_genre":false},{"name":"Twist","is_genre":true,"is_spoiler":true}],
  "source":{"anilist":{"rating_normalized":81.4},"my_anime_list":{"rating":8.77},"kitsu":{"rating_normalized":0}},
  "links":[{"type":"webplatform","name":"Tapas","url":"https://tapas.io/x"},{"type":"piracy","name":"No","url":"https://bad"},
           {"type":"retailer","name_display":"Yen","url":"https://yen"}]}}"""

private const val ANILIST_NONE = """{"data":{"Page":{"media":[]}}}"""

private const val ANILIST_SEARCH =
    """{"data":{"Page":{"media":[{"id":105398,"title":{"romaji":"Na Honjaman Level-Up","english":"Solo Leveling"},""" +
        """"synonyms":["Only I Level Up"]}]}}}"""

private const val ANILIST_MEDIA =
    """{"data":{"Media":{"id":105398,"siteUrl":"https://anilist.co/manga/105398","title":{"romaji":"Na Honjaman Level-Up","english":"Solo Leveling"},
  "averageScore":87,"chapters":200,"volumes":14,"bannerImage":"https://img/banner.jpg",
  "rankings":[{"rank":3,"allTime":true,"context":"highest rated manga"},{"rank":1,"allTime":false,"context":"popular"}],
  "tags":[{"name":"Action","rank":90},{"name":"Gods","rank":60,"isGeneralSpoiler":true},{"name":"Dungeon","rank":80}],
  "externalLinks":[{"site":"Tapas","url":"https://tapas.io/y","type":"STREAMING"},{"site":"Twitter","url":"https://t","type":"SOCIAL"},{"site":"Yen","url":"https://yen/info","type":"INFO"}],
  "staff":{"edges":[{"role":"Story","node":{"name":{"full":"Chugong"}}}]},
  "characters":{"edges":[{"role":"MAIN","node":{"name":{"full":"Sung Jinwoo"}}}]}}}}"""

class MetadataRepositoryTest {
    private fun repository(
        handler: (String) -> Outcome<moe.boundless.core.network.TransportResponse>,
    ): Pair<FakeHttpTransport, DefaultMetadataRepository> {
        val transport = FakeHttpTransport { request -> handler(request.url) }
        return transport to DefaultMetadataRepository(MangaBakaApi(transport, "Test/1.0"), AniListApi(transport, "Test/1.0"), FakeClock())
    }

    private fun server(url: String) =
        when {
            "graphql.anilist.co" in url -> {
                FakeHttpTransport.ok(ANILIST_NONE)
            }

            "/v1/series/search" in url && "q=Totally" in url -> {
                FakeHttpTransport.ok("""{"data":[]}""")
            }

            "/v1/series/search" in url -> {
                FakeHttpTransport.ok(SEARCH)
            }

            url.endsWith("/v1/series/3") -> {
                FakeHttpTransport.ok(SERIES)
            }

            url.contains("/v1/series/3/relationships") -> {
                FakeHttpTransport.ok(
                    """{"data":[{"relation_type":"spin_off","series":{"id":1,"title":"Ragnarok","type":"manhwa",""" +
                        """"cover":{"x250":"https://img.test/ragnarok.jpg"},"published":{"start_date":"2021-01-01"}}},""" +
                        """{"relation_type":"sequel"}]}""",
                )
            }

            url.contains("/v2/series/3/readers-also-like") -> {
                FakeHttpTransport.ok(
                    """{"data":[{"shared_users":420,"series":{"id":8,"title":"타워 오브 갓","romanized_title":"Tower of God",""" +
                        """"cover":{"x250":{"x1":"https://img.test/tog.jpg"}}}}]}""",
                )
            }

            else -> {
                FakeHttpTransport.ok("", 404)
            }
        }

    @Test
    fun `a title is found by an exact name and its record is read in full`() =
        runTest {
            val (transport, repo) = repository(::server)

            val record = (repo.forSeries(listOf("Solo Leveling"), novel = false) as Outcome.Success).value!!

            assertEquals(3, record.id)
            assertEquals("Solo Leveling", record.title)
            assertEquals("Manhwa", record.type)
            assertEquals("Completed", record.status)
            assertEquals("KO", record.originalLanguage)
            assertEquals("2018-03-04", record.startDate)
            assertEquals(200, record.totalChapters)
            assertEquals(14, record.totalVolumes)
            assertEquals(true, record.licensedInEnglish)
            assertEquals(listOf("Kakao", "Yen Press"), record.publishers)
            assertEquals(listOf("Chugong"), record.authors)
            assertEquals(listOf("Dubu"), record.artists)
            assertEquals(12, record.popularityRank)
            assertEquals("A hunter rises.", record.synopsis)
            assertEquals(listOf("Action"), record.genres, "a spoiler tag and a non genre tag are not genres")
            assertEquals(listOf("MangaBaka", "AniList", "MyAnimeList"), record.scores.map { it.site })
            assertEquals(
                "85",
                record.scores
                    .first()
                    .display
                    .let { (record.scores.first().value + 0.4).toInt().toString() },
            )
            assertEquals("8.77", record.scores.last().display)
            assertEquals(
                listOf("read" to "Tapas", "buy" to "Yen"),
                record.links.map { it.kind to it.label },
                "piracy links are never shown",
            )
            assertTrue(
                transport.requests
                    .first()
                    .url
                    .contains("type_not=novel"),
            )
            assertEquals("Test/1.0", transport.requests.first().headers["User-Agent"])
        }

    @Test
    fun `the record carries its relations and what its readers also like`() =
        runTest {
            val (_, repo) = repository(::server)

            val record = (repo.forSeries(listOf("Solo Leveling"), false) as Outcome.Success).value!!

            assertEquals(
                listOf(RelatedSeries(1, "Ragnarok", "Manhwa", "2021", "Spin-off", null, "https://img.test/ragnarok.jpg")),
                record.relations,
            )
            assertEquals(listOf(RelatedSeries(8, "Tower of God", null, null, null, 420, "https://img.test/tog.jpg")), record.alsoLike)
        }

    @Test
    fun `a record is still returned when relations cannot be read`() =
        runTest {
            val (_, repo) =
                repository { url ->
                    if ("relationships" in url ||
                        "readers-also-like" in url
                    ) {
                        FakeHttpTransport.ok("{}", 500)
                    } else {
                        server(url)
                    }
                }

            val record = (repo.forSeries(listOf("Solo Leveling"), false) as Outcome.Success).value!!

            assertEquals(emptyList(), record.relations)
            assertEquals(emptyList(), record.alsoLike)
        }

    @Test
    fun `AniList is merged over MangaBaka with its score and rankings and new tags and people and links and banner`() =
        runTest {
            val transport =
                FakeHttpTransport { request ->
                    when {
                        "graphql.anilist.co" in request.url && "Page(perPage" in request.body.orEmpty() -> {
                            FakeHttpTransport.ok(
                                ANILIST_SEARCH,
                            )
                        }

                        "graphql.anilist.co" in request.url -> {
                            FakeHttpTransport.ok(ANILIST_MEDIA)
                        }

                        else -> {
                            server(request.url)
                        }
                    }
                }
            val repo = DefaultMetadataRepository(MangaBakaApi(transport, "T"), AniListApi(transport, "T"), FakeClock())

            val record = (repo.forSeries(listOf("Solo Leveling"), false) as Outcome.Success).value!!

            assertEquals(listOf("MangaBaka", "AniList"), record.sources)
            assertEquals("87", record.scores.first { it.site == "AniList" }.display, "its own score replaces the relayed one")
            assertEquals(listOf("#3 Highest rated manga (all time)"), record.rankings)
            assertEquals(
                listOf("Action", "Dungeon", "Gods"),
                record.tags
                    .map { it.name }
                    .filter { it in setOf("Action", "Dungeon", "Gods") }
                    .sorted(),
            )
            assertEquals(1, record.tags.count { it.name == "Action" }, "a tag both know is kept once")
            assertEquals(listOf(MetaPerson("Chugong", "Story")), record.staff)
            assertEquals(listOf(MetaPerson("Sung Jinwoo", "Main")), record.characters)
            assertEquals("https://img/banner.jpg", record.bannerUrl)
            assertTrue(record.links.any { it.url == "https://yen/info" && it.kind == "info" })
            assertTrue(record.links.none { it.url == "https://t" }, "social links are never shown")
        }

    @Test
    fun `a title only AniList knows is read from AniList alone`() =
        runTest {
            val transport =
                FakeHttpTransport { request ->
                    when {
                        "graphql.anilist.co" in request.url && "Page(perPage" in request.body.orEmpty() -> {
                            FakeHttpTransport.ok(
                                ANILIST_SEARCH,
                            )
                        }

                        "graphql.anilist.co" in request.url -> {
                            FakeHttpTransport.ok(ANILIST_MEDIA)
                        }

                        else -> {
                            FakeHttpTransport.ok("""{"data":[]}""")
                        }
                    }
                }
            val repo = DefaultMetadataRepository(MangaBakaApi(transport, "T"), AniListApi(transport, "T"), FakeClock())

            val record = (repo.forSeries(listOf("Solo Leveling"), false) as Outcome.Success).value!!

            assertEquals(listOf("AniList"), record.sources)
            assertEquals("AniList", record.provider)
            assertEquals(105398, record.id)
        }

    @Test
    fun `a failing AniList leaves the MangaBaka record whole`() =
        runTest {
            val transport =
                FakeHttpTransport { request ->
                    if ("graphql.anilist.co" in
                        request.url
                    ) {
                        FakeHttpTransport.ok("{}", 500)
                    } else {
                        server(request.url)
                    }
                }
            val repo = DefaultMetadataRepository(MangaBakaApi(transport, "T"), AniListApi(transport, "T"), FakeClock())

            val record = (repo.forSeries(listOf("Solo Leveling"), false) as Outcome.Success).value!!

            assertEquals(listOf("MangaBaka"), record.sources)
        }

    @Test
    fun `AniList is asked for a novel among novels only and for a comic without them`() =
        runTest {
            val (transport, repo) = repository(::server)

            repo.forSeries(listOf("Solo Leveling"), novel = true)
            repo.forSeries(listOf("Solo Leveling Again"), novel = false)

            val queries = transport.requests.filter { "graphql.anilist.co" in it.url }.map { it.body.orEmpty() }
            assertTrue(queries.any { "format_in:[NOVEL]" in it })
            assertTrue(queries.any { "format_not_in:[NOVEL]" in it })
        }

    @Test
    fun `a status that says hiatus and the reader breakdown are read from AniList`() {
        val body =
            Json.parseToJsonElement(
                """{"data":{"Media":{"id":1,"title":{"english":"X"},"status":"HIATUS","favourites":4200,"popularity":90000,
  "stats":{"scoreDistribution":[{"score":90,"amount":5},{"score":10,"amount":1}],
           "statusDistribution":[{"status":"CURRENT","amount":10},{"status":"PLANNING","amount":30},{"status":"DROPPED","amount":0}]}}}}""",
            ) as JsonObject

        val record = parseAniListMedia(body)!!

        assertEquals("On hiatus", record.status)
        assertEquals(4200, record.favourites)
        assertEquals(90_000, record.readers)
        assertEquals(listOf("10", "90"), record.scoreDistribution.map { it.label })
        assertEquals(listOf("Planning", "Reading"), record.listDistribution.map { it.label })
    }

    @Test
    fun `only http and https links are kept from both databases`() {
        val anilist =
            Json.parseToJsonElement(
                """{"data":{"Media":{"id":1,"title":{"english":"X"},"externalLinks":[
  {"type":"INFO","site":"A","url":"javascript:alert(1)"},{"type":"INFO","site":"B","url":"file:///etc/hosts"},
  {"type":"STREAMING","site":"C","url":"boundless://settings"},{"type":"INFO","site":"D","url":"HTTPS://ok.example/x"}]}}}""",
            ) as JsonObject
        assertEquals(listOf("D"), parseAniListMedia(anilist)!!.links.map { it.label })
        assertEquals("https://a.b/c", webLinkOrNull(" https://a.b/c "))
        assertNull(webLinkOrNull("https://"))
        assertNull(webLinkOrNull("ftp://a.b"))
        assertNull(webLinkOrNull("//a.b"))
    }

    @Test
    fun `either database saying the title is stalled wins over the other saying ongoing`() {
        val base = parseSeries(Json.parseToJsonElement(SERIES) as JsonObject)!!.copy(status = "Ongoing")
        val hiatus =
            parseAniListMedia(
                Json.parseToJsonElement("""{"data":{"Media":{"id":1,"title":{"english":"X"},"status":"HIATUS"}}}""") as JsonObject,
            )!!
        val finished =
            parseAniListMedia(
                Json.parseToJsonElement("""{"data":{"Media":{"id":1,"title":{"english":"X"},"status":"FINISHED"}}}""") as JsonObject,
            )!!

        assertEquals("On hiatus", base.mergedWith(hiatus).status)
        assertEquals("Ongoing", base.mergedWith(finished).status)
        assertEquals("On hiatus", base.mergedWith(hiatus).trackerStatus)
    }

    @Test
    fun `punctuation and case do not matter but a different name does`() =
        runTest {
            val (_, repo) = repository(::server)

            assertEquals(3, ((repo.forSeries(listOf("only i level up!"), false) as Outcome.Success).value)?.id)
            assertNull((repo.forSeries(listOf("Solo Leveling Ragnarok Extra"), false) as Outcome.Success).value)
        }

    @Test
    fun `another name the source gave is tried when the first finds nothing`() =
        runTest {
            val (transport, repo) = repository(::server)

            val record = (repo.forSeries(listOf("Totally Different", "Solo Leveling"), false) as Outcome.Success).value

            assertEquals(3, record?.id)
            assertEquals(2, transport.requests.count { "/v1/series/search" in it.url })
        }

    @Test
    fun `a merged series is read under the id it became`() =
        runTest {
            val (transport, repo) = repository(::server)

            repo.forSeries(listOf("Only I Level Up"), false)

            assertTrue(transport.requests.any { it.url.endsWith("/v1/series/3") })
        }

    @Test
    fun `novels are asked for as novels`() =
        runTest {
            val (transport, repo) = repository(::server)

            repo.forSeries(listOf("Solo Leveling"), novel = true)

            assertTrue(
                transport.requests
                    .first()
                    .url
                    .contains("type=novel"),
            )
        }

    @Test
    fun `an answer is kept for an hour even when it is none`() =
        runTest {
            val (transport, repo) = repository(::server)

            repo.forSeries(listOf("Nothing Like It"), false)
            repo.forSeries(listOf("nothing like it"), false)

            assertEquals(2, transport.requests.size, "one search in each database, and none the second time")
        }

    @Test
    fun `a failure is not kept and says what went wrong`() =
        runTest {
            var up = false
            val (_, repo) = repository { if (up) server(it) else FakeHttpTransport.ok("{}", 503) }

            val down = repo.forSeries(listOf("Solo Leveling"), false)
            up = true
            val back = repo.forSeries(listOf("Solo Leveling"), false)

            assertIs<AppError.Http>((down as Outcome.Failure).error)
            assertEquals(3, (back as Outcome.Success).value?.id)
        }

    @Test
    fun `no network is a network failure`() =
        runTest {
            val (_, repo) = repository { FakeHttpTransport.unreachable("offline") }

            assertEquals(AppError.Network("offline"), (repo.forSeries(listOf("x"), false) as Outcome.Failure).error)
        }

    @Test
    fun `an empty title asks nothing`() =
        runTest {
            val (transport, repo) = repository(::server)

            assertNull((repo.forSeries(listOf("  ", ""), false) as Outcome.Success).value)
            assertTrue(transport.requests.isEmpty())
        }

    @Test
    fun `a series with no usable name is no record`() {
        assertNull(
            parseSeries(
                kotlinx.serialization.json.Json
                    .parseToJsonElement("""{"data":{"id":9}}""") as kotlinx.serialization.json.JsonObject,
            ),
        )
    }

    @Test
    fun `a query that is close to a work finds every name it goes by`() =
        runTest {
            val (_, repo) =
                repository { url ->
                    when {
                        "graphql.anilist.co" in url -> {
                            FakeHttpTransport.ok(
                                """{"data":{"Page":{"media":[{"id":87262,"title":{"romaji":"Re:Zero kara Hajimeru Isekai Seikatsu Ex",""" +
                                    """"english":"Re:ZERO -Starting Life in Another World- Ex","native":"Re:ゼロから始める異世界生活Ex"},""" +
                                    """"synonyms":["Re:Zero EX"]}]}}}""",
                            )
                        }

                        else -> {
                            FakeHttpTransport.ok("""{"data":[]}""")
                        }
                    }
                }

            val names = (repo.namesFor("Re:Zero Ex", novel = true) as Outcome.Success).value

            assertTrue(names!!.contains("Re:Zero kara Hajimeru Isekai Seikatsu Ex"))
            assertTrue(names.contains("Re:ZERO -Starting Life in Another World- Ex"))
        }

    @Test
    fun `a query that is close to no work finds no names`() =
        runTest {
            val (_, repo) =
                repository { url ->
                    if ("graphql.anilist.co" in url) {
                        FakeHttpTransport.ok(
                            """{"data":{"Page":{"media":[{"id":1,"title":{"romaji":"Solo Leveling"},"synonyms":[]}]}}}""",
                        )
                    } else {
                        FakeHttpTransport.ok("""{"data":[]}""")
                    }
                }

            assertNull((repo.namesFor("Re:Zero Ex", novel = false) as Outcome.Success).value)
            assertNull((repo.namesFor("ab", novel = false) as Outcome.Success).value)
        }
}
