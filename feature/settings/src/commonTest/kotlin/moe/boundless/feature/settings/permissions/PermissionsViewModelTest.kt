package moe.boundless.feature.settings.permissions

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.advanceUntilIdle
import moe.boundless.feature.settings.runSettingsScreenTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private class FakePermissions(
    var reports: List<PermissionReport>,
    /** What the reader says when the system asks: these become allowed, any other becomes refused. */
    var allows: Set<PermissionId> = emptySet(),
) : PermissionsPlatform {
    val requested = mutableListOf<PermissionId>()
    val opened = mutableListOf<PermissionId>()
    var checks = 0

    /** The system's question stays on screen until this is completed. */
    var question: CompletableDeferred<Unit>? = null

    /** The next reads wait for these, one each, before they answer. */
    val holds = ArrayDeque<CompletableDeferred<List<PermissionReport>>>()

    override suspend fun check(): List<PermissionReport> {
        checks++
        return holds.removeFirstOrNull()?.await() ?: reports
    }

    override suspend fun request(id: PermissionId): Boolean {
        requested += id
        question?.await()
        val granted = id in allows
        reports =
            reports.map {
                when {
                    it.id != id -> it
                    granted -> it.copy(status = PermissionStatus.Granted, canPrompt = false, canOpenSettings = false)
                    else -> it.copy(status = PermissionStatus.Denied, canPrompt = false, canOpenSettings = true)
                }
            }
        return granted
    }

    override fun openSettings(id: PermissionId) {
        opened += id
    }
}

private fun report(
    id: PermissionId,
    status: PermissionStatus,
    canPrompt: Boolean = false,
    canOpenSettings: Boolean = false,
) = PermissionReport(id, status, canPrompt, canOpenSettings)

class PermissionsViewModelTest {
    private fun make(
        store: ViewModelStore,
        platform: PermissionsPlatform,
    ): PermissionsViewModel {
        val factory = viewModelFactory { addInitializer(PermissionsViewModel::class) { PermissionsViewModel(platform) } }
        return ViewModelProvider.create(store, factory)[PermissionsViewModel::class]
    }

    @Test
    fun `the page lists the rows in order with what each offers and counts the ones that need the reader`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val platform =
                FakePermissions(
                    listOf(
                        report(PermissionId.Camera, PermissionStatus.NotAsked, canPrompt = true, canOpenSettings = true),
                        report(PermissionId.Notifications, PermissionStatus.Denied, canOpenSettings = true),
                        report(PermissionId.Background, PermissionStatus.Limited, canOpenSettings = true),
                        report(PermissionId.Photos, PermissionStatus.Granted),
                    ),
                )
            val vm = make(store, platform)
            assertFalse(vm.state.value.isLoaded)
            dispatcher.scheduler.advanceUntilIdle()

