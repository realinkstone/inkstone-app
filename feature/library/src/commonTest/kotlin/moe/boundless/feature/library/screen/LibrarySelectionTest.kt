package moe.boundless.feature.library.screen

import kotlinx.coroutines.CompletableDeferred
import moe.boundless.core.common.AppError
import moe.boundless.feature.library.LibraryBulkAction
import moe.boundless.feature.library.LibraryBulkProgress
import moe.boundless.feature.library.LibraryDestination
import moe.boundless.feature.library.LibraryEvent
import moe.boundless.feature.library.LibrarySelection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LibrarySelectionTest {
    private fun LibraryFixture.picked(): Set<String> = state.selection.keys

    @Test
    fun `a long press enters selection mode with that title picked`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(4)
            f.settle()
            assertFalse(f.state.selection.active)

            f.send(LibraryEvent.StartSelection("ext:t001"))

            assertTrue(f.state.selection.active)
            assertEquals(setOf("ext:t001"), f.picked())
            assertEquals(1, f.state.selection.count)
        }

    @Test
    fun `StartSelection and ToggleSelected pick and unpick and stay in selection mode`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(4)
            f.settle()
            f.send(LibraryEvent.StartSelection("ext:t000"))

            f.send(LibraryEvent.ToggleSelected("ext:t002"))
            assertEquals(setOf("ext:t000", "ext:t002"), f.picked())

            f.send(LibraryEvent.StartSelection("ext:t002"))
            assertEquals(setOf("ext:t000"), f.picked())

            f.send(LibraryEvent.ToggleSelected("ext:t000"))
            assertTrue(f.picked().isEmpty())
            assertTrue(f.state.selection.active)
        }

    @Test
    fun `ToggleSelected outside selection mode and an unknown key change nothing`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(2)
            f.settle()

            f.send(LibraryEvent.ToggleSelected("ext:t000"))
            assertEquals(LibrarySelection(), f.state.selection)

            f.send(LibraryEvent.StartSelection("ext:missing"))
            assertEquals(LibrarySelection(), f.state.selection)

            f.send(LibraryEvent.StartSelection("ext:t000"))
            f.send(LibraryEvent.ToggleSelected("ext:missing"))
            assertEquals(setOf("ext:t000"), f.picked())
        }

    @Test
    fun `SelectAll picks the cards loaded so far and InvertSelection flips them`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(130)
            f.settle()

            f.send(LibraryEvent.SelectAll)
            assertEquals(60, f.picked().size)
            assertTrue(f.state.selection.active)

            f.send(LibraryEvent.ToggleSelected("ext:t000"))
            f.send(LibraryEvent.InvertSelection)
            assertEquals(setOf("ext:t000"), f.picked())

            f.send(LibraryEvent.ClearSelection)
            assertEquals(LibrarySelection(), f.state.selection)
        }

    @Test
    fun `a title that leaves the list leaves the selection and a new query clears it`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(4)
            f.settle()
            f.send(LibraryEvent.StartSelection("ext:t000"))
            f.send(LibraryEvent.ToggleSelected("ext:t001"))

            f.library.remove(listOf(seriesOf("t001")))
            f.settle()
            assertEquals(setOf("ext:t000"), f.picked())
            assertTrue(f.state.selection.active)

            f.send(LibraryEvent.Search("t00"))
            assertEquals(LibrarySelection(), f.state.selection)
        }

    @Test
    fun `RemoveSelected removes the titles in one call and leaves selection mode`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(4)
            f.settle()
            f.send(LibraryEvent.StartSelection("ext:t000"))
            f.send(LibraryEvent.ToggleSelected("ext:t002"))

            f.send(LibraryEvent.RemoveSelected)

            assertEquals(listOf("ext:t001", "ext:t003"), f.keys)
            assertEquals(LibrarySelection(), f.state.selection)
            assertNull(f.state.bulk)
            assertNull(f.state.message)
            assertEquals(2, f.state.totalTitles)
        }

    @Test
    fun `bulk progress shows the action and a second bulk event meanwhile is ignored`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(3)
            f.settle()
            f.send(LibraryEvent.SelectAll)
            val gate = CompletableDeferred<Unit>()
            f.libraryStore.hold = gate

            f.vm.onEvent(LibraryEvent.RemoveSelected)
            f.settle()
            assertEquals(LibraryBulkProgress(LibraryBulkAction.Remove, done = 0, total = 3), f.state.bulk)

            f.vm.onEvent(LibraryEvent.TogglePinSelected)
            f.vm.onEvent(LibraryEvent.MarkSelectedUnread)
            f.vm.onEvent(LibraryEvent.ToggleSelected("ext:t000"))
            f.vm.onEvent(LibraryEvent.SelectAll)
            f.settle()
            assertEquals(3, f.picked().size)

            gate.complete(Unit)
            f.settle()

            assertNull(f.state.bulk)
            assertTrue(f.state.cards.isEmpty())
            assertTrue(f.library.get(seriesOf("t000")) == null)
            assertTrue(f.readMarks.calls.isEmpty())
            assertEquals(0, f.state.totalTitles)
        }

    @Test
    fun `a failing remove keeps the selection and says why`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(3)
            f.settle()
            f.send(LibraryEvent.StartSelection("ext:t001"))
            f.library.failWith = AppError.Storage("The library is busy.")

            f.send(LibraryEvent.RemoveSelected)

            assertEquals(setOf("ext:t001"), f.picked())
            assertTrue(f.state.selection.active)
            assertNull(f.state.bulk)
            assertEquals("The library is busy.", f.state.message?.text)
            assertEquals(true, f.state.message?.isError)
            assertEquals(3, f.state.cards.size)
        }

    @Test
    fun `TogglePinSelected pins the titles and unpins them when all are pinned`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(3)
            f.settle()
            f.send(LibraryEvent.StartSelection("ext:t000"))
            f.send(LibraryEvent.ToggleSelected("ext:t001"))

            f.send(LibraryEvent.TogglePinSelected)
            assertEquals(listOf(true, true, false), f.state.cards.map { it.pinned })
            assertEquals("Pinned 2 titles to the top.", f.state.message?.text)
            assertEquals(false, f.state.message?.isError)
            assertEquals(LibrarySelection(), f.state.selection)

            f.send(LibraryEvent.StartSelection("ext:t000"))
            f.send(LibraryEvent.ToggleSelected("ext:t001"))
            f.send(LibraryEvent.TogglePinSelected)
            assertEquals(listOf(false, false, false), f.state.cards.map { it.pinned })
            assertEquals("Unpinned 2 titles.", f.state.message?.text)
        }

    @Test
    fun `a mixed selection pins every title`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(2)
            f.library.setPinned(listOf(seriesOf("t000")), pinned = true)
            f.settle()
            f.send(LibraryEvent.SelectAll)

            f.send(LibraryEvent.TogglePinSelected)

            assertEquals(listOf(true, true), f.state.cards.map { it.pinned })
            assertEquals("Pinned 2 titles to the top.", f.state.message?.text)
        }

    @Test
    fun `a failing pin keeps the selection`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(2)
            f.settle()
            f.send(LibraryEvent.StartSelection("ext:t000"))
            f.library.failWith = AppError.Storage("No pin today.")

            f.send(LibraryEvent.TogglePinSelected)

            assertEquals(setOf("ext:t000"), f.picked())
            assertEquals("No pin today.", f.state.message?.text)
            assertEquals(true, f.state.message?.isError)
            assertTrue(f.state.cards.none { it.pinned })
        }

    @Test
    fun `MoveSelectedToCategory asks for the assignment sheet and leaves selection mode`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(3)
            f.settle()
            f.send(LibraryEvent.StartSelection("ext:t002"))
            f.send(LibraryEvent.ToggleSelected("ext:t000"))

            f.send(LibraryEvent.MoveSelectedToCategory)

            assertEquals(
                LibraryDestination.AssignCategories(listOf(seriesOf("t000"), seriesOf("t002"))),
                f.state.navRequest?.destination,
            )
            assertEquals(LibrarySelection(), f.state.selection)
        }

    @Test
    fun `a bulk event with nothing picked does nothing`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(2)
            f.settle()
            val state = f.state

            f.send(LibraryEvent.RemoveSelected)
            f.send(LibraryEvent.TogglePinSelected)
            f.send(LibraryEvent.MarkSelectedRead)
            f.send(LibraryEvent.MarkSelectedUnread)
            f.send(LibraryEvent.MoveSelectedToCategory)

            assertEquals(state, f.state)
        }

    @Test
    fun `clearing the holder while a bulk action is held lets it finish and publishes no message`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(2)
            f.settle()
            f.send(LibraryEvent.SelectAll)
            val gate = CompletableDeferred<Unit>()
            f.libraryStore.hold = gate
            f.vm.onEvent(LibraryEvent.TogglePinSelected)
            f.settle()
            assertEquals(LibraryBulkAction.Pin, f.state.bulk?.action)

            f.clear()
            gate.complete(Unit)
            f.settle()

            assertTrue(f.library.get(seriesOf("t000"))?.pinned == true)
            assertTrue(f.library.get(seriesOf("t001"))?.pinned == true)
            assertNull(f.state.message)
            assertEquals(LibraryBulkAction.Pin, f.state.bulk?.action)
        }

    @Test
    fun `leaving selection mode is allowed while a bulk action runs and the other edits are not`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(3)
            f.settle()
            f.send(LibraryEvent.SelectAll)
            val gate = CompletableDeferred<Unit>()
            f.libraryStore.hold = gate
            f.vm.onEvent(LibraryEvent.TogglePinSelected)
            f.settle()

            f.send(LibraryEvent.InvertSelection)
            assertEquals(3, f.picked().size)
            f.send(LibraryEvent.ClearSelection)
            assertEquals(LibrarySelection(), f.state.selection)

            gate.complete(Unit)
            f.settle()
            assertNull(f.state.bulk)
            assertEquals(listOf(true, true, true), f.state.cards.map { it.pinned })
        }
}
