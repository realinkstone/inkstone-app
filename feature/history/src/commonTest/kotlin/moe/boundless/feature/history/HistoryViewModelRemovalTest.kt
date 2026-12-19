package moe.boundless.feature.history

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import moe.boundless.core.common.AppError
import moe.boundless.core.model.library.HistoryClearRange
import moe.boundless.feature.history.grouping.HistoryFixture
import moe.boundless.feature.history.grouping.at
import moe.boundless.feature.history.grouping.hoursAgo
import moe.boundless.feature.history.grouping.rec
import moe.boundless.feature.history.grouping.runHistoryTest
import moe.boundless.feature.history.grouping.seriesOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HistoryViewModelRemovalTest {
    private suspend fun HistoryFixture.stored(): List<String> = fakeHistory.records.first().map { "${it.series.mangaId}/${it.chapterId}" }

    private suspend fun HistoryFixture.totalMs(): Long = fakeHistory.totalTimeReadMs.first()

    private fun HistoryFixture.solo() {
        read(
            rec("Solo", hoursAgo(3), number = 18.0, timeReadMs = 1000),
            rec("Solo", hoursAgo(2), number = 20.0, timeReadMs = 2000),
            rec("Other", hoursAgo(1), number = 1.0, timeReadMs = 4000),
        )
        settle()
    }

    @Test
    fun `removing one chapter takes its row out and offers an undo`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.solo()
            val key = "toonily:Solo"

            f.send(HistoryEvent.RemoveChapter(key, "c20"))

            assertEquals(setOf("Solo/c18", "Other/c1"), f.stored().toSet())
            val row = f.rows.first { it.title == "Solo" }
            assertEquals("c18", row.chapterId)
            assertEquals(0, row.otherChapterCount)
            val undo = assertNotNull(f.state.undo)
            assertEquals(HistoryUndoKind.Chapter, undo.kind)
            assertEquals(1, undo.removedRows)
            assertEquals(7000, f.totalMs())
        }

    @Test
    fun `an other chapter of an expanded row can be removed alone`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.solo()

            f.send(HistoryEvent.ToggleExpanded("toonily:Solo"))
            f.send(HistoryEvent.RemoveChapter("toonily:Solo", "c18"))

            val row = f.rows.first { it.title == "Solo" }
            assertEquals("c20", row.chapterId)
            assertTrue(row.otherChapters.isEmpty())
            assertEquals(HistoryUndoKind.Chapter, f.state.undo?.kind)
        }

    @Test
    fun `removing a title takes every row of it and undo puts them back`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.solo()

            f.send(HistoryEvent.RemoveTitle("toonily:Solo"))

            assertEquals(listOf("Other"), f.titles)
            val undo = assertNotNull(f.state.undo)
            assertEquals(HistoryUndoKind.Title, undo.kind)
            assertEquals(2, undo.removedRows)
            assertEquals(7000, f.totalMs())

            f.send(HistoryEvent.UndoRemoval(undo.id))

            assertEquals(listOf("Other", "Solo"), f.titles)
            assertNull(f.state.undo)
            assertEquals(7000, f.totalMs())
            assertEquals(3, f.stored().size)
        }

    @Test
    fun `undo restores the rows the way the store keeps them`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.solo()
            f.clock.set(at(2026, 6, 17, 13))

            f.send(HistoryEvent.RemoveTitle("toonily:Other"))
            f.send(HistoryEvent.UndoRemoval(assertNotNull(f.state.undo).id))

            assertEquals(1, f.history.writes.count { it.startsWith("restore") })
            assertEquals(
                at(2026, 6, 17, 13).toEpochMilliseconds(),
                f.fakeHistory.records
                    .first()
                    .first {
                        it.series == seriesOf("Other")
                    }.updatedAtEpochMillis,
            )
        }

    @Test
    fun `clearing the last two hours removes the recent rows and undo brings them back`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.read(rec("Recent", hoursAgo(1), timeReadMs = 1000), rec("Old", hoursAgo(5), timeReadMs = 2000))
            f.settle()

            f.send(HistoryEvent.Clear(HistoryClearRange.Last2Hours))

            assertEquals(listOf("Old"), f.titles)
            val undo = assertNotNull(f.state.undo)
            assertEquals(HistoryUndoKind.Range, undo.kind)
            assertEquals(3000, f.totalMs())

            f.send(HistoryEvent.UndoRemoval(undo.id))
            assertEquals(listOf("Recent", "Old"), f.titles)
            assertEquals(3000, f.totalMs())
        }

    @Test
    fun `clearing today starts at local midnight of the clock and the zone`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.read(
                rec("JustAfterMidnight", at(2026, 6, 17, 0, 30), timeReadMs = 1000),
                rec("JustBeforeMidnight", at(2026, 6, 16, 23, 30), timeReadMs = 2000),
            )
            f.settle()

            f.send(HistoryEvent.Clear(HistoryClearRange.Today))

            assertEquals(listOf("JustBeforeMidnight"), f.titles)
            assertEquals(listOf("clear Today ${at(2026, 6, 17, 0, 0).toEpochMilliseconds()}"), f.history.writes)
            assertEquals(3000, f.totalMs())

            f.send(HistoryEvent.UndoRemoval(assertNotNull(f.state.undo).id))
            assertEquals(listOf("JustAfterMidnight", "JustBeforeMidnight"), f.titles)
            assertEquals(3000, f.totalMs())
        }

    @Test
    fun `the start of today follows the clock`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.clock.set(at(2026, 6, 17, 0, 10))
            f.settle()

            f.send(HistoryEvent.Clear(HistoryClearRange.Today))

            assertEquals(listOf("clear Today ${at(2026, 6, 17, 0, 0).toEpochMilliseconds()}"), f.history.writes)
        }

    @Test
    fun `clearing titles not in the library keeps the saved ones`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.read(rec("Saved", hoursAgo(1)), rec("Loose", hoursAgo(2)))
            f.save(seriesOf("Saved"))
            f.settle()

            f.send(HistoryEvent.Clear(HistoryClearRange.NotInLibrary))

            assertEquals(listOf("Saved"), f.titles)
            assertEquals(1, f.state.undo?.removedRows)
        }

    @Test
    fun `clearing everything and undo restore the whole list and the reading time`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.solo()

            f.send(HistoryEvent.Clear(HistoryClearRange.Everything))

            assertTrue(f.rows.isEmpty())
            assertEquals(HistoryEmptyReason.NoHistory, f.state.emptyReason)
            assertEquals(0, f.totalMs())

            f.send(HistoryEvent.UndoRemoval(assertNotNull(f.state.undo).id))

            assertEquals(listOf("Other", "Solo"), f.titles)
            assertEquals(7000, f.totalMs())
        }

    @Test
    fun `clearing everything wipes the bank and undo gives it back`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.solo()
            f.send(HistoryEvent.RemoveTitle("toonily:Solo"))
            assertEquals(7000, f.totalMs())

            f.send(HistoryEvent.Clear(HistoryClearRange.Everything))
            assertEquals(0, f.totalMs())

            f.send(HistoryEvent.UndoRemoval(assertNotNull(f.state.undo).id))
            assertEquals(listOf("Other"), f.titles)
            assertEquals(7000, f.totalMs())
        }

    @Test
    fun `clearing a range with nothing in it says so and offers no undo`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.read(rec("Old", hoursAgo(30)))
            f.settle()

            f.send(HistoryEvent.Clear(HistoryClearRange.Last2Hours))

            assertEquals("Nothing to clear in that range.", f.state.message?.text)
            assertEquals(false, f.state.message?.isError)
            assertNull(f.state.undo)
            assertEquals(listOf("Old"), f.titles)
        }

    // The offer

    @Test
    fun `a newer removal replaces the offer`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.solo()

            f.send(HistoryEvent.RemoveTitle("toonily:Solo"))
            val first = assertNotNull(f.state.undo)
            f.send(HistoryEvent.RemoveTitle("toonily:Other"))
            val second = assertNotNull(f.state.undo)

            assertNotEquals(first.id, second.id)
            assertEquals(1, second.removedRows)

            f.send(HistoryEvent.UndoRemoval(first.id))
            assertTrue(f.rows.isEmpty())
            assertEquals(second, f.state.undo)

            f.send(HistoryEvent.UndoRemoval(second.id))
            assertEquals(listOf("Other"), f.titles)
            assertNull(f.state.undo)
        }

    @Test
    fun `dismissing the offer forgets the removal`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.solo()
            f.send(HistoryEvent.RemoveTitle("toonily:Solo"))
            val offer = assertNotNull(f.state.undo)

            f.send(HistoryEvent.UndoDismissed(offer.id + 1))
            assertEquals(offer, f.state.undo)

            f.send(HistoryEvent.UndoDismissed(offer.id))
            assertNull(f.state.undo)

            f.send(HistoryEvent.UndoRemoval(offer.id))
            assertEquals(listOf("Other"), f.titles)
            assertTrue(f.history.writes.none { it.startsWith("restore") })
        }

    @Test
    fun `an undo for an offer that is not on offer does nothing`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.solo()

            f.send(HistoryEvent.UndoRemoval(42))

            assertTrue(f.history.writes.isEmpty())
            assertNull(f.state.message)
        }

    @Test
    fun `the offer stays while the list is rebuilt around it`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.solo()
            f.send(HistoryEvent.RemoveTitle("toonily:Solo"))
            val offer = assertNotNull(f.state.undo)

            f.send(HistoryEvent.Search("oth"))
            f.read(rec("Late", hoursAgo(0)))
            f.settle()

            assertEquals(offer, f.state.undo)
        }

    // Failure

    @Test
    fun `a failing removal keeps the list and tells an error`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.solo()
            f.fakeHistory.failWith = AppError.Storage("The history could not be changed.")

            f.send(HistoryEvent.RemoveTitle("toonily:Solo"))

            assertEquals(listOf("Other", "Solo"), f.titles)
            assertNull(f.state.undo)
            assertEquals("The history could not be changed.", f.state.message?.text)
            assertEquals(true, f.state.message?.isError)
        }

    @Test
    fun `a failing clear keeps the list and tells an error`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.solo()
            f.fakeHistory.failWith = AppError.Storage("The history could not be changed.")

            f.send(HistoryEvent.Clear(HistoryClearRange.Everything))

            assertEquals(2, f.rows.size)
            assertNull(f.state.undo)
            assertEquals(true, f.state.message?.isError)
        }

    @Test
    fun `a failing undo keeps the offer and tells an error and a second try can work`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.solo()
            f.send(HistoryEvent.RemoveTitle("toonily:Solo"))
            val offer = assertNotNull(f.state.undo)
            f.fakeHistory.failWith = AppError.Storage("The history could not be changed.")

            f.send(HistoryEvent.UndoRemoval(offer.id))

            assertEquals(offer, f.state.undo)
            assertEquals(true, f.state.message?.isError)
            assertEquals(listOf("Other"), f.titles)

            f.fakeHistory.failWith = null
            f.send(HistoryEvent.UndoRemoval(offer.id))
            assertEquals(listOf("Other", "Solo"), f.titles)
            assertNull(f.state.undo)
        }

    @Test
    fun `a second tap on undo restores the rows once`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.solo()
            f.send(HistoryEvent.RemoveTitle("toonily:Solo"))
            val offer = assertNotNull(f.state.undo)
            val gate = CompletableDeferred<Unit>()
            f.history.hold = gate

            f.vm.onEvent(HistoryEvent.UndoRemoval(offer.id))
            f.vm.onEvent(HistoryEvent.UndoRemoval(offer.id))
            f.settle()
            gate.complete(Unit)
            f.settle()

            assertEquals(1, f.history.writes.count { it.startsWith("restore") })
            assertEquals(7000, f.totalMs())
            assertEquals(3, f.stored().size)
        }

    // The screen goes away mid call

    @Test
    fun `a removal finishes when the holder is cleared mid call and publishes nothing`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.solo()
            val before = f.state
            val gate = CompletableDeferred<Unit>()
            f.history.hold = gate
            f.vm.onEvent(HistoryEvent.RemoveTitle("toonily:Solo"))
            f.settle()
            assertEquals(listOf("removeTitle Solo"), f.history.writes)

            f.clear()
            gate.complete(Unit)
            f.settle()

            assertEquals(listOf("Other/c1"), f.stored())
            assertEquals(before, f.state)
            assertEquals(7000, f.totalMs())
        }

    @Test
    fun `an undo finishes when the holder is cleared mid call`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.solo()
            f.send(HistoryEvent.RemoveTitle("toonily:Solo"))
            val offer = assertNotNull(f.state.undo)
            val gate = CompletableDeferred<Unit>()
            f.history.hold = gate
            f.vm.onEvent(HistoryEvent.UndoRemoval(offer.id))
            f.settle()

            f.clear()
            gate.complete(Unit)
            f.settle()

            assertEquals(3, f.stored().size)
            assertEquals(7000, f.totalMs())
        }

    @Test
    fun `a clear finishes when the holder is cleared mid call`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.solo()
            val gate = CompletableDeferred<Unit>()
            f.history.hold = gate
            f.vm.onEvent(HistoryEvent.Clear(HistoryClearRange.Everything))
            f.settle()

            f.clear()
            gate.complete(Unit)
            f.settle()

            assertTrue(f.stored().isEmpty())
            assertFalse(f.history.writes.isEmpty())
        }
}