            val state = vm.state.value
            assertTrue(state.isLoaded)
            assertEquals(
                listOf(
                    PermissionItem(PermissionId.Notifications, PermissionStatus.Denied, PermissionAction.OpenSettings),
                    PermissionItem(PermissionId.Background, PermissionStatus.Limited, PermissionAction.OpenSettings),
                    PermissionItem(PermissionId.Photos, PermissionStatus.Granted, PermissionAction.NoAction),
                    PermissionItem(PermissionId.Camera, PermissionStatus.NotAsked, PermissionAction.Allow),
                ),
                state.items,
            )
            assertEquals(2, state.attention)
            store.clear()
        }

    @Test
    fun `a platform with nothing to read shows an empty page that needs no one`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val vm = make(store, NoPermissionsPlatform)
            dispatcher.scheduler.advanceUntilIdle()

            val state = vm.state.value
            assertTrue(state.isLoaded)
            assertTrue(state.items.isEmpty())
            assertEquals(0, state.attention)
            store.clear()
        }

    @Test
    fun `allowing shows the question and the row turns on`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val platform =
                FakePermissions(
                    listOf(report(PermissionId.Notifications, PermissionStatus.NotAsked, canPrompt = true)),
                    allows = setOf(PermissionId.Notifications),
                )
            val vm = make(store, platform)
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(1, vm.state.value.attention)

            vm.onEvent(PermissionsEvent.Request(PermissionId.Notifications))
            dispatcher.scheduler.advanceUntilIdle()

            val state = vm.state.value
            assertEquals(listOf(PermissionId.Notifications), platform.requested)
            assertEquals(PermissionStatus.Granted, state.items.single().status)
            assertEquals(PermissionAction.NoAction, state.items.single().action)
            assertEquals(0, state.attention)
            assertFalse(state.busy)
            store.clear()
        }

    @Test
    fun `a refused question leaves a row that opens the settings`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val platform = FakePermissions(listOf(report(PermissionId.Camera, PermissionStatus.NotAsked, canPrompt = true)))
            val vm = make(store, platform)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(PermissionsEvent.Request(PermissionId.Camera))
            dispatcher.scheduler.advanceUntilIdle()

            val state = vm.state.value
            val row = state.items.single()
            assertEquals(PermissionStatus.Denied, row.status)
            assertEquals(PermissionAction.OpenSettings, row.action)
            assertEquals(1, state.attention)
            store.clear()
        }

    @Test
    fun `the buttons wait while the question is on screen`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val platform =
                FakePermissions(
                    listOf(
                        report(PermissionId.Photos, PermissionStatus.NotAsked, canPrompt = true),
                        report(PermissionId.Camera, PermissionStatus.NotAsked, canPrompt = true),
                    ),
                )
            platform.question = CompletableDeferred()
            val vm = make(store, platform)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(PermissionsEvent.Request(PermissionId.Photos))
            dispatcher.scheduler.advanceUntilIdle()
            assertTrue(vm.state.value.busy)

            vm.onEvent(PermissionsEvent.Request(PermissionId.Camera))
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(listOf(PermissionId.Photos), platform.requested)

            platform.question?.complete(Unit)
            dispatcher.scheduler.advanceUntilIdle()
            assertFalse(vm.state.value.busy)
            store.clear()
        }

    @Test
    fun `opening the settings goes to the platform and changes nothing here`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val platform = FakePermissions(listOf(report(PermissionId.Notifications, PermissionStatus.Denied, canOpenSettings = true)))
            val vm = make(store, platform)
            dispatcher.scheduler.advanceUntilIdle()
            val before = vm.state.value

            vm.onEvent(PermissionsEvent.OpenSettings(PermissionId.Notifications))
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals(listOf(PermissionId.Notifications), platform.opened)
            assertEquals(before, vm.state.value)
            store.clear()
        }

    @Test
    fun `coming back to the front reads the permissions again`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val platform = FakePermissions(listOf(report(PermissionId.Notifications, PermissionStatus.Denied, canOpenSettings = true)))
            val vm = make(store, platform)
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(1, vm.state.value.attention)
            val reads = platform.checks

            platform.reports = listOf(report(PermissionId.Notifications, PermissionStatus.Granted))
            vm.onEvent(PermissionsEvent.Resumed)
            dispatcher.scheduler.advanceUntilIdle()

            val state = vm.state.value
            assertEquals(reads + 1, platform.checks)
            assertEquals(PermissionStatus.Granted, state.items.single().status)
            assertEquals(0, state.attention)
            store.clear()
        }

    @Test
    fun `a read that finishes late does not replace a newer one`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val older = CompletableDeferred<List<PermissionReport>>()
            val platform = FakePermissions(listOf(report(PermissionId.Notifications, PermissionStatus.Granted)))
            platform.holds += older
            val vm = make(store, platform)
            dispatcher.scheduler.advanceUntilIdle()
            assertFalse(vm.state.value.isLoaded)

            vm.onEvent(PermissionsEvent.Resumed)
            dispatcher.scheduler.advanceUntilIdle()
            val shown = vm.state.value
            assertEquals(PermissionStatus.Granted, shown.items.single().status)

            older.complete(listOf(report(PermissionId.Notifications, PermissionStatus.Denied)))
            dispatcher.scheduler.advanceUntilIdle()

            val state = vm.state.value
            assertEquals(PermissionStatus.Granted, state.items.single().status)
            assertEquals(0, state.attention)
            store.clear()
        }
}
