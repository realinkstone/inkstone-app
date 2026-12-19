package moe.boundless.feature.settings.frame

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.model.FrameRateArea
import moe.boundless.core.model.FrameRateChoice
import moe.boundless.core.model.FrameRateSettings
import moe.boundless.core.preferences.FrameRatePreferences

/**
 * State holder of the Frame Rate settings: what the whole app draws at and what each area does differently. It mirrors the stored
 * settings and writes each choice at once. The display's top rate comes from the screen, which is the only one that can ask it.
 */
public class FrameRateViewModel internal constructor(
    private val preferences: FrameRatePreferences,
) : ScreenViewModel<FrameRateUiState, FrameRateEvent>() {
    private val mutableState = MutableStateFlow(FrameRateUiState())
    override val state: StateFlow<FrameRateUiState> = mutableState.asStateFlow()

    private var stored = FrameRateSettings()

    init {
        viewModelScope.launch {
            preferences.settings.collect { settings ->
                stored = settings
                mutableState.update { show(settings, it.deviceHertz) }
            }
        }
    }

    override fun onEvent(event: FrameRateEvent) {
        when (event) {
            is FrameRateEvent.SetDeviceHertz -> mutableState.update { show(stored, event.hertz) }
            is FrameRateEvent.SetBase -> write { it.copy(base = event.choice) }
            is FrameRateEvent.SetArea -> write { it.with(event.area, event.choice) }
            FrameRateEvent.Reset -> write { FrameRateSettings() }
        }
    }

    private fun write(change: (FrameRateSettings) -> FrameRateSettings) {
        viewModelScope.launch { preferences.update(change) }
    }

    private fun show(
        settings: FrameRateSettings,
        deviceHertz: Int,
    ): FrameRateUiState =
        FrameRateUiState(
            isLoaded = true,
            base = settings.base,
            rows = FrameRateArea.entries.map { FrameRateRow(it, settings.areas[it], settings.choiceFor(it)) },
            options = if (deviceHertz > 0) FrameRateChoice.offeredFor(deviceHertz) else FrameRateChoice.entries,
            deviceHertz = deviceHertz,
        )
}
