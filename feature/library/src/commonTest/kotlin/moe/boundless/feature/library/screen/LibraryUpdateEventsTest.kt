package moe.boundless.feature.library.screen

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import moe.boundless.core.common.AppError
import moe.boundless.core.model.library.LibraryUpdateProgress
import moe.boundless.core.model.library.NotRunReason
import moe.boundless.core.model.library.UpdateTrigger
import moe.boundless.data.testing.emptyUpdateReport
import moe.boundless.feature.library.LibraryEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryUpdateEventsTest {
    @Test
    fun `Refresh runs a manual check and lets go of the spinner after two and a half seconds`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(3)
            f.settle()
            f.runner.hold = true
            val scheduler = dispatcher.scheduler

            f.vm.onEvent(LibraryEvent.Refresh)
            f.runNow()

            assertTrue(f.state.isRefreshing)
            assertEquals(listOf(UpdateTrigger.Manual), f.runner.requests.map { it.trigger })
            assertTrue(f.state.update.running)

            scheduler.advanceTimeBy(2499)
            scheduler.runCurrent()
            assertTrue(f.state.isRefreshing)

            scheduler.advanceTimeBy(1)
            scheduler.runCurrent()
            assertFalse(f.state.isRefreshing)
            assertTrue(f.state.update.running)

            f.runner.gate.complete(Unit)
            f.settle()
            assertFalse(f.state.update.running)
            assertNull(f.state.message)
        }

    @Test
    fun `Refresh lets go at once when the check ends sooner`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(3)
            f.settle()

            f.vm.onEvent(LibraryEvent.Refresh)
            f.runNow()

            assertFalse(f.state.isRefreshing)
            assertEquals(1, f.runner.requests.size)
            assertNull(f.state.message)
        }

    @Test
    fun `a second pull while the spinner is held does not start another check`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.settle()
            f.runner.hold = true

            f.vm.onEvent(LibraryEvent.Refresh)
            f.runNow()
            f.vm.onEvent(LibraryEvent.Refresh)
            f.runNow()

            assertEquals(1, f.runner.requests.size)
        }

    @Test
    fun `a failing pull to refresh is silent`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.settle()
            f.runner.failWith = AppError.Storage("The check broke.")

            f.send(LibraryEvent.Refresh)

            assertNull(f.state.message)
            assertFalse(f.state.isRefreshing)
        }

    @Test
    fun `CheckForUpdates waits for the check and reports the counts`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.settle()
            f.runner.hold = true
            f.runner.report = emptyUpdateReport().copy(checked = 9, updated = 2, failed = 1, skipped = 3)

            f.vm.onEvent(LibraryEvent.CheckForUpdates)
            f.vm.onEvent(LibraryEvent.CheckForUpdates)
            f.runNow()
            assertNull(f.state.message)
            assertEquals(1, f.runner.requests.size)

            f.runner.gate.complete(Unit)
            f.settle()

            assertEquals("2 titles updated. 1 title couldn't be checked. 3 titles skipped.", f.state.message?.text)
            assertEquals(false, f.state.message?.isError)
            assertFalse(f.state.isRefreshing)
        }

    @Test
    fun `CheckForUpdates says the library is up to date when nothing changed`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.settle()
            f.runner.report = emptyUpdateReport().copy(checked = 4)

            f.send(LibraryEvent.CheckForUpdates)
            assertEquals("Your library is up to date.", f.state.message?.text)

            f.runner.report = emptyUpdateReport().copy(updated = 1, checked = 4)
            f.send(LibraryEvent.CheckForUpdates)
            assertEquals("1 title updated.", f.state.message?.text)
        }

    @Test
    fun `CheckForUpdates reports the reason a check did not run`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.settle()

            f.runner.report = emptyUpdateReport().copy(notRun = NotRunReason.EmptyLibrary)
            f.send(LibraryEvent.CheckForUpdates)
            assertEquals("Your library is empty, so there is nothing to check.", f.state.message?.text)

            val texts = NotRunReason.entries.map { LibraryTexts.notRun(it) }
            assertEquals(texts.size, texts.toSet().size)
            assertTrue(texts.all { it.isNotBlank() })

            f.runner.report = emptyUpdateReport().copy(notRun = NotRunReason.PowerSaving)
            f.send(LibraryEvent.CheckForUpdates)
            assertEquals(LibraryTexts.notRun(NotRunReason.PowerSaving), f.state.message?.text)
        }

    @Test
    fun `CheckForUpdates reports a failure as an error message and can be tapped again`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.settle()
            f.runner.failWith = AppError.Network("No connection.")

            f.send(LibraryEvent.CheckForUpdates)
            assertEquals("No connection.", f.state.message?.text)
            assertEquals(true, f.state.message?.isError)

            f.runner.failWith = null
            f.send(LibraryEvent.CheckForUpdates)
            assertEquals(2, f.runner.requests.size)
            assertEquals(false, f.state.message?.isError)
        }

    @Test
    fun `MessageShown clears only the message it names`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.settle()
            f.send(LibraryEvent.CheckForUpdates)
            val message = f.state.message

            f.send(LibraryEvent.MessageShown((message?.id ?: 0) + 5))
            assertEquals(message, f.state.message)

            f.send(LibraryEvent.MessageShown(message?.id ?: 0))
            assertNull(f.state.message)
        }

    @Test
    fun `the progress of a running check is the update of the state`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.settle()

            f.runner.setProgress(LibraryUpdateProgress(running = true, total = 20, done = 5, updated = 1))
            f.settle()

            assertEquals(20, f.state.update.total)
            assertEquals(5, f.state.update.done)
        }
}
