package moe.boundless.integration

import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.library.libraryKey
import moe.boundless.feature.library.LibraryCard
import moe.boundless.feature.library.LibraryDestination
import moe.boundless.feature.library.LibraryEvent
import moe.boundless.feature.library.LibraryPhase
import moe.boundless.feature.library.LibraryUiState
import moe.boundless.feature.series.SeriesEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Read marks written on a series page reach the Library card and the Continue row through the real database: the card's unread
 * count and progress move with each mark, a title read to the end leaves the Continue row, and a card that was read in the
 * reader sorts before one that only has marks.
 */
class ReadMarksFlowTest {
    private val berserk = libraryKey(Saved.berserk)
    private val vagabond = libraryKey(Saved.vagabond)
    private val monster = libraryKey(Saved.monster)

    private fun LibraryUiState.card(key: String): LibraryCard = cards.single { it.key == key }

    private suspend fun RealGraph.openWithThreeSaved(): Screen<LibraryUiState, LibraryEvent> {
        installFlowSource()
        val library = libraryScreen()
        library.await("the empty library") { it.phase == LibraryPhase.Ready && it.emptyReason != null }
        listOf(Saved.berserk, Saved.vagabond, Saved.monster).forEach { saveFromPage(it) }
        library.await("the three cards") { it.cards.size == 3 }
        return library
    }

    @Test
    fun `marking chapters read on the series page moves the unread count and the progress of the card`() =
        flowTest { graph ->
            val library = graph.openWithThreeSaved()
            assertTrue(library.state.continueReading.isEmpty())
            val page = graph.series(Saved.berserk)
            page.awaitChapterList()

            page.send(SeriesEvent.MarkReadUpTo("c3"))
            val three = library.await("three chapters read") { it.card(berserk).readChapters == 3 }.card(berserk)
            assertEquals(3, three.unreadChapters)
            assertEquals(6, three.knownChapters)
            assertEquals(500, three.progressPermille)

            page.send(SeriesEvent.SetChapterRead("c4", true))
            val four = library.await("four chapters read") { it.card(berserk).readChapters == 4 }.card(berserk)
            assertEquals(2, four.unreadChapters)
            assertEquals(666, four.progressPermille)

            page.send(SeriesEvent.SetChapterRead("c4", false))
            assertEquals(3, library.await("a mark taken back") { it.card(berserk).readChapters == 3 }.card(berserk).unreadChapters)

            page.send(SeriesEvent.MarkAllRead)
            val finished = library.await("every chapter read") { it.card(berserk).readChapters == 6 }.card(berserk)
            assertEquals(0, finished.unreadChapters)
            assertEquals(1000, finished.progressPermille)

            page.send(SeriesEvent.MarkAllUnread)
            val unread = library.await("every mark taken back") { it.card(berserk).readChapters == 0 }.card(berserk)
            assertEquals(6, unread.unreadChapters)
            assertEquals(0, unread.progressPermille)
            // Vagabond and Monster were never touched.
            assertEquals(2, library.state.card(vagabond).unreadChapters)
            assertEquals(1, library.state.card(monster).unreadChapters)
        }

    @Test
    fun `a title read in part joins the Continue row and one read to the end leaves it`() =
        flowTest { graph ->
            val library = graph.openWithThreeSaved()
            val page = graph.series(Saved.berserk)
            page.awaitChapterList()

            page.send(SeriesEvent.MarkReadUpTo("c2"))
            val row = library.await("the Continue row") { it.continueReading.isNotEmpty() }.continueReading
            assertEquals(listOf(berserk), row.map { it.key })
            assertEquals("Berserk", row.single().title)
            assertEquals(333, row.single().progressPermille)

            page.send(SeriesEvent.MarkAllRead)
            assertTrue(library.await("the finished title to leave the row") { it.continueReading.isEmpty() }.continueReading.isEmpty())
            assertEquals(1000, library.state.card(berserk).progressPermille)
        }

    @Test
    fun `the Continue row lists a title with history before one that only has marks and opens each the way it should`() =
        flowTest { graph ->
            val library = graph.openWithThreeSaved()
            val page = graph.series(Saved.berserk)
            page.awaitChapterList()
            page.send(SeriesEvent.MarkReadUpTo("c2"))
            library.await("marks only") { it.continueReading.map { card -> card.key } == listOf(berserk) }

            graph.recorder.record(session(Saved.vagabond, "c1", 1.0, progressFraction = 0.5)).ok()
            val row =
                library
                    .await("history first") {
                        it.continueReading.map { card ->
                            card.key
                        } == listOf(vagabond, berserk)
                    }.continueReading
            // Half of the first of two chapters.
            assertEquals(250, row.first().progressPermille)

            library.send(LibraryEvent.Resume(berserk))
            val page2 = library.await("the page of the title with marks only") { it.navRequest != null }
            assertEquals(LibraryDestination.OpenSeries(Saved.berserk), page2.navRequest?.destination)
            library.send(LibraryEvent.NavHandled(page2.navRequest!!.id))
            library.await("the request to clear") { it.navRequest == null }

            library.send(LibraryEvent.Resume(vagabond))
            val chapter = library.await("the chapter to continue at") { it.navRequest != null }
            assertEquals(LibraryDestination.OpenChapter(ChapterRef(Saved.vagabond, "c1")), chapter.navRequest?.destination)
        }

    @Test
    fun `a chapter finished in the reader moves on to the next one when the title is continued`() =
        flowTest { graph ->
            val library = graph.openWithThreeSaved()
            graph.recorder.record(session(Saved.vagabond, "c1", 1.0, progressFraction = 0.995)).ok()
            library.await("the title in the Continue row") { it.continueReading.map { card -> card.key } == listOf(vagabond) }

            library.send(LibraryEvent.Resume(vagabond))

            val next = library.await("the next chapter") { it.navRequest != null }
            assertEquals(LibraryDestination.OpenChapter(ChapterRef(Saved.vagabond, "c2")), next.navRequest?.destination)
        }
}
