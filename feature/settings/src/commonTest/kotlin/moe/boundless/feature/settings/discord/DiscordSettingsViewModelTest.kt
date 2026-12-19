package moe.boundless.feature.settings.discord

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.flow.first
import moe.boundless.data.testing.FakeDiscordPresencePreferences
import moe.boundless.feature.settings.runSettingsScreenTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DiscordSettingsViewModelTest {
    private fun make(
        prefs: FakeDiscordPresencePreferences,
        store: ViewModelStore,
    ): DiscordSettingsViewModel {
        val factory = viewModelFactory { addInitializer(DiscordSettingsViewModel::class) { DiscordSettingsViewModel(prefs) } }
        return ViewModelProvider.create(store, factory)[DiscordSettingsViewModel::class]
    }

    @Test
    fun `reading activity is on at first`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val vm = make(FakeDiscordPresencePreferences(), store)
            dispatcher.scheduler.advanceUntilIdle()

            assertTrue(vm.state.value.isLoaded)
            assertTrue(vm.state.value.enabled)
            store.clear()
        }

    @Test
    fun `the switch is stored at once`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val prefs = FakeDiscordPresencePreferences()
            val vm = make(prefs, store)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(DiscordSettingsEvent.SetEnabled(false))
            dispatcher.scheduler.advanceUntilIdle()

            assertFalse(vm.state.value.enabled)
            assertFalse(prefs.enabled.first())
            store.clear()
        }
}
