package moe.boundless.integration

import kotlinx.coroutines.flow.first
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.library.HistoryClearRange
import moe.boundless.core.model.library.libraryKey
import moe.boundless.data.library.RecordResult
import moe.boundless.feature.history.HistoryDestination
import moe.boundless.feature.history.HistoryEmptyReason
import moe.boundless.feature.history.HistoryEvent
import moe.boundless.feature.history.HistoryPhase
import moe.boundless.feature.history.HistoryRow
import moe.boundless.feature.history.HistoryUiState
import moe.boundless.feature.history.HistoryUndoKind
import moe.boundless.feature.history.RecencyBucket
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * The History tab over the real database and real QuickJS: what the recorder writes is grouped into one row per title, an
 * incognito session writes nothing, Open and Resume fetch the live chapter list of the source, a position that cannot be pinned
 * to a chapter asks which one, and a removal can be undone with the reading time it took.
 */
class HistoryFlowTest {
    private val berserk = libraryKey(Saved.berserk)
    private val vagabond = libraryKey(Saved.vagabond)

    private val HistoryUiState.rows: List<HistoryRow> get() = sections.flatMap { it.rows }

    private suspend fun RealGraph.openHistory(): Screen<HistoryUiState, HistoryEvent> {
        installFlowSource()
        val history = historyScreen()
        history.await("the empty history") { it.phase == HistoryPhase.Ready && it.emptyReason == HistoryEmptyReason.NoHistory }
        return history
    }

    @Test
    fun `reading written by the recorder is grouped into one row per title showing the furthest chapter`() =
        flowTest { graph ->
            val history = graph.openHistory()

            graph.recorder.record(session(Saved.berserk, "c2", 2.0, progressFraction = 0.4)).ok()
            graph.recorder.record(session(Saved.berserk, "c3", 3.0, progressFraction = 0.25)).ok()
            graph.clock.advance(1.seconds)
            graph.recorder.record(session(Saved.vagabond, "c1", 1.0, progressFraction = 0.6)).ok()

            val shown = history.await("both titles") { it.rows.size == 2 }
            assertEquals(2, shown.titleCount)
            assertEquals(listOf(RecencyBucket.Today), shown.sections.map { it.bucket })
            assertEquals(listOf(vagabond, berserk), shown.rows.map { it.key })
            val row = shown.rows.single { it.key == berserk }
            assertEquals("Berserk", row.title)
            assertEquals("Flow Source", row.sourceLabel)
            assertEquals("c3", row.chapterId)
            assertEquals("Chapter 3", row.chapterLabel)
            assertEquals(250, row.progressPermille)
            assertEquals(1, row.otherChapterCount)
            assertFalse(row.inLibrary)
            assertFalse(row.coverBlurred)
            assertNull(shown.emptyReason)
        }

    @Test
    fun `an incognito session and an always incognito source write nothing`() =
        flowTest { graph ->
            val history = graph.openHistory()

            graph.incognito.set(true)
            assertEquals(RecordResult.Incognito, graph.recorder.record(session(Saved.berserk, "c1", 1.0)).ok())
            graph.incognito.set(false)
            assertEquals(
                RecordResult.Incognito,
                graph.recorder.record(session(Saved.berserk, "c1", 1.0, sourceAlwaysIncognito = true)).ok(),
            )
            assertTrue(
                graph.history.records
                    .first()
                    .isEmpty(),
            )

            assertEquals(RecordResult.Recorded, graph.recorder.record(session(Saved.berserk, "c1", 1.0)).ok())
            assertEquals(listOf(berserk), history.await("the row") { it.rows.isNotEmpty() }.rows.map { it.key })
        }

    @Test
    fun `Open opens the chapter as saved and Resume moves past a finished one to the last release of the next number`() =
        flowTest { graph ->
            val history = graph.openHistory()
            graph.recorder.record(session(Saved.berserk, "c3", 3.0, progressFraction = 0.99)).ok()
            history.await("the row") { it.rows.size == 1 }

            history.send(HistoryEvent.Open(berserk))
            val open = history.await("the chapter as saved") { it.navRequest != null }
            assertEquals(HistoryDestination.OpenChapter(ChapterRef(Saved.berserk, "c3")), open.navRequest?.destination)
            history.send(HistoryEvent.NavHandled(open.navRequest!!.id))
            history.await("the request to clear") { it.navRequest == null }

            // Chapter 4 was released twice. The source lists c4 then c4b, and the later release wins.
            history.send(HistoryEvent.Resume(berserk))
            val resume = history.await("the chapter after the finished one") { it.navRequest != null }
            assertEquals(HistoryDestination.OpenChapter(ChapterRef(Saved.berserk, "c4b")), resume.navRequest?.destination)
        }

    @Test
    fun `a chapter marked read counts as finished when the title is resumed`() =
        flowTest { graph ->
            val history = graph.openHistory()
            graph.recorder.record(session(Saved.berserk, "c2", 2.0, progressFraction = 0.0)).ok()
            graph.readMarks.markRead(Saved.berserk, listOf("c2")).ok()
            val row = history.await("the row") { it.rows.size == 1 }.rows.single()
            assertEquals("c2", row.chapterId)

            history.send(HistoryEvent.Resume(berserk))

            val resume = history.await("the next chapter") { it.navRequest != null }
            assertEquals(HistoryDestination.OpenChapter(ChapterRef(Saved.berserk, "c3")), resume.navRequest?.destination)
        }

