package moe.boundless.feature.settings.cards

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.preferences.LibraryPreferences

/** State holder of the Card Badges page: the switches, the corners and the extra line, all stored with the Library's preferences. */
public class CardBadgesViewModel internal constructor(
    private val preferences: LibraryPreferences,
) : ScreenViewModel<CardBadgesUiState, CardBadgesEvent>() {
    private val mutableState = MutableStateFlow(CardBadgesUiState())
    override val state: StateFlow<CardBadgesUiState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            preferences.settings.collect { settings ->
                mutableState.value =
                    CardBadgesUiState(isLoaded = true, badges = settings.badges, showExtraCardInfo = settings.showExtraCardInfo)
            }
        }
    }

    override fun onEvent(event: CardBadgesEvent) {
        viewModelScope.launch {
            when (event) {
                is CardBadgesEvent.SetBadge -> preferences.update { it.copy(badges = it.badges.withOn(event.kind, event.on)) }
                is CardBadgesEvent.SetCorner -> preferences.update { it.copy(badges = it.badges.withCorner(event.kind, event.corner)) }
                CardBadgesEvent.ResetCorners -> preferences.update { it.copy(badges = it.badges.copy(corners = emptyMap())) }
                is CardBadgesEvent.SetExtraInfo -> preferences.update { it.copy(showExtraCardInfo = event.on) }
            }
        }
    }
}
