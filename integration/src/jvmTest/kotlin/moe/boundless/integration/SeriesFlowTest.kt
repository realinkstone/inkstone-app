package moe.boundless.integration

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import moe.boundless.core.common.ErrorKind
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.library.ReadingSession
import moe.boundless.core.preferences.ChapterListPreferences
import moe.boundless.core.testing.FakeHttpTransport
import moe.boundless.feature.series.ChapterSort
import moe.boundless.feature.series.ResumeAction
import moe.boundless.feature.series.SeriesDestination
import moe.boundless.feature.series.SeriesEvent
import moe.boundless.feature.series.SeriesPhase
import moe.boundless.feature.series.SeriesUiState
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

/**
 * A series page over the real runtime and real QuickJS: the details are read from the site's page with cheerio, the
 * chapters come in the order the source gave, and the sort, the filters, the duplicate merge, the lock countdown and the
 * Continue button follow the rules of the design. Berserk lists six chapters, two of them numbered 4 by two groups, and
 * an early access chapter 5.
 */
class SeriesFlowTest {
    private val api = FlowSource.API
    private val berserk = SeriesRef(FlowSource.ID, "berserk")

    private val SeriesUiState.ids: List<String> get() = chapters.rows.map { it.id }

    private suspend fun RealGraph.openBerserk(): Screen<SeriesUiState, SeriesEvent> {
        FlowSite(FlowTitles.standard).serve(network)
        install(FlowSource.published)
        return series(berserk)
    }

    private fun openedChapter4() =
        ReadingSession(
            series = berserk,
            chapterId = "c4",
            sourceLabel = "Flow Source",
            title = "Berserk",
            chapterLabel = "Chapter 4",
            chapterIndex = 2,
            chapterNumber = 4.0,
            progressFraction = 0.0,
            isNovel = false,
            coverUrl = null,
            sourceAlwaysIncognito = false,
        )

    private suspend fun Screen<SeriesUiState, SeriesEvent>.awaitChapters() =
        await("the chapters") {
            it.phase == SeriesPhase.Ready &&
                !it.chapters.isLoading &&
                it.chapters.total > 0
        }

    @Test
    fun `the details and the chapters of a title load`() =
        flowTest { graph ->
            val series = graph.openBerserk()

            val page = series.awaitChapters()
            val header = page.header!!
            assertEquals("Berserk", header.title)
            assertEquals("An Author", header.author)
            assertEquals("A story & its hero.", header.synopsis)
            assertEquals(listOf("Action", "Drama"), header.tags)
            assertEquals(FlowSource.CDN + "/covers/berserk.jpg", header.cover?.url)
            assertEquals("Flow Source", header.sourceName)
            assertEquals(SourceMedium.Comics, header.medium)
            assertEquals(MangaStatus.Unknown, header.status)
            assertFalse(header.coverBlurred)
            assertNull(page.error)

            assertEquals(6, page.chapters.total)
            assertEquals(listOf("c5", "c4b", "c4", "c3", "c2", "c1"), page.ids)
            assertEquals(listOf("Guts Scans", "Casca Scans"), page.chapters.scanlators)
            assertTrue(page.chapters.hasDuplicates)
            assertTrue(page.chapters.canSort)
        }

    @Test
    fun `a locked chapter reports the countdown the source wrote into its name`() =
        flowTest { graph ->
            val series = graph.openBerserk()

            val rows =
                series
                    .awaitChapters()
                    .chapters.rows
                    .associateBy { it.id }

            val locked = rows.getValue("c5")
            assertEquals("Chapter 5", locked.title)
            assertEquals("5h 3m", locked.lockedCountdown)
            assertEquals("5", locked.numberText)
            assertEquals("Guts Scans", locked.scanlator)
            assertNull(rows.getValue("c4").lockedCountdown)
            assertEquals("Chapter 4", rows.getValue("c4").title)
        }

    @Test
    fun `the sort order is kept for the next title the reader opens`() =
        flowTest { graph ->
            val series = graph.openBerserk()
            series.awaitChapters()

            series.send(SeriesEvent.SetSort(ChapterSort.OldestFirst))
            val oldest = series.await("the order to flip") { it.ids.firstOrNull() == "c1" }
            assertEquals(listOf("c1", "c2", "c3", "c4", "c4b", "c5"), oldest.ids)
            assertEquals(ChapterSort.OldestFirst, oldest.filters.sort)
            assertFalse(
                graph.koin
                    .get<ChapterListPreferences>()
                    .settings
                    .first()
                    .newestFirst,
            )

            val next = graph.series(SeriesRef(FlowSource.ID, "vagabond"))
            val vagabond = next.await("the chapters") { it.phase == SeriesPhase.Ready && it.chapters.total == 2 && !it.chapters.isLoading }
            assertEquals(ChapterSort.OldestFirst, vagabond.filters.sort)
            assertEquals(listOf("c1", "c2"), vagabond.ids)
        }