    @Test
    fun `a row whose chapter the source no longer lists asks which chapter and the answer opens it`() =
        flowTest { graph ->
            val history = graph.openHistory()
            graph.recorder.record(session(Saved.berserk, "gone", null, chapterLabel = "Chapter 4")).ok()
            history.await("the row") { it.rows.size == 1 }

            history.send(HistoryEvent.Open(berserk))

            val question = history.await("the question") { it.chapterChoices != null }.chapterChoices
            assertNotNull(question)
            assertTrue(question.ambiguous)
            assertEquals(setOf("c4", "c4b"), question.choices.map { it.chapterId }.toSet())
            assertNull(history.state.navRequest)

            history.send(HistoryEvent.ChooseChapter("c4"))
            val chosen = history.await("the chosen chapter") { it.navRequest != null }
            assertEquals(HistoryDestination.OpenChapter(ChapterRef(Saved.berserk, "c4")), chosen.navRequest?.destination)
            assertNull(chosen.chapterChoices)
        }

    @Test
    fun `removing a title offers an undo that puts its rows and its reading time back`() =
        flowTest { graph ->
            val history = graph.openHistory()
            graph.recorder.record(session(Saved.berserk, "c2", 2.0)).ok()
            graph.recorder.record(session(Saved.berserk, "c3", 3.0)).ok()
            graph.recorder.record(session(Saved.vagabond, "c1", 1.0)).ok()
            graph.recorder.addReadingTime(ChapterRef(Saved.berserk, "c3"), 90_000L, sourceAlwaysIncognito = false).ok()
            history.await("both titles") { it.rows.size == 2 }
            val total = graph.history.totalTimeReadMs.first()
            assertEquals(90_000L, total)

            history.send(HistoryEvent.RemoveTitle(berserk))

            val removed = history.await("the offer") { it.undo != null && it.rows.map { row -> row.key } == listOf(vagabond) }
            assertEquals(HistoryUndoKind.Title, removed.undo?.kind)
            assertEquals(2, removed.undo?.removedRows)
            assertEquals(total, graph.history.totalTimeReadMs.first())
            assertEquals(
                1,
                graph.history.records
                    .first()
                    .size,
            )

            history.send(HistoryEvent.UndoRemoval(removed.undo!!.id))

            val back = history.await("the rows back") { it.rows.size == 2 }
            assertEquals(setOf(berserk, vagabond), back.rows.map { it.key }.toSet())
            assertEquals("c3", back.rows.single { it.key == berserk }.chapterId)
            assertEquals(
                3,
                graph.history.records
                    .first()
                    .size,
            )
            assertEquals(total, graph.history.totalTimeReadMs.first())
            assertEquals(90_000L, graph.history.positionOf(ChapterRef(Saved.berserk, "c3"))?.timeReadMs)
        }

    @Test
    fun `clearing everything and taking the undo brings the bank and the rows back`() =
        flowTest { graph ->
            val history = graph.openHistory()
            graph.recorder.record(session(Saved.berserk, "c1", 1.0)).ok()
            graph.recorder.addReadingTime(ChapterRef(Saved.berserk, "c1"), 30_000L, sourceAlwaysIncognito = false).ok()
            history.await("the row") { it.rows.size == 1 }

            history.send(HistoryEvent.Clear(HistoryClearRange.Everything))

            val cleared =
                history.await("an empty history with an offer") {
                    it.undo != null &&
                        it.emptyReason == HistoryEmptyReason.NoHistory
                }
            assertEquals(HistoryUndoKind.Range, cleared.undo?.kind)
            assertEquals(0L, graph.history.totalTimeReadMs.first())

            history.send(HistoryEvent.UndoRemoval(cleared.undo!!.id))

            history.await("the row back") { it.rows.size == 1 }
            assertEquals(30_000L, graph.history.totalTimeReadMs.first())
        }

    @Test
    fun `a newer removal replaces the offer of an older one and a dismissed offer is forgotten`() =
        flowTest { graph ->
            val history = graph.openHistory()
            graph.recorder.record(session(Saved.berserk, "c1", 1.0)).ok()
            graph.recorder.record(session(Saved.vagabond, "c1", 1.0)).ok()
            history.await("both titles") { it.rows.size == 2 }

            history.send(HistoryEvent.RemoveChapter(berserk, "c1"))
            val first = history.await("the first offer") { it.undo?.kind == HistoryUndoKind.Chapter }.undo!!
            history.send(HistoryEvent.RemoveTitle(vagabond))
            val second = history.await("the second offer") { it.undo?.kind == HistoryUndoKind.Title }.undo!!
            assertTrue(second.id != first.id)

            // The first offer is gone: taking it does nothing.
            history.send(HistoryEvent.UndoRemoval(first.id))
            history.send(HistoryEvent.UndoDismissed(second.id))
            history.await("the offer to go and the list to empty") { it.undo == null && it.rows.isEmpty() }
            assertEquals(
                0,
                graph.history.records
                    .first()
                    .size,
            )
        }
}
