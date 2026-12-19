package moe.boundless.data.sources.integration

import kotlinx.coroutines.flow.first
import moe.boundless.core.common.AppError
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.data.sources.SecretKeys
import moe.boundless.data.sources.http.RateLaneStatuses
import moe.boundless.data.sources.http.SourceHttpClient
import moe.boundless.data.sources.install.UpdateSweepResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

/**
 * A source on the real graph and real QuickJS, against a fake network: it is installed from a catalog, then browsed,
 * searched, read, listed and fetched for pages. Every class between the contracts a screen calls and the network edge is
 * the production one. Updating, settings and removal are in [SourceManagementTest].
 */
class SourceLifecycleEndToEndTest {
    private val sample = SampleSource.ID
    private val api = SampleSource.API
    private val cdn = SampleSource.CDN

    @Test
    fun `a source installs from the catalog a repository lists`() =
        integrationTest { env ->
            SampleSource.serve(env.network)
            env.publish(SampleSource.published)

            val installed = env.installer.install(REPO_URL, env.listing(sample)).ok()

            assertEquals("Sample Source", installed.name)
            assertEquals(listOf("api.sample.example"), installed.hosts)
            assertEquals(SampleSource.code, env.sources.sourceCode(sample))
            assertEquals(
                listOf(sample),
                env.sources.installed
                    .first()
                    .map { it.id },
            )
        }

    @Test
    fun `the download carries the digest so a stale cached bundle is never paired with a fresh manifest`() =
        integrationTest { env ->
            SampleSource.serve(env.network)

            env.install(SampleSource.published)

            val download = env.network.requestsTo("$REPO_URL/$sample/index.js").single()
            assertEquals("$REPO_URL/$sample/index.js?v=${SampleSource.published.sha256}", download.url)
        }

    @Test
    fun `browsing lists the first page and the next page continues from its metadata`() =
        integrationTest { env ->
            val client = env.installSample()

            val first = client.search(SourceSearchQuery()).ok()
            val second = client.search(SourceSearchQuery(metadata = first.metadata)).ok()

            assertEquals(listOf("berserk", "vagabond"), first.results.map { it.mangaId })
            assertEquals("""{"page":2}""", first.metadata)
            assertEquals(listOf("monster"), second.results.map { it.mangaId })
            assertNull(second.metadata)
            assertEquals(
                listOf(
                    "$api/series?feed=recent&page=1",
                    "$api/series?feed=recent&page=2",
                ),
                env.network.requestsTo("$api/series").map {
                    it.url
                },
            )
        }

    @Test
    fun `a title from a page carries what the source returned for it`() =
        integrationTest { env ->
            val client = env.installSample()

            val berserk =
                client
                    .search(SourceSearchQuery())
                    .ok()
                    .results
                    .first()

            assertEquals("Berserk", berserk.title)
            assertEquals("$cdn/covers/berserk.jpg", berserk.image)
            assertEquals(listOf("Action", "Drama"), berserk.tags)
            assertEquals(3, berserk.chapterCount)
        }

    @Test
    fun `the source declares its feeds`() =
        integrationTest { env ->
            val client = env.installSample()

            assertEquals(listOf("recent", "popular"), client.feeds.map { it.id })
            assertEquals(listOf("Recent", "Popular"), client.feeds.map { it.name })
        }

    @Test
    fun `a search sends the text the feed and the tag the reader picked`() =
        integrationTest { env ->
            val client = env.installSample()

            val byText = client.search(SourceSearchQuery(title = "one piece")).ok()
            val byTag = client.search(SourceSearchQuery(feed = "popular", includedTagIds = listOf("drama"))).ok()
            val byTitle = client.search(SourceSearchQuery(title = "monster")).ok()

            assertEquals(emptyList(), byText.results)
            assertEquals(listOf("vagabond", "berserk"), byTag.results.map { it.mangaId })
            assertEquals(listOf("monster"), byTitle.results.map { it.mangaId })
            assertEquals(
                listOf(
                    "$api/series?feed=recent&page=1&q=one%20piece",
                    "$api/series?feed=popular&page=1&tag=drama",
                    "$api/series?feed=recent&page=1&q=monster",
                ),
                env.network.requestsTo("$api/series").map { it.url },
            )
        }

    @Test
    fun `every request presents the browser identity of the device and the headers of the source`() =
        integrationTest { env ->
            val client = env.installSample()

            client.search(SourceSearchQuery()).ok()

            val request = env.network.requestsTo("$api/series").single()
            assertEquals(env.webView.userAgent, request.header("User-Agent"))
            assertEquals("application/json", request.header("Accept"))
            assertNull(request.header("Authorization"))
            assertEquals("GET", request.method)
        }

    @Test
    fun `details are read from the page of the series with cheerio`() =
        integrationTest { env ->
            val client = env.installSample()

            val details = client.details("berserk").ok()

            assertEquals("berserk", details.mangaId)
            assertEquals("Berserk", details.title)
            assertEquals("A mercenary & his sword.", details.summary)
            assertEquals("Kentaro Miura", details.author)
            assertEquals("$cdn/covers/berserk.jpg", details.image)
            assertEquals(listOf("Action", "Drama"), details.tags)
        }

    @Test
    fun `chapters keep the order of the source with their times and groups`() =
        integrationTest { env ->
            val client = env.installSample()

            val chapters = client.chapters("berserk").ok()

            assertEquals(listOf("c3", "c2", "c1"), chapters.map { it.id })
            assertEquals(listOf("Chapter 3", "Chapter 2", "Chapter 1"), chapters.map { it.name })
            assertEquals(listOf(3.0, 2.0, 1.0), chapters.map { it.number })
            assertEquals(listOf(1_700_000_300_000L, 1_700_000_200_000L, 1_700_000_100_000L), chapters.map { it.timeEpochMillis })
            assertEquals(listOf("Guts Scans", null, null), chapters.map { it.scanlator })
        }

    @Test
    fun `a chapter returns its pages with the referer folded into the headers`() =
        integrationTest { env ->
            val client = env.installSample()

            val content = client.chapterPages("berserk", "c1").ok()

            assertEquals(listOf("$cdn/c1/1.jpg", "$cdn/c1/2.jpg"), content.pages)
            assertEquals(mapOf("Referer" to "https://sample.example/"), content.headers)
            assertNull(content.text)
        }

    @Test
    fun `the same list is served from the response cache until the reader refreshes`() =
        integrationTest { env ->
            val client = env.installSample()

            client.search(SourceSearchQuery()).ok()
            client.search(SourceSearchQuery()).ok()
            assertEquals(1, env.network.requestsTo("$api/series").size)

            env.koin.get<SourceHttpClient>().invalidateAll()
            client.search(SourceSearchQuery()).ok()

            assertEquals(2, env.network.requestsTo("$api/series").size)
        }

    @Test
    fun `similar titles are found through the tag ids the source declares`() =
        integrationTest { env ->
            val client = env.installSample()
            val berserk =
                client
                    .search(SourceSearchQuery())
                    .ok()
                    .results
                    .first()

            val similar = client.similarTo(berserk).ok()

            assertEquals(listOf("vagabond"), similar.map { it.mangaId })
            val tagged =
                env.network
                    .requestsTo("$api/series")
                    .map { it.url }
                    .filter { "tag=" in it }
            assertEquals(
                setOf("$api/series?feed=recent&page=1&tag=action", "$api/series?feed=recent&page=1&tag=drama"),
                tagged.toSet(),
            )
        }
}
