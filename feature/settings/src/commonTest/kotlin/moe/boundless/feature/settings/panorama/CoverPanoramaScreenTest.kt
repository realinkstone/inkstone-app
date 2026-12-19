package moe.boundless.feature.settings.panorama

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.test.advanceUntilIdle
import moe.boundless.core.model.panorama.CoverPanoramaSettings
import moe.boundless.core.model.panorama.PanoramaLook
import moe.boundless.core.model.panorama.PanoramaSpeed
import moe.boundless.data.testing.FakeCoverPanoramaPreferences
import moe.boundless.feature.settings.runSettingsScreenTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CoverPanoramaScreenTest {
    private fun model(
        store: ViewModelStore,
        prefs: FakeCoverPanoramaPreferences,
    ): CoverPanoramaViewModel {
        val factory = viewModelFactory { addInitializer(CoverPanoramaViewModel::class) { CoverPanoramaViewModel(prefs) } }
        return ViewModelProvider.create(store, factory)[CoverPanoramaViewModel::class]
    }

    @Test
    fun `the page opens off with no options`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val vm = model(store, FakeCoverPanoramaPreferences())
            dispatcher.scheduler.advanceUntilIdle()

            assertTrue(vm.state.value.isLoaded)
            assertFalse(vm.state.value.showsOptions)
            assertFalse(vm.state.value.showsSpeed)
            store.clear()
        }

    @Test
    fun `the options follow the switch and the speed follows the motion`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val prefs = FakeCoverPanoramaPreferences()
            val vm = model(store, prefs)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(CoverPanoramaEvent.SetEnabled(true))
            dispatcher.scheduler.advanceUntilIdle()
            assertTrue(vm.state.value.showsOptions)
            assertTrue(vm.state.value.showsSpeed)

            vm.onEvent(CoverPanoramaEvent.SetMotion(false))
            dispatcher.scheduler.advanceUntilIdle()
            assertTrue(vm.state.value.showsOptions)
            assertFalse(vm.state.value.showsSpeed)
            store.clear()
        }

    @Test
    fun `each choice is stored`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val prefs = FakeCoverPanoramaPreferences()
            val vm = model(store, prefs)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(CoverPanoramaEvent.SetEnabled(true))
            vm.onEvent(CoverPanoramaEvent.SetLook(PanoramaLook.Hazy))
            vm.onEvent(CoverPanoramaEvent.SetSpeed(PanoramaSpeed.Slow))
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals(CoverPanoramaSettings(enabled = true, look = PanoramaLook.Hazy, speed = PanoramaSpeed.Slow), prefs.current())
            store.clear()
        }

    @Test
    fun `the summary reads as the Flutter link row does`() {
        assertEquals("Smooth look, moving, normal speed", CoverPanoramaUiState.summaryOf(CoverPanoramaSettings()))
        assertEquals("Hazy look, still", CoverPanoramaUiState.summaryOf(CoverPanoramaSettings(look = PanoramaLook.Hazy, motion = false)))
        assertEquals(
            "Crisp look, moving, fast speed",
            CoverPanoramaUiState.summaryOf(CoverPanoramaSettings(look = PanoramaLook.Crisp, speed = PanoramaSpeed.Fast)),
        )
    }
}
