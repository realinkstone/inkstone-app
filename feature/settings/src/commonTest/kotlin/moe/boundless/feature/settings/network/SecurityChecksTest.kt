package moe.boundless.feature.settings.network

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.network.ConnectionTestResult
import moe.boundless.core.network.ConnectionTester
import moe.boundless.data.sources.webview.challenge.CheckPhase
import moe.boundless.data.sources.webview.challenge.SecurityChecks
import moe.boundless.data.sources.webview.challenge.SiteCheck
import moe.boundless.data.testing.FakeNetworkPreferences
import moe.boundless.feature.settings.network.security.SecurityCheckState
import moe.boundless.feature.settings.network.security.SecurityChecksEvent
import moe.boundless.feature.settings.network.security.SecurityChecksViewModel
import moe.boundless.feature.settings.network.security.SecurityOutcome
import moe.boundless.feature.settings.runSettingsScreenTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class FakeChecks : SecurityChecks {
    val rows = MutableStateFlow<List<SiteCheck>>(emptyList())
    val verified = mutableListOf<String>()
    val forgotten = mutableListOf<String>()
    var resets = 0
    var gate: CompletableDeferred<Boolean>? = null
    var forgetFails = false

    override val sites: Flow<List<SiteCheck>> = rows

    override suspend fun verify(origin: String): Boolean {
        verified += origin
        return gate?.await() ?: true
    }

    override suspend fun forget(origin: String): Outcome<Unit> {
        forgotten += origin
        return if (forgetFails) Outcome.Failure(AppError.Storage("refused")) else Outcome.Success(Unit)
    }

    override suspend fun resetMemory() {
        resets++
    }
}

private fun site(
    origin: String,
    phase: CheckPhase,
    until: Long? = null,
) = SiteCheck(origin, origin.removePrefix("https://"), phase, 0L, until)

class SecurityChecksViewModelTest {
    private fun model(
        store: ViewModelStore,
        checks: FakeChecks,
    ): SecurityChecksViewModel {
        val factory = viewModelFactory { addInitializer(SecurityChecksViewModel::class) { SecurityChecksViewModel(checks) } }
        return ViewModelProvider.create(store, factory)[SecurityChecksViewModel::class]
    }

    @Test
    fun `the sheet lists the sites in the order the checks give them and sorts them into groups`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val checks = FakeChecks()
            val vm = model(store, checks)
            dispatcher.scheduler.advanceUntilIdle()
            assertTrue(vm.state.value.isLoaded)
            assertEquals(emptyList(), vm.state.value.rows)

            checks.rows.value =
                listOf(
                    site("https://a.example", CheckPhase.NeedsYou, until = 5L),
                    site("https://b.example", CheckPhase.Checking),
                    site("https://c.example", CheckPhase.Failed),
                    site("https://d.example", CheckPhase.Verified, until = 9L),
                )
            dispatcher.scheduler.advanceUntilIdle()

            val state = vm.state.value
            assertEquals(listOf("a.example"), state.needsYou.map { it.host })
            assertEquals(listOf("b.example"), state.checking.map { it.host })
            assertEquals(listOf("c.example"), state.failed.map { it.host })
            assertEquals(listOf(SecurityCheckState.Verified), state.verified.map { it.state })
            assertEquals(9L, state.verified.single().untilEpochMillis)
            store.clear()
        }

    @Test
    fun `verifying a site shows it busy until the browser ends and a second tap waits`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val checks = FakeChecks().also { it.gate = CompletableDeferred() }
            val vm = model(store, checks)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(SecurityChecksEvent.Verify("https://a.example"))
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals("https://a.example", vm.state.value.verifying)

            vm.onEvent(SecurityChecksEvent.Verify("https://b.example"))
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(listOf("https://a.example"), checks.verified)

            checks.gate?.complete(true)
            dispatcher.scheduler.advanceUntilIdle()

            assertNull(vm.state.value.verifying)
            assertEquals(SecurityOutcome.Verified, vm.state.value.outcome)
            vm.onEvent(SecurityChecksEvent.OutcomeShown)
            assertNull(vm.state.value.outcome)
            store.clear()
        }

    @Test
    fun `a check the reader could not finish says so`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val checks = FakeChecks().also { it.gate = CompletableDeferred(false) }
            val vm = model(store, checks)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(SecurityChecksEvent.Verify("https://a.example"))
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals(SecurityOutcome.NotCleared, vm.state.value.outcome)
            store.clear()
        }

    @Test
    fun `forgetting a site says whether it worked`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val checks = FakeChecks()
            val vm = model(store, checks)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(SecurityChecksEvent.Forget("https://a.example"))
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(SecurityOutcome.Forgotten, vm.state.value.outcome)

            checks.forgetFails = true
            vm.onEvent(SecurityChecksEvent.Forget("https://b.example"))
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals(SecurityOutcome.ForgetFailed, vm.state.value.outcome)
            assertEquals(listOf("https://a.example", "https://b.example"), checks.forgotten)
            store.clear()
        }
}

