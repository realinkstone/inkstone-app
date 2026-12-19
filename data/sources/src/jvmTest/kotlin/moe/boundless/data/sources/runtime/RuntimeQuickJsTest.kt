package moe.boundless.data.sources.runtime

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import moe.boundless.core.common.DefaultDispatcherProvider
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.sources.engine.EngineSources
import moe.boundless.data.sources.engine.SourceEngineLoader
import moe.boundless.data.sources.engine.host.HandlerEngineHarness
import moe.boundless.data.sources.engine.realTime
import moe.boundless.data.sources.fakes.FakeInstalledSourceStore
import moe.boundless.data.sources.fakes.FakeSourceSettingsRepository
import moe.boundless.data.sources.fakes.installedSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The client and the runtime over the real engine on real QuickJS, with a source written the way repositories publish them. */
class RuntimeQuickJsTest {
    private val source =
        """
        module.exports.Source = class {
          getSourceFeeds() { return [{ id: 'recent', name: 'Recent' }, { id: 'popular', name: 'Popular' }]; }

          async getSearchResults(request, metadata) {
            const page = metadata ? metadata.page : 1;
            await App.createRequestManager().schedule({
              url: 'https://api.example/list?page=' + page,
              headers: { Authorization: 'Bearer t', Accept: 'application/json' },
            });
            const tag = request.includedTags && request.includedTags.length ? request.includedTags[0].id : null;
            if (tag === '1') return { results: [{ mangaId: 'x', title: 'X', tags: ['Action'] }] };
            if (tag === '2') return { results: [{ mangaId: 'y', title: 'Y', tags: ['Drama', 'Action'] }] };
            return {
              results: [
                {
                  mangaId: 'a', title: 'Alpha', image: 'https://api.example/img/a.jpg',
                  tags: ['Action', 'Drama'], chapters: 12, rating: 4.5,
                },
                { mangaId: 7, title: 'Seven', tags: ['Action'] },
                { title: 'no id' },
              ],
              metadata: { page: page + 1 },
            };
          }

          async getSearchTags() { return [{ id: '1', label: 'Action' }, { id: '2', name: 'Drama' }]; }

          async getMangaDetails(mangaId) {
            return { mangaInfo: { title: 'Detail of ' + mangaId, image: 'https://api.example/img/' + mangaId + '.jpg' } };
          }

          async getChapters(mangaId) {
            return [
              { id: 'c2', name: 'Two', number: 2, time: 1700000000000, group: 'G' },
              { id: 'c1', name: 'One', number: 1 },
              { name: 'lost' },
            ];
          }

          async getChapterDetails(mangaId, chapterId) {
            return { pages: ['https://cdn.example/' + chapterId + '/1.jpg'], referer: 'https://site.example' };
          }

          async getChapterDates(mangaId) { return { dates: { c1: 1690000000000, c2: 'soon' }, remaining: 0 }; }
        };
        """.trimIndent()

    private fun loaderOver(harness: HandlerEngineHarness): SourceEngineLoader =
        SourceEngineLoader { spec -> Outcome.Success(harness.loadOk(spec.sourceCode, spec.sourceId, spec.sourceName)) }

    private suspend fun clientOf(harness: HandlerEngineHarness): SourceClient {
        val engine = harness.loadOk(source)
        return InstalledSourceClient(engine, "Test Source", NoChapterContentCache, harness.log, CoroutineScope(SupervisorJob()))
    }

    @Test
    fun `a search maps the results and gives the cover the headers the source used`() =
        realTime {
            val h = HandlerEngineHarness()
            val client = clientOf(h)

            val page = client.search(SourceSearchQuery()).value()

            assertEquals(listOf("a", "7"), page.results.map { it.mangaId })
            val alpha = page.results.first()
            assertEquals("Alpha", alpha.title)
            assertEquals(12, alpha.chapterCount)
            assertEquals(4.5, alpha.communityRating)
            assertEquals(listOf("Action", "Drama"), alpha.tags)
            assertEquals(mapOf("Authorization" to "Bearer t"), alpha.headers)
            assertEquals("""{"page":2}""", page.metadata)
            assertEquals(listOf("recent", "popular"), client.feeds.map { it.id })
        }

    @Test
    fun `the paging state of a page goes back to the source for the next one`() =
        realTime {
            val h = HandlerEngineHarness()
            val client = clientOf(h)

            val first = client.search(SourceSearchQuery()).value()
            client.search(SourceSearchQuery(metadata = first.metadata))

            assertEquals(listOf("https://api.example/list?page=1", "https://api.example/list?page=2"), h.http.requests.map { it.url })
        }

    @Test
    fun `similar titles are found through the tag picker of the source`() =
        realTime {
            val h = HandlerEngineHarness()
            val client = clientOf(h)

            val similar = client.similarTo(sourceManga("self", "Action", "Drama")).value()

            assertEquals(listOf("y", "x"), similar.map { it.mangaId })
            assertTrue(h.log.entries.isEmpty())
        }

    @Test
    fun `details chapters pages and dates read what the source returns`() =
        realTime {
            val h = HandlerEngineHarness()
            val client = clientOf(h)

            val details = client.details("m1").value()
            val chapters = client.chapters("m1").value()
            val content = client.chapterPages("m1", "c1").value()
            val dates = client.chapterDates("m1").value()

            assertEquals("m1", details.mangaId)
            assertEquals("Detail of m1", details.title)
            assertEquals(listOf("c2", "c1"), chapters.map { it.id })
            assertEquals(1_700_000_000_000L, chapters.first().timeEpochMillis)
            assertEquals("G", chapters.first().scanlator)
            assertEquals(listOf("https://cdn.example/c1/1.jpg"), content.pages)
            assertEquals(mapOf("Referer" to "https://site.example"), content.headers)
            assertEquals(mapOf("c1" to 1_690_000_000_000L), dates?.times)
            assertEquals(true, dates?.done)
        }

    @Test
    fun `a source without the optional methods has no dates and no tags`() =
        realTime {
            val h = HandlerEngineHarness()
            val bare = h.loadOk(EngineSources.withMethods(""))
            val client = InstalledSourceClient(bare, "Bare", NoChapterContentCache, h.log, CoroutineScope(SupervisorJob()))

            assertNull(client.chapterDates("m").value())
            assertEquals(emptyList(), client.similarTo(sourceManga("self", "Action")).value())
        }

    @Test
    fun `the runtime loads a source on real QuickJS and releases the runtime when it is invalidated`() =
        realTime {
            val h = HandlerEngineHarness()
            val store = FakeInstalledSourceStore()
            store.upsert(installedSource("src", name = "Test Source"), source)
            val runtime =
                DefaultSourceRuntime(
                    installed = store,
                    settings = FakeSourceSettingsRepository(),
                    loader = loaderOver(h),
                    cache = NoChapterContentCache,
                    errorLog = InMemoryErrorLog(),
                    dispatchers = DefaultDispatcherProvider,
                )

            val client = runtime.clientFor("src").value()
            val page = client.search(SourceSearchQuery()).value()
            assertEquals(2, page.results.size)
            assertFalse(
                h.runtimes.runtimes
                    .single()
                    .isClosed,
            )

            runtime.invalidate("src")

            assertTrue(
                h.runtimes.runtimes
                    .single()
                    .isClosed,
            )
            assertFalse(runtime.isLoaded("src"))
        }
}
