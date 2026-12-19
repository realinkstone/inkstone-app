package moe.boundless.feature.settings.errorlog

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import moe.boundless.core.common.LogLevel
import moe.boundless.core.diagnostics.ErrorEntry
import moe.boundless.core.diagnostics.ErrorJournal
import moe.boundless.core.diagnostics.ReportHeader
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.testInstalled
import moe.boundless.feature.settings.runSettingsScreenTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

private class FakeJournal(
    initial: List<ErrorEntry> = emptyList(),
) : ErrorJournal {
    val current = MutableStateFlow(initial)
    override val entries: StateFlow<List<ErrorEntry>> = current
    var cleared = 0

    override suspend fun clear() {
        cleared++
        current.value = emptyList()
    }
}

private class FixedClock(
    private val at: Instant,
) : Clock {
    override fun now(): Instant = at
}

private val Noon = Instant.parse("2026-10-22T12:00:00Z")

private fun entry(
    id: Long,
    message: String = "problem $id",
    level: LogLevel = LogLevel.Error,
) = ErrorEntry(id, level, message, Noon.toEpochMilliseconds(), Noon.toEpochMilliseconds())

class ErrorLogViewModelTest {
    private fun make(
        journal: ErrorJournal,
        store: ViewModelStore,
        sources: FakeInstalledSourceRepository = FakeInstalledSourceRepository(),
    ): ErrorLogViewModel {
        val factory =
            viewModelFactory {
                addInitializer(ErrorLogViewModel::class) {
                    ErrorLogViewModel(journal, ReportHeader { listOf("App version: 3.4.0 (155)") }, sources, FixedClock(Noon))
                }
            }
        return ViewModelProvider.create(store, factory)[ErrorLogViewModel::class]
    }

    @Test
    fun `entries follow the journal`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val journal = FakeJournal(listOf(entry(2), entry(1)))
            val vm = make(journal, store)
            dispatcher.scheduler.advanceUntilIdle()

            assertTrue(vm.state.value.isLoaded)
            assertEquals(
                listOf(2L, 1L),
                vm.state.value.entries
                    .map { it.id },
            )

            journal.current.value = listOf(entry(3)) + journal.current.value
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(
                listOf(3L, 2L, 1L),
                vm.state.value.entries
                    .map { it.id },
            )
            store.clear()
        }

    @Test
    fun `an entry opens and closes`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val vm = make(FakeJournal(listOf(entry(1))), store)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(ErrorLogEvent.ToggleExpanded(1))
            assertEquals(setOf(1L), vm.state.value.expandedIds)
            vm.onEvent(ErrorLogEvent.ToggleExpanded(1))
            assertTrue(
                vm.state.value.expandedIds
                    .isEmpty(),
            )
            store.clear()
        }

    @Test
    fun `an entry that left the journal is no longer open`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val journal = FakeJournal(listOf(entry(2), entry(1)))
            val vm = make(journal, store)
            dispatcher.scheduler.advanceUntilIdle()
            vm.onEvent(ErrorLogEvent.ToggleExpanded(1))

            journal.current.value = listOf(entry(2))
            dispatcher.scheduler.advanceUntilIdle()
            assertTrue(
                vm.state.value.expandedIds
                    .isEmpty(),
            )
            store.clear()
        }

    @Test
    fun `clearing asks first and then empties the journal`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val journal = FakeJournal(listOf(entry(1)))
            val vm = make(journal, store)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(ErrorLogEvent.AskClear)
            assertTrue(vm.state.value.confirmingClear)
            vm.onEvent(ErrorLogEvent.DismissClear)
            assertFalse(vm.state.value.confirmingClear)
            assertEquals(0, journal.cleared)

            vm.onEvent(ErrorLogEvent.AskClear)
            vm.onEvent(ErrorLogEvent.ConfirmClear)
            dispatcher.scheduler.advanceUntilIdle()
            assertFalse(vm.state.value.confirmingClear)
            assertEquals(1, journal.cleared)
            assertTrue(
                vm.state.value.entries
                    .isEmpty(),
            )
            store.clear()
        }

    @Test
    fun `an empty log has nothing to clear`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val vm = make(FakeJournal(), store)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(ErrorLogEvent.AskClear)
            assertFalse(vm.state.value.confirmingClear)
            store.clear()
        }

    @Test
    fun `a report carries the header the sources and the entries`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val sources = FakeInstalledSourceRepository(listOf(testInstalled(id = "asura", version = "1.2.3")))
            val vm = make(FakeJournal(listOf(entry(1, "Source failed"))), store, sources)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(ErrorLogEvent.BuildReport(ReportPurpose.Share))
            dispatcher.scheduler.advanceUntilIdle()
            val request = assertNotNull(vm.state.value.report)
            assertEquals(ReportPurpose.Share, request.purpose)
            assertTrue(request.text.startsWith("App version: 3.4.0 (155)\nSources: asura 1.2.3\nCurrent time: 2026-10-22 12:00:00 UTC\n"))
            assertTrue(request.text.contains("(1 entry, newest first)"))
            assertTrue(request.text.contains("ERROR\nSource failed"))
            store.clear()
        }

    @Test
    fun `a second report is not built while one is waiting`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val vm = make(FakeJournal(listOf(entry(1))), store)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(ErrorLogEvent.BuildReport(ReportPurpose.Share))
            dispatcher.scheduler.advanceUntilIdle()
            val first = assertNotNull(vm.state.value.report)
            vm.onEvent(ErrorLogEvent.BuildReport(ReportPurpose.Clipboard))
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(first, vm.state.value.report)
            store.clear()
        }

    @Test
    fun `copying says so once and shared reports say nothing`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val vm = make(FakeJournal(listOf(entry(1))), store)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(ErrorLogEvent.BuildReport(ReportPurpose.Share))
            dispatcher.scheduler.advanceUntilIdle()
            vm.onEvent(ErrorLogEvent.ReportHandled(assertNotNull(vm.state.value.report).id))
            assertNull(vm.state.value.report)
            assertNull(vm.state.value.message)

            vm.onEvent(ErrorLogEvent.BuildReport(ReportPurpose.Clipboard))
            dispatcher.scheduler.advanceUntilIdle()
            vm.onEvent(ErrorLogEvent.ReportHandled(assertNotNull(vm.state.value.report).id))
            val message = assertNotNull(vm.state.value.message)
            assertEquals("Report copied", message.text)
            assertFalse(message.isError)

            vm.onEvent(ErrorLogEvent.MessageShown(message.id))
            assertNull(vm.state.value.message)
            store.clear()
        }

    @Test
    fun `a refused handoff is an error message`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val vm = make(FakeJournal(listOf(entry(1))), store)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(ErrorLogEvent.BuildReport(ReportPurpose.Clipboard))
            dispatcher.scheduler.advanceUntilIdle()
            vm.onEvent(ErrorLogEvent.ReportHandled(assertNotNull(vm.state.value.report).id, succeeded = false))
            val message = assertNotNull(vm.state.value.message)
            assertEquals("Could not copy the report", message.text)
            assertTrue(message.isError)
            store.clear()
        }

    @Test
    fun `a stale handoff is ignored`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val vm = make(FakeJournal(listOf(entry(1))), store)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(ErrorLogEvent.BuildReport(ReportPurpose.Clipboard))
            dispatcher.scheduler.advanceUntilIdle()
            val request = assertNotNull(vm.state.value.report)
            vm.onEvent(ErrorLogEvent.ReportHandled(request.id + 99))
            assertEquals(request, vm.state.value.report)
            store.clear()
        }
}
