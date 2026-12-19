package moe.boundless.feature.settings.panorama

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.preferences.CoverPanoramaPreferences

/** State holder of the Cover Panorama page. Every change is stored as it is made, so a series page reads the same choice. */
public class CoverPanoramaViewModel internal constructor(
    private val preferences: CoverPanoramaPreferences,
) : ScreenViewModel<CoverPanoramaUiState, CoverPanoramaEvent>() {
    private val mutableState = MutableStateFlow(CoverPanoramaUiState())
    override val state: StateFlow<CoverPanoramaUiState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            preferences.settings.collect { settings -> mutableState.value = CoverPanoramaUiState(isLoaded = true, settings = settings) }
        }
    }

    override fun onEvent(event: CoverPanoramaEvent) {
        viewModelScope.launch {
            when (event) {
                is CoverPanoramaEvent.SetEnabled -> preferences.update { it.copy(enabled = event.on) }
                is CoverPanoramaEvent.SetLook -> preferences.update { it.copy(look = event.look) }
                is CoverPanoramaEvent.SetMotion -> preferences.update { it.copy(motion = event.on) }
                is CoverPanoramaEvent.SetSpeed -> preferences.update { it.copy(speed = event.speed) }
            }
        }
    }
}
