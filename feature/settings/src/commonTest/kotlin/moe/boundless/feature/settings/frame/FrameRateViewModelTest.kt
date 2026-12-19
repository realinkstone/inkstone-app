package moe.boundless.feature.settings.frame

import androidx.lifecycle.ViewModelStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceUntilIdle
import moe.boundless.core.model.FrameRateArea
import moe.boundless.core.model.FrameRateChoice
import moe.boundless.core.model.FrameRateSettings
import moe.boundless.core.preferences.FrameRatePreferences
import moe.boundless.feature.settings.runSettingsScreenTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private class FakeFrameRates(
    initial: FrameRateSettings = FrameRateSettings(),
) : FrameRatePreferences {
    val current = MutableStateFlow(initial)
    override val settings = current

    override suspend fun update(change: (FrameRateSettings) -> FrameRateSettings) {
        current.value = change(current.value)
    }
}

class FrameRateViewModelTest {
    private fun make(
        prefs: FrameRatePreferences,
        store: ViewModelStore,
    ): FrameRateViewModel {
        val factory =
            androidx.lifecycle.viewmodel.viewModelFactory { addInitializer(FrameRateViewModel::class) { FrameRateViewModel(prefs) } }
        return androidx.lifecycle.ViewModelProvider.create(store, factory)[FrameRateViewModel::class]
    }

    @Test
    fun `a fresh install is unlocked everywhere with a row for every area`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val vm = make(FakeFrameRates(), store)

            dispatcher.scheduler.advanceUntilIdle()

            assertTrue(vm.state.value.isLoaded)
            assertEquals(FrameRateChoice.Maximum, vm.state.value.base)
            assertEquals(
                FrameRateArea.entries,
                vm.state.value.rows
                    .map { it.area },
            )
            assertFalse(vm.state.value.isCustom)
            store.clear()
        }

    @Test
    fun `the app's choice reaches every area that has none of its own and an area's own choice wins`() =
        runSettingsScreenTest { dispatcher ->
            val prefs = FakeFrameRates()
            val store = ViewModelStore()
            val vm = make(prefs, store)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(FrameRateEvent.SetBase(FrameRateChoice.Fps60))
            vm.onEvent(FrameRateEvent.SetArea(FrameRateArea.Reader, FrameRateChoice.Fps30))
            dispatcher.scheduler.advanceUntilIdle()

            val rows =
                vm.state.value.rows
                    .associateBy { it.area }
            assertEquals(FrameRateChoice.Fps60, rows.getValue(FrameRateArea.Library).effective)
            assertEquals(null, rows.getValue(FrameRateArea.Library).own)
            assertEquals(FrameRateChoice.Fps30, rows.getValue(FrameRateArea.Reader).effective)
            assertTrue(vm.state.value.isCustom)
            assertEquals("60;reader=30", prefs.settings.first().encode())

            vm.onEvent(FrameRateEvent.SetArea(FrameRateArea.Reader, null))
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(
                FrameRateChoice.Fps60,
                vm.state.value.rows
                    .first { it.area == FrameRateArea.Reader }
                    .effective,
            )
            store.clear()
        }

    @Test
    fun `the options never offer a lock the display cannot reach and reset unlocks everything`() =
        runSettingsScreenTest { dispatcher ->
            val prefs = FakeFrameRates(FrameRateSettings(FrameRateChoice.Fps60).with(FrameRateArea.Series, FrameRateChoice.Fps30))
            val store = ViewModelStore()
            val vm = make(prefs, store)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(FrameRateEvent.SetDeviceHertz(90))
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(
                listOf(FrameRateChoice.Maximum, FrameRateChoice.Fps90, FrameRateChoice.Fps60, FrameRateChoice.Fps30),
                vm.state.value.options,
            )
            assertEquals(90, vm.state.value.deviceHertz)

            vm.onEvent(FrameRateEvent.Reset)
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(FrameRateSettings(), prefs.current.value)
            assertFalse(vm.state.value.isCustom)
            store.clear()
        }
}
