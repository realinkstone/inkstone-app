package moe.boundless.integration

import kotlinx.coroutines.runBlocking
import moe.boundless.core.images.ImageRef
import moe.boundless.core.images.ImageRequestResolver
import moe.boundless.core.model.SourceSearchQuery
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/**
 * The `User-Agent` a source declares for the host of its covers, over the real database and the real runtime. A grid draws
 * covers from fresh results, which carry it. A Library card and a History row are drawn from what was saved, which carries none
 * (a title saved before the source declared one, and History keeps no headers at all), and a host that turns a browser agent
 * away, as MangaDex's covers do, answers those with a redirect to its security check. What a result taught is used for them.
 */
class ImageAgentFlowTest {
    private val source =
        PublishedSource(
            id = "agent",
            name = "Agent Source",
            code =
                """
                module.exports.Source = class {
                  async getSearchResults(request, metadata) {
                    return { results: [{
                      mangaId: 'm1', title: 'One', image: 'https://uploads.agent.example/covers/m1.jpg.512.jpg',
                      headers: { 'User-Agent': 'Plain/1.0' },
                    }], metadata: undefined };
                  }
                  async getMangaDetails(mangaId) { return { mangaInfo: {} }; }
                  async getChapters(mangaId) { return []; }
                  async getChapterDetails(mangaId, chapterId) { return { pages: [] }; }
                };
                """.trimIndent(),
        )

    private val saved = "https://uploads.agent.example/covers/m1.jpg"

    private fun agentOf(
        graph: RealGraph,
        ref: ImageRef,
    ): String? =
        runBlocking { graph.koin.get<ImageRequestResolver>().resolve(ref) }
            .headers.entries
            .firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }
            ?.value

    @Test
    fun `a saved cover and a history cover go out with the agent a search taught for that host`() =
        flowTest { graph ->
            graph.install(source)
            val saved = ImageRef(url = saved, sourceId = "agent", headers = null)
            assertNotEquals("Plain/1.0", agentOf(graph, saved), "nothing is known before the source answers")

            val page = graph.client("agent").search(SourceSearchQuery()).ok()

            assertEquals(
                "Plain/1.0",
                page.results
                    .single()
                    .headers
                    ?.get("User-Agent"),
            )
            assertEquals("Plain/1.0", agentOf(graph, saved))
            assertEquals("Plain/1.0", agentOf(graph, ImageRef(url = saved.url, sourceId = "agent")))
        }

    @Test
    fun `the agent is not lent to another source or another host`() =
        flowTest { graph ->
            graph.install(source)
            graph.client("agent").search(SourceSearchQuery()).ok()

            assertNotEquals("Plain/1.0", agentOf(graph, ImageRef(url = saved, sourceId = "someone-else")))
            assertNotEquals("Plain/1.0", agentOf(graph, ImageRef(url = "https://elsewhere.example/c.jpg", sourceId = "agent")))
            assertNotEquals("Plain/1.0", agentOf(graph, ImageRef(url = saved, sourceId = null)))
        }
}