class NetworkSecurityGroupTest {
    private class Idle : ConnectionTester {
        override suspend fun test(): ConnectionTestResult = ConnectionTestResult.Connected(1)
    }

    private fun model(
        store: ViewModelStore,
        prefs: FakeNetworkPreferences,
        checks: SecurityChecks?,
    ): NetworkViewModel {
        val factory = viewModelFactory { addInitializer(NetworkViewModel::class) { NetworkViewModel(prefs, Idle(), checks) } }
        return ViewModelProvider.create(store, factory)[NetworkViewModel::class]
    }

    @Test
    fun `the two switches start as Open the Browser off and Keep Sites Verified on and are stored`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val prefs = FakeNetworkPreferences()
            val vm = model(store, prefs, null)
            dispatcher.scheduler.advanceUntilIdle()
            assertFalse(vm.state.value.autoOpenSecurityChecks)
            assertTrue(vm.state.value.keepSitesVerified)

            vm.onEvent(NetworkEvent.SetAutoOpenSecurityChecks(true))
            vm.onEvent(NetworkEvent.SetKeepSitesVerified(false))
            dispatcher.scheduler.advanceUntilIdle()

            assertTrue(prefs.current().autoOpenSecurityChecks)
            assertFalse(prefs.current().keepSitesVerified)
            assertTrue(vm.state.value.autoOpenSecurityChecks)
            assertFalse(vm.state.value.keepSitesVerified)
            store.clear()
        }

    @Test
    fun `the summary counts the sites by where they stand`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val checks = FakeChecks()
            checks.rows.value =
                listOf(
                    site("https://a.example", CheckPhase.NeedsYou),
                    site("https://b.example", CheckPhase.Verified),
                    site("https://c.example", CheckPhase.Verified),
                    site("https://d.example", CheckPhase.Failed),
                    site("https://e.example", CheckPhase.Checking),
                )
            val vm = model(store, FakeNetworkPreferences(), checks)
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals(2, vm.state.value.securityVerified)
            assertEquals(1, vm.state.value.securityNeedsYou)
            assertEquals(1, vm.state.value.securityFailed)
            store.clear()
        }

    @Test
    fun `resetting the memory asks the checks and says it was done until the page has shown it`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val checks = FakeChecks()
            val vm = model(store, FakeNetworkPreferences(), checks)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(NetworkEvent.ResetSecurityMemory)
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(1, checks.resets)
            assertTrue(vm.state.value.securityMemoryReset)

            vm.onEvent(NetworkEvent.SecurityMemoryResetShown)
            assertFalse(vm.state.value.securityMemoryReset)
            store.clear()
        }

    @Test
    fun `with no web view the summary stays empty and the reset only says it was done`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val vm = model(store, FakeNetworkPreferences(), null)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(NetworkEvent.ResetSecurityMemory)
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals(0, vm.state.value.securityVerified)
            assertTrue(vm.state.value.securityMemoryReset)
            store.clear()
        }
}
