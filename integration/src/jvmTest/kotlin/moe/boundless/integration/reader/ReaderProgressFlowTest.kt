package moe.boundless.integration.reader

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.libraryKey
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.preferences.reader.updateComics
import moe.boundless.data.testing.testNewEntry
import moe.boundless.feature.history.HistoryRow
import moe.boundless.feature.history.HistoryUiState
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderPhase
import moe.boundless.integration.eventually
import moe.boundless.integration.inconsistentTitles
import moe.boundless.integration.ok
import moe.boundless.integration.session
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * What a reader writes while it is open, over the real database: the history row at once, the position after the four second
 * delay, the read mark when a chapter is finished, nothing in incognito but the mark, the last position and the reading time
 * when the entry is cleared at once, and the rating a hidden title is judged by. Ports `comic_reader_history_test.dart`.
 */
class ReaderProgressFlowTest {
    private val series = SeriesRef(ReaderSource.ID, "comic")
    private val comic = SiteTitle("comic", "Comic One", chaptersOf(4, pages = 3))

    private suspend fun ReaderGraph.rows(): List<HistoryRecord> = base.history.recordsFor(series)

    private suspend fun ReaderGraph.row(chapterId: String): HistoryRecord? = rows().firstOrNull { it.chapterId == chapterId }

    private suspend fun ReaderGraph.readIds(): Set<String> =
        base.readMarks
            .observe(series)
            .first()
            .readChapterIds

    private val HistoryUiState.rows: List<HistoryRow> get() = sections.flatMap { it.rows }

    @Test
    fun `opening a chapter writes its history row at once with the labels of the title`() =
        readerTest { graph ->
            graph.install(comic)

            graph.reader("comic", "c2").awaitComic()

            eventually("the history row") { graph.row("c2") != null }
            val row = assertNotNull(graph.row("c2"))
            assertEquals("Comic One", row.title)
            assertEquals("Reader Source", row.sourceLabel)
            assertEquals("Chapter 2", row.chapterLabel)
            assertEquals(2.0, row.chapterNumber)
            assertEquals(0.0, row.progressFraction)
            assertFalse(row.isNovel)
            assertEquals("${ReaderSource.CDN}/covers/comic.jpg", row.coverUrl)
        }

    @Test
    fun `opening a resume keeps its saved position instead of writing zero`() =
        readerTest { graph ->
            graph.install(comic)
            graph.base.recorder
                .record(session(series, "c2", 2.0, progressFraction = 0.6, title = "Comic One"))
                .ok()
            val reader = graph.reader("comic", "c2")

            val landing = assertNotNull((reader.awaitComic().body as ReaderBody.Comic).book.landing)
            reader.started()
            delay(500.milliseconds)

            assertEquals(0.6, landing.fraction)
            assertEquals(0.6, graph.row("c2")?.progressFraction, "the row of an open resume is its saved position, not 0")
        }

    @Test
    fun `closing while the chapter still loads never overwrites the saved position`() =
        readerTest { graph ->
            val site = graph.install(comic)
            graph.base.recorder
                .record(session(series, "c2", 2.0, progressFraction = 0.6, title = "Comic One"))
                .ok()
            site.hold = CompletableDeferred()
            val reader = graph.reader("comic", "c2")
            reader.await("the title with the chapter still loading") { it.phase == ReaderPhase.Ready && it.body is ReaderBody.Loading }

            reader.send(ReaderEvent.Close)
            reader.await("the request to close") { it.navRequest != null }
            delay(300.milliseconds)
            site.hold?.complete(Unit)

            assertEquals(0.6, graph.row("c2")?.progressFraction)
        }

    @Test
    fun `stopping the screen writes the position at once and not four seconds later`() =
        readerTest { graph ->
            graph.install(comic)
            val reader = graph.reader("comic", "c2")
            reader.awaitComic()
            reader.started()
            eventually("the history row") { graph.row("c2") != null }
            reader.strip(offset = 1000.0, extent = 4000.0)
            reader.await("the report") { it.progress.fraction == 0.25 }

            reader.send(ReaderEvent.ScreenStopped)

            eventually("the position to be written", timeout = 2.seconds) { graph.row("c2")?.progressFraction == 0.25 }
        }

