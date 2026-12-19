package moe.boundless.feature.settings.discord

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.common.runDetached
import moe.boundless.core.preferences.DiscordPresencePreferences

/** The Discord group of Settings on the Mac: whether reading activity is shown on the reader's Discord profile. */
public data class DiscordSettingsUiState(
    val isLoaded: Boolean = false,
    val enabled: Boolean = true,
)

/** What the reader can do in the Discord group. */
public sealed interface DiscordSettingsEvent {
    /** Turns Show Reading Activity on or off. The card shows or goes at once. */
    public data class SetEnabled(
        val on: Boolean,
    ) : DiscordSettingsEvent
}

/** State holder of the Discord group: one switch, written the moment it is flipped. */
public class DiscordSettingsViewModel internal constructor(
    private val preferences: DiscordPresencePreferences,
) : ScreenViewModel<DiscordSettingsUiState, DiscordSettingsEvent>() {
    private val mutableState = MutableStateFlow(DiscordSettingsUiState())
    override val state: StateFlow<DiscordSettingsUiState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            runDetached(onFailure = {}) {
                preferences.enabled.collect { on -> mutableState.update { it.copy(isLoaded = true, enabled = on) } }
            }
        }
    }

    override fun onEvent(event: DiscordSettingsEvent) {
        when (event) {
            is DiscordSettingsEvent.SetEnabled -> viewModelScope.launch { runDetached(onFailure = {}) { preferences.setEnabled(event.on) } }
        }
    }
}
