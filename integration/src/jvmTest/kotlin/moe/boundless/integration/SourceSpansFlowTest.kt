package moe.boundless.integration

import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.core.tracing.TraceNames
import moe.boundless.feature.browse.SourceBrowseEvent
import moe.boundless.feature.series.SeriesPhase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The traced runtime and the screens over the real graph: every call a source answers and every first load of a screen is a
 * span that begins and ends, so a trace shows where the time went (design section 13).
 */
class SourceSpansFlowTest {
    @Test
    fun `every source call is a span that begins and ends`() =
        flowTest { graph ->
            FlowSite(FlowTitles.standard).serve(graph.network)
            graph.install(FlowSource.published)

            val client = graph.client(FlowSource.ID)
            client.search(SourceSearchQuery()).ok()
            client.searchTags().ok()
            client.details("berserk").ok()
            client.chapters("berserk").ok()
            client.chapterDates("berserk").ok()
            client.chapterPages("berserk", "c1").ok()

            val expected =
                listOf(
                    TraceNames.SOURCE_LOAD,
                    TraceNames.SOURCE_SEARCH,
                    TraceNames.SOURCE_SEARCH_TAGS,
                    TraceNames.SOURCE_DETAILS,
                    TraceNames.SOURCE_CHAPTERS,
                    TraceNames.SOURCE_CHAPTER_DATES,
                    TraceNames.SOURCE_PAGES,
                )
            assertEquals(expected, graph.spans.begun)
            assertEquals(expected, graph.spans.ended)
            assertEquals(0, graph.spans.open)
        }

    @Test
    fun `the first load of every screen is a span and none is left open when the screens go`() =
        flowTest { graph ->
            FlowSite(FlowTitles.standard).serve(graph.network)
            graph.install(FlowSource.published)

            val home = graph.sourcesHome()
            val catalog = graph.repoCatalog()
            val sourceSettings = graph.sourceSettings(FlowSource.ID)
            val browseHome = graph.browseHome()
            val browse = graph.sourceBrowse(FlowSource.ID)
            val series = graph.series(SeriesRef(FlowSource.ID, "berserk"))
            val settings = graph.settingsScreen()
            home.await("the Sources screen") { it.isLoaded }
            catalog.await("the catalog") { it.phase != moe.boundless.feature.sources.catalog.CatalogPhase.Loading }
            sourceSettings.await("the source settings") { it.phase != moe.boundless.feature.sources.settings.SettingsPhase.Loading }
            browseHome.await("Browse") { it.isLoaded }
            browse.await("the first page") { it.paging.pagesLoaded == 1 && !it.paging.isLoading }
            series.await("the series page") { it.phase == SeriesPhase.Ready && it.chapters.total > 0 }
            settings.await("Settings") { it.isLoaded }
            browse.send(SourceBrowseEvent.LoadMore)
            browse.await("the second page") { it.paging.pagesLoaded == 2 && !it.paging.isLoading }

            val screens =
                listOf(
                    TraceNames.SCREEN_SOURCES,
                    TraceNames.SCREEN_REPO_CATALOG,
                    TraceNames.SCREEN_SOURCE_SETTINGS,
                    TraceNames.SCREEN_BROWSE_HOME,
                    TraceNames.SCREEN_BROWSE_FIRST_PAGE,
                    TraceNames.SCREEN_BROWSE_NEXT_PAGE,
                    TraceNames.SCREEN_SERIES,
                    TraceNames.SCREEN_SETTINGS,
                )
            assertTrue(graph.spans.begun.containsAll(screens), "spans seen: ${graph.spans.begun}")

            listOf(home, catalog, sourceSettings, browseHome, browse, series, settings).forEach { it.leave() }
            eventually("every span to end") { graph.spans.open == 0 }
            assertEquals(graph.spans.begun.sorted(), graph.spans.ended.sorted())
        }
}