    @Test
    fun `a search and a group narrow the chapters and clearing the filters restores them`() =
        flowTest { graph ->
            val series = graph.openBerserk()
            series.awaitChapters()

            series.send(SeriesEvent.SearchChapters("4"))
            assertEquals(listOf("c4b", "c4"), series.await("the search") { it.ids.size == 2 }.ids)

            series.send(SeriesEvent.SelectScanlator("Casca Scans"))
            val group = series.await("the group") { it.filters.scanlator == "Casca Scans" && it.ids.size == 1 }
            assertEquals(listOf("c4b"), group.ids)
            assertTrue(group.filters.isNarrowing)
            assertEquals(6, group.chapters.total)

            series.send(SeriesEvent.SearchChapters("nothing like it"))
            val none = series.await("the empty list") { it.ids.isEmpty() }
            assertEquals(6, none.chapters.total)

            series.send(SeriesEvent.ClearChapterFilters)
            val cleared = series.await("the filters to clear") { it.ids.size == 6 }
            assertEquals("", cleared.filters.query)
            assertNull(cleared.filters.scanlator)
            assertFalse(cleared.filters.isNarrowing)
        }

    @Test
    fun `merging duplicates keeps one chapter per number and a chosen group keeps its own copy`() =
        flowTest { graph ->
            val series = graph.openBerserk()
            series.awaitChapters()

            series.send(SeriesEvent.SetMergeDuplicates(true))
            val merged = series.await("the merge") { it.ids.size == 5 }
            assertEquals(listOf("c5", "c4b", "c3", "c2", "c1"), merged.ids)
            assertTrue(merged.filters.mergeDuplicates)

            series.send(SeriesEvent.SelectScanlator("Guts Scans"))
            val guts = series.await("the group") { it.filters.scanlator == "Guts Scans" && it.ids.size == 5 }
            assertEquals(listOf("c5", "c4", "c3", "c2", "c1"), guts.ids)
        }

    @Test
    fun `with no history the page offers to start at the first chapter`() =
        flowTest { graph ->
            val series = graph.openBerserk()

            val page = series.awaitChapters()
            assertEquals(ResumeAction("c1", "Chapter 1", isContinue = false), page.resume)

            series.send(SeriesEvent.Resume)
            val asked = series.await("the navigation request") { it.navRequest != null }
            assertEquals(SeriesDestination.OpenChapter(ChapterRef(berserk, "c1")), asked.navRequest?.destination)
            series.send(SeriesEvent.NavHandled(asked.navRequest!!.id))
            assertNull(series.await("the request to clear") { it.navRequest == null }.navRequest)
        }

    @Test
    fun `the read marks decide where Continue opens and what hide read drops`() =
        flowTest { graph ->
            // Continue resolves the history anchor against the live list, so the reader opened chapter 4 and finished the three before it.
            graph.readMarks.markRead(berserk, listOf("c1", "c2", "c3")).ok()
            graph.recorder.record(openedChapter4()).ok()
            val series = graph.openBerserk()

            val page = series.await("the resume") { it.resume?.chapterId == "c4" && it.chapters.total > 0 }
            assertEquals(ResumeAction("c4", "Chapter 4", isContinue = true), page.resume)
            val rows = page.chapters.rows.associateBy { it.id }
            assertTrue(listOf("c1", "c2", "c3").all { rows.getValue(it).isRead })
            assertFalse(rows.getValue("c4").isRead)
            assertTrue(rows.getValue("c4").isResume)

            series.send(SeriesEvent.SetHideRead(true))
            assertEquals(listOf("c5", "c4b", "c4"), series.await("read chapters to go") { it.ids.size == 3 }.ids)

            series.send(SeriesEvent.Resume)
            val asked = series.await("the navigation request") { it.navRequest != null }
            assertEquals(SeriesDestination.OpenChapter(ChapterRef(berserk, "c4")), asked.navRequest?.destination)
        }

    @Test
    fun `a refresh asks the source again instead of serving its short cache`() =
        flowTest { graph ->
            val series = graph.openBerserk()
            series.awaitChapters()
            assertEquals(1, graph.network.requestsTo("$api/series/berserk/chapters").size)

            series.send(SeriesEvent.Refresh)
            series.await("the refresh to end") { !it.isRefreshing && graph.network.requestsTo("$api/series/berserk/chapters").size == 2 }

            assertEquals(2, graph.network.requestsTo("$api/series/berserk/page").size)
            assertEquals(6, series.state.chapters.total)
            assertNull(series.state.message)
        }

    @Test
    fun `details that fail are a full screen error and the retry loads the page`() =
        flowTest { graph ->
            val site = FlowSite(FlowTitles.standard)
            site.serve(graph.network)
            val calls = AtomicInteger()
            graph.network.route("$api/series/berserk/page") { request ->
                if (calls.getAndIncrement() == 0) FakeHttpTransport.ok("boom", status = 500) else site.respond(request)
            }
            graph.install(FlowSource.published)
            val series = graph.series(berserk)

            val failed = series.await("the failure") { it.phase == SeriesPhase.Failed }
            assertEquals(ErrorKind.Source, failed.error?.kind)
            assertNull(failed.header)

            // The Retry button comes with the failure and a tap follows it, after the failed load has finished unwinding.
            delay(200.milliseconds)
            series.send(SeriesEvent.Retry)
            val page = series.awaitChapters()
            assertNull(page.error)
            assertEquals("Berserk", page.header?.title)
        }

    @Test
    fun `a title from a source that is not installed is unavailable and asks nothing`() =
        flowTest { graph ->
            FlowSite(FlowTitles.standard).serve(graph.network)

            val series = graph.series(SeriesRef("nowhere", "berserk"))

            series.await("the source to read unavailable") { it.phase == SeriesPhase.SourceUnavailable }
            assertTrue(graph.network.requestsTo(api).isEmpty())
        }
}
