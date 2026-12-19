package moe.boundless.feature.settings.cards

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.model.library.LibrarySettings
import moe.boundless.core.preferences.LibraryPreferences
import moe.boundless.data.upscale.UpscaleService

/**
 * State holder of the Library Cards page. The rail has one switch the Library already stores (Show Continue Reading), so choosing
 * Off here turns that off and keeps the style for when it comes back, and choosing a style turns it on: the two never disagree.
 */
public class LibraryCardsViewModel internal constructor(
    private val preferences: LibraryPreferences,
    /** The upscaler, or null in a build that has none: the switch is then not offered. */
    private val upscaler: UpscaleService? = null,
) : ScreenViewModel<LibraryCardsUiState, LibraryCardsEvent>() {
    private val mutableState = MutableStateFlow(LibraryCardsUiState())
    override val state: StateFlow<LibraryCardsUiState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            preferences.settings.collect { settings ->
                mutableState.value =
                    LibraryCardsUiState(
                        isLoaded = true,
                        displayMode = settings.displayMode,
                        density = settings.density,
                        progressReadout = settings.progressReadout,
                        progressStyle = settings.progressStyle,
                        continueRail = settings.continueRailStyle.takeIf { settings.showContinueRail },
                        railStyleKept = settings.continueRailStyle,
                        browseGridScale = settings.browseGridScale,
                        warnOnDuplicateAdd = settings.warnOnDuplicateAdd,
                        openDownloadedWhenOffline = settings.openDownloadedWhenOffline,
                        upscaleCovers = settings.upscaleCovers,
                        offersUpscale = upscaler?.status?.value?.coversAvailable == true,
                    )
            }
        }
    }

    override fun onEvent(event: LibraryCardsEvent) {
        viewModelScope.launch {
            when (event) {
                is LibraryCardsEvent.SetDisplayMode -> {
                    preferences.update { it.copy(displayMode = event.mode) }
                }

                is LibraryCardsEvent.SetDensity -> {
                    preferences.update { it.copy(density = event.density) }
                }

                is LibraryCardsEvent.SetReadout -> {
                    preferences.update { it.copy(progressReadout = event.readout) }
                }

                is LibraryCardsEvent.SetProgressStyle -> {
                    preferences.update { it.copy(progressStyle = event.style) }
                }

                is LibraryCardsEvent.SetRail -> {
                    preferences.update {
                        it.copy(showContinueRail = event.style != null, continueRailStyle = event.style ?: it.continueRailStyle)
                    }
                }

                is LibraryCardsEvent.SetBrowseScale -> {
                    preferences.update { it.copy(browseGridScale = LibrarySettings.clampBrowseScale(event.scale)) }
                }

                is LibraryCardsEvent.SetOpenDownloadedWhenOffline -> {
                    preferences.update { it.copy(openDownloadedWhenOffline = event.on) }
                }

                is LibraryCardsEvent.SetWarnOnDuplicateAdd -> {
                    preferences.update { it.copy(warnOnDuplicateAdd = event.on) }
                }

                is LibraryCardsEvent.SetUpscaleCovers -> {
                    preferences.update { it.copy(upscaleCovers = event.on) }
                }
            }
        }
    }
}