    @Test
    fun `turning past the last page of a paged chapter finishes it and the next chapter starts at its first page`() =
        readerTest { graph ->
            graph.install(SiteTitle("comic", "Comic One", chaptersOf(3, pages = 4)))
            graph.preferences.updateComics { it.copy(readingMode = ComicReadingMode.PagedLtr) }
            val reader = graph.reader("comic", "c1")
            reader.awaitComic()
            reader.started()
            reader.paged(cell = 3, cellCount = 4, decoded = true)
            reader.await("the last cell") { it.progress.page == 3 }

            reader.send(ReaderEvent.StepPage(forward = true))

            reader.awaitComicChapter("c2")
            assertEquals(setOf("c1"), graph.readIds())
            assertEquals(1.0, graph.row("c1")?.progressFraction)
            eventually("the row of the next chapter") { graph.row("c2")?.progressFraction == 0.0 }
        }

    @Test
    fun `a reader whose source engine was closed meanwhile still steps into the next chapter`() =
        readerTest { graph ->
            graph.install(SiteTitle("comic", "Comic One", chaptersOf(3, pages = 4)))
            graph.preferences.updateComics { it.copy(readingMode = ComicReadingMode.PagedLtr) }
            val reader = graph.reader("comic", "c1")
            reader.awaitComic()
            reader.started()
            // An update, a changed setting or the runtime making room for other sources closes the engine under an open reader.
            graph.base.runtime.invalidate(ReaderSource.ID)
            reader.paged(cell = 3, cellCount = 4, decoded = true)
            reader.await("the last cell") { it.progress.page == 3 }

            reader.send(ReaderEvent.StepPage(forward = true))

            reader.awaitComicChapter("c2")
            assertEquals(setOf("c1"), graph.readIds())
        }

    @Test
    fun `a position is written four seconds after the movement and the Library card follows`() =
        readerTest { graph ->
            graph.install(comic)
            graph.base.library
                .add(testNewEntry(mangaId = "comic", sourceId = ReaderSource.ID, title = "Comic One", known = 4))
                .ok()
            val library = graph.base.libraryScreen()
            library.await("the card") { it.cards.size == 1 }
            val reader = graph.reader("comic", "c2")
            reader.awaitComic()
            reader.started()
            eventually("the history row") { graph.row("c2") != null }

            reader.strip(offset = 1000.0, extent = 4000.0)

            delay(1.seconds)
            assertEquals(0.0, graph.row("c2")?.progressFraction, "the write waits for its delay")
            eventually("the position to be written", timeout = 10.seconds) { graph.row("c2")?.progressFraction == 0.25 }
            // The open chapter adds its share to the progress of the card: a quarter of one chapter of four.
            val card = library.await("the card to move") { it.cards.single().progressPermille == 62 }.cards.single()
            assertEquals(0, card.readChapters)
            assertEquals(0L, graph.base.sql.inconsistentTitles())
        }

    @Test
    fun `a flood of reports causes one write per delay and the last position wins`() =
        readerTest { graph ->
            graph.install(comic)
            val reader = graph.reader("comic", "c2")
            reader.awaitComic()
            reader.started()
            eventually("the history row") { graph.row("c2") != null }

            repeat(200) { reader.strip(offset = it * 10.0, extent = 4000.0) }

            eventually("the position to be written", timeout = 10.seconds) { (graph.row("c2")?.progressFraction ?: 0.0) > 0.0 }
            delay(300.milliseconds)
            assertEquals(1990.0 / 4000.0, assertNotNull(graph.row("c2")).progressFraction, absoluteTolerance = 0.0001)
        }

    @Test
    fun `finishing a chapter marks it read and the next chapter resumes where it was left`() =
        readerTest { graph ->
            graph.install(comic)
            graph.base.library
                .add(testNewEntry(mangaId = "comic", sourceId = ReaderSource.ID, title = "Comic One", known = 4))
                .ok()
            graph.base.recorder
                .record(session(series, "c3", 3.0, progressFraction = 0.5, title = "Comic One"))
                .ok()
            val library = graph.base.libraryScreen()
            library.await("the card") { it.cards.size == 1 }
            val reader = graph.reader("comic", "c2")
            reader.awaitComic()
            reader.started()
            reader.strip(offset = 3000.0, extent = 3000.0)

            reader.send(ReaderEvent.NextChapter)

            val next = reader.awaitComicChapter("c3")
            assertEquals(setOf("c2"), graph.readIds())
            val landing = assertNotNull((next.body as ReaderBody.Comic).book.landing)
            assertEquals("c3", landing.chapterId)
            assertEquals(0.5, landing.fraction)
            assertEquals(1.0, graph.row("c2")?.progressFraction)
            assertEquals(
                1,
                library
                    .await("one chapter read") { it.cards.single().readChapters == 1 }
                    .cards
                    .single()
                    .readChapters,
            )
            // The seams are told on their own coroutines, after the mark is written.
            eventually("the trackers and the account to be told") {
                graph.sinks.trackers == listOf("comic 2 of 4") && graph.sinks.finished == listOf("comic c2")
            }
            assertEquals(0L, graph.base.sql.inconsistentTitles())
        }

