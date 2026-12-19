package moe.boundless.feature.settings.network

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.advanceUntilIdle
import moe.boundless.core.model.network.NetworkSettings
import moe.boundless.core.model.network.SYNC_WIFI_ONLY_MESSAGE
import moe.boundless.core.model.reader.NetworkClass
import moe.boundless.core.network.ConnectionTestResult
import moe.boundless.core.network.ConnectionTester
import moe.boundless.data.account.AccountState
import moe.boundless.data.account.sync.SyncAction
import moe.boundless.data.testing.FakeDownloadNetwork
import moe.boundless.data.testing.FakeNetworkPreferences
import moe.boundless.feature.settings.account.ANN_PROFILE
import moe.boundless.feature.settings.account.ANN_SESSION
import moe.boundless.feature.settings.account.AccountEvent
import moe.boundless.feature.settings.account.FakeAccounts
import moe.boundless.feature.settings.account.runAccountTest
import moe.boundless.feature.settings.runSettingsScreenTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class Steered : ConnectionTester {
    var answer: ConnectionTestResult = ConnectionTestResult.Connected(42)
    var gate: CompletableDeferred<Unit>? = null
    var calls = 0

    override suspend fun test(): ConnectionTestResult {
        calls++
        gate?.await()
        return answer
    }
}

class NetworkSettingsScreenTest {
    private fun model(
        store: ViewModelStore,
        prefs: FakeNetworkPreferences,
        tester: Steered,
    ): NetworkViewModel {
        val factory = viewModelFactory { addInitializer(NetworkViewModel::class) { NetworkViewModel(prefs, tester) } }
        return ViewModelProvider.create(store, factory)[NetworkViewModel::class]
    }

    @Test
    fun `the page opens with Wi-Fi only off and no test run`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val vm = model(store, FakeNetworkPreferences(), Steered())
            dispatcher.scheduler.advanceUntilIdle()

            assertTrue(vm.state.value.isLoaded)
            assertFalse(vm.state.value.syncWifiOnly)
            assertEquals(ConnectionTestState.Idle, vm.state.value.test)
            store.clear()
        }

    @Test
    fun `Treat This Device as Online is off at first and its switch is stored`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val prefs = FakeNetworkPreferences()
            val vm = model(store, prefs, Steered())
            dispatcher.scheduler.advanceUntilIdle()
            assertFalse(vm.state.value.assumeOnline)

            vm.onEvent(NetworkEvent.SetAssumeOnline(true))
            dispatcher.scheduler.advanceUntilIdle()

            assertTrue(vm.state.value.assumeOnline)
            assertTrue(prefs.current().assumeOnline)
            assertFalse(prefs.current().syncWifiOnly)
            store.clear()
        }

    @Test
    fun `the Wi-Fi only switch is stored`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val prefs = FakeNetworkPreferences()
            val vm = model(store, prefs, Steered())
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(NetworkEvent.SetSyncWifiOnly(true))
            dispatcher.scheduler.advanceUntilIdle()

            assertTrue(prefs.current().syncWifiOnly)
            assertTrue(vm.state.value.syncWifiOnly)
            store.clear()
        }

    @Test
    fun `a test shows testing then how long the server took`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val tester = Steered().also { it.gate = CompletableDeferred() }
            val vm = model(store, FakeNetworkPreferences(), tester)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(NetworkEvent.RunTest)
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(ConnectionTestState.Testing, vm.state.value.test)
            assertFalse(vm.state.value.canTest)

            // A second tap while one runs does nothing.
            vm.onEvent(NetworkEvent.RunTest)
            tester.gate?.complete(Unit)
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals(ConnectionTestState.Connected(42), vm.state.value.test)
            assertEquals(1, tester.calls)
            assertTrue(vm.state.value.canTest)
            store.clear()
        }

    @Test
    fun `a failed test says why`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val tester = Steered().also { it.answer = ConnectionTestResult.Failed("The connection timed out.") }
            val vm = model(store, FakeNetworkPreferences(), tester)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(NetworkEvent.RunTest)
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals(ConnectionTestState.Failed("The connection timed out."), vm.state.value.test)
            store.clear()
        }
}

/** Sync Only on Wi-Fi turns away an account sync on mobile data and nowhere else. */
class AccountSyncWifiOnlyTest {
    private val signedIn = AccountState.SignedIn(ANN_SESSION, ANN_PROFILE)

    @Test
    fun `on mobile data with the switch on a sync is turned away and never starts`() =
        runAccountTest(
            FakeAccounts(stored = signedIn),
            networkPreferences = FakeNetworkPreferences(NetworkSettings(syncWifiOnly = true)),
            network = FakeDownloadNetwork(NetworkClass.Cellular),
        ) {
            send(AccountEvent.Sync(SyncAction.PushMerge))

            assertTrue(sync.runs.isEmpty())
            val message = assertNotNull(state.message)
            assertEquals(SYNC_WIFI_ONLY_MESSAGE, message.text)
            assertTrue(message.isError)
            assertNull(state.syncing)
        }

    @Test
    fun `on Wi-Fi the same sync runs`() =
        runAccountTest(
            FakeAccounts(stored = signedIn),
            networkPreferences = FakeNetworkPreferences(NetworkSettings(syncWifiOnly = true)),
            network = FakeDownloadNetwork(NetworkClass.Wifi),
        ) {
            send(AccountEvent.Sync(SyncAction.PushMerge))

            assertEquals(listOf(SyncAction.PushMerge), sync.runs)
        }

    @Test
    fun `with the switch off mobile data does not stop a sync`() =
        runAccountTest(
            FakeAccounts(stored = signedIn),
            networkPreferences = FakeNetworkPreferences(),
            network = FakeDownloadNetwork(NetworkClass.Cellular),
        ) {
            send(AccountEvent.Sync(SyncAction.PullMerge))

            assertEquals(listOf(SyncAction.PullMerge), sync.runs)
        }

    @Test
    fun `an unknown or missing link never locks the reader out`() {
        runAccountTest(
            FakeAccounts(stored = signedIn),
            networkPreferences = FakeNetworkPreferences(NetworkSettings(syncWifiOnly = true)),
            network = FakeDownloadNetwork(NetworkClass.Other),
        ) {
            send(AccountEvent.Sync(SyncAction.PushMerge))
            assertEquals(1, sync.runs.size)
        }
        runAccountTest(
            FakeAccounts(stored = signedIn),
            networkPreferences = FakeNetworkPreferences(NetworkSettings(syncWifiOnly = true)),
            network = FakeDownloadNetwork(NetworkClass.None),
        ) {
            send(AccountEvent.Sync(SyncAction.PushMerge))
            assertEquals(1, sync.runs.size)
        }
    }
}
