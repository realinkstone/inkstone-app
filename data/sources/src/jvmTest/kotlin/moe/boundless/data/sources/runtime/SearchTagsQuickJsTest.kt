package moe.boundless.data.sources.runtime

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import moe.boundless.core.common.AppError
import moe.boundless.core.model.SearchTag
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.data.sources.engine.EngineSources
import moe.boundless.data.sources.engine.host.HandlerEngineHarness
import moe.boundless.data.sources.engine.realTime
import kotlin.test.Test
import kotlin.test.assertEquals

/** The filter of a source written the way repositories publish them, on real QuickJS. */
class SearchTagsQuickJsTest {
    /** The methods the engine insists on before it loads a source. */
    private val required =
        """
        async getMangaDetails(mangaId) { return { mangaInfo: {} }; }
        async getChapters(mangaId) { return []; }
        async getChapterDetails(mangaId, chapterId) { return { pages: [] }; }
        """.trimIndent()

    private val source =
        """
        let tagCalls = 0;
        module.exports.Source = class {
          async getSearchTags() {
            tagCalls += 1;
            return [
              { id: 'action', label: 'Action' },
              { id: 12, name: 'Drama' },
              { id: 'isekai' },
              { label: 'no id' },
              'junk',
            ];
          }

          async getSearchResults(request) {
            const tag = request.includedTags && request.includedTags.length ? request.includedTags[0].id : 'none';
            return { results: [{ mangaId: 'r', title: 'tag ' + tag + ' asked ' + tagCalls }] };
          }

          $required
        };
        """.trimIndent()

    private val flaky =
        """
        let tagCalls = 0;
        module.exports.Source = class {
          async getSearchTags() {
            tagCalls += 1;
            if (tagCalls === 1) throw new Error('filter down');
            return [{ id: 'action', label: 'Action' }];
          }

          async getSearchResults(request) { return { results: [] }; }

          $required
        };
        """.trimIndent()

    private suspend fun clientOf(
        harness: HandlerEngineHarness,
        code: String,
    ): SourceClient {
        val engine = harness.loadOk(code)
        return InstalledSourceClient(engine, "Test Source", NoChapterContentCache, harness.log, CoroutineScope(SupervisorJob()))
    }

    @Test
    fun `the tags a source declares come back as the reader sees them`() =
        realTime {
            val client = clientOf(HandlerEngineHarness(), source)

            val tags = client.searchTags().value()

            assertEquals(
                listOf(SearchTag("action", "Action"), SearchTag("12", "Drama"), SearchTag("isekai", "isekai")),
                tags,
            )
        }

    @Test
    fun `the script is asked once and the answer is remembered`() =
        realTime {
            val client = clientOf(HandlerEngineHarness(), source)

            client.searchTags()
            client.searchTags()
            val page = client.search(SourceSearchQuery()).value()

            assertEquals("tag none asked 1", page.results.single().title)
        }

    @Test
    fun `a chosen tag goes back to the source as the id it declared`() =
        realTime {
            val client = clientOf(HandlerEngineHarness(), source)
            val tag = client.searchTags().value().first { it.label == "Drama" }

            val page = client.search(SourceSearchQuery(includedTagIds = listOf(tag.id))).value()

            assertEquals("tag 12 asked 1", page.results.single().title)
        }

    @Test
    fun `a source without the method declares no tags`() =
        realTime {
            val h = HandlerEngineHarness()
            val bare = h.loadOk(EngineSources.withMethods(""))
            val client = InstalledSourceClient(bare, "Bare", NoChapterContentCache, h.log, CoroutineScope(SupervisorJob()))

            assertEquals(emptyList(), client.searchTags().value())
        }

    @Test
    fun `a script that throws is a failure and the next ask tries again`() =
        realTime {
            val client = clientOf(HandlerEngineHarness(), flaky)

            val first = client.searchTags().error()
            val second = client.searchTags().value()

            assertEquals(AppError.Source::class, first::class)
            assertEquals(listOf(SearchTag("action", "Action")), second)
        }
}