    @Test
    fun `incognito writes no history and still marks the chapter read`() =
        readerTest { graph ->
            graph.install(comic)
            graph.base.incognito.set(true)
            val reader = graph.reader("comic", "c2")
            val shown = reader.awaitComic()
            assertEquals(true, shown.title?.incognito)
            reader.started()
            reader.strip(offset = 3000.0, extent = 3000.0)

            reader.send(ReaderEvent.NextChapter)
            reader.awaitComicChapter("c3")
            reader.strip(offset = 1000.0, extent = 3000.0)
            reader.send(ReaderEvent.ScreenStopped)
            delay(500.milliseconds)

            assertEquals(setOf("c2"), graph.readIds())
            assertTrue(graph.rows().isEmpty(), "incognito wrote ${graph.rows()}")
        }

    @Test
    fun `a source that is always incognito writes no history either`() =
        readerTest { graph ->
            graph.install(comic)
            graph.base.installed.setAlwaysIncognito(ReaderSource.ID, true)
            val reader = graph.reader("comic", "c2")
            val shown = reader.awaitComic()
            assertEquals(true, shown.title?.incognito)
            reader.started()
            reader.strip(offset = 1000.0, extent = 3000.0)
            reader.send(ReaderEvent.ScreenStopped)
            delay(500.milliseconds)

            assertTrue(graph.rows().isEmpty(), "the source is always incognito but wrote ${graph.rows()}")
        }

    @Test
    fun `a read that stops and an entry cleared at once still has its last position and time in the history`() {
        val lane = HeldLane()
        readerTest(extra = lane.module) { graph ->
            graph.install(comic)
            val reader = graph.reader("comic", "c2")
            reader.awaitComic()
            reader.started()
            reader.strip(offset = 1000.0, extent = 4000.0)
            reader.await("the first report") { it.progress.fraction == 0.25 }
            eventually("the history row") { graph.row("c2") != null }
            graph.base.clock.advance(45.seconds)
            reader.strip(offset = 3000.0, extent = 4000.0)
            reader.await("the second report") { it.progress.fraction == 0.75 }
            delay(200.milliseconds)

            // The stop is queued and the entry is cleared before the lane takes it up, so only the destroy hook can write.
            lane.hold()
            reader.send(ReaderEvent.ScreenStopped)
            reader.leave()
            lane.release()

            eventually("the destroy hook to write", timeout = 10.seconds) {
                val row = graph.row("c2")
                row != null && row.progressFraction == 0.75 && row.timeReadMs >= 45_000L
            }
        }
    }

    @Test
    fun `the Library hides a mature title in History too once the reader hides mature titles`() =
        readerTest(signedIn = true) { graph ->
            graph.install(SiteTitle("adult", "Adult One", chaptersOf(2), age = 16))
            val adult = SeriesRef(ReaderSource.ID, "adult")
            graph.base.library
                .add(
                    testNewEntry(mangaId = "adult", sourceId = ReaderSource.ID, title = "Adult One", rating = ContentRating.Mature),
                ).ok()
            val reader = graph.reader("adult", "c1")
            reader.awaitComic()
            val history = graph.base.historyScreen()
            val library = graph.base.libraryScreen()
            library.await("the card") { it.cards.size == 1 }

            eventually("the row of the mature title") {
                graph.base.history
                    .recordsFor(adult)
                    .isNotEmpty()
            }
            assertEquals(
                ContentRating.Mature,
                graph.base.history
                    .recordsFor(adult)
                    .single()
                    .contentRating,
            )
            val shown = history.await("the row") { it.rows.size == 1 }
            assertEquals(libraryKey(adult), shown.rows.single().key)
            assertTrue(shown.rows.single().coverBlurred)

            graph.base.contentPreferences.setAction(ContentRating.Mature, ContentAction.Hide)
            history.await("the row to go") { it.rows.isEmpty() }
            library.await("the card to go") { it.cards.isEmpty() }

            assertNull(history.state.rows.firstOrNull())
        }
}
