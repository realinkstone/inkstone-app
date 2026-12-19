package moe.boundless.feature.library.background

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.common.runDetached
import moe.boundless.core.model.design.ARTWORK_BLUR_DEFAULT
import moe.boundless.core.model.design.ARTWORK_OPACITY_DEFAULT
import moe.boundless.core.model.design.ARTWORK_OVERLAY_DEFAULT
import moe.boundless.core.model.design.AppearanceSettings
import moe.boundless.core.model.design.ArtworkSource
import moe.boundless.core.model.design.BackgroundStyle
import moe.boundless.core.preferences.AppearancePreferences

/**
 * State holder of the Background page, and of the app's own backdrop: the stored choices beside the artwork the source picks now.
 * Each event is one write of one setting, and a choice equal to the stored one writes nothing. The app root holds one for as long
 * as the process lives and every page behind it draws what it says.
 */
public class BackgroundViewModel internal constructor(
    private val preferences: AppearancePreferences,
    artwork: LibraryArtwork,
) : ScreenViewModel<BackgroundUiState, BackgroundEvent>() {
    private val mutableState = MutableStateFlow(BackgroundUiState())
    override val state: StateFlow<BackgroundUiState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            runDetached(onFailure = {}) {
                @OptIn(ExperimentalCoroutinesApi::class)
                val cover =
                    preferences.settings
                        .map { it.backgroundStyle to it.artworkSource }
                        .distinctUntilChanged()
                        // The plain page draws no artwork, so the Library is not asked for one.
                        .flatMapLatest { (style, source) ->
                            if (style ==
                                BackgroundStyle.Standard
                            ) {
                                flowOf(null)
                            } else {
                                artwork.observe(source)
                            }
                        }
                combine(preferences.settings, cover) { settings, image ->
                    BackgroundUiState(
                        isLoaded = true,
                        style = settings.backgroundStyle,
                        source = settings.artworkSource,
                        opacity = settings.artworkOpacity,
                        overlay = settings.artworkOverlay,
                        blur = settings.artworkBlur,
                        artwork = image,
                    )
                }.collect { mutableState.value = it }
            }
        }
    }

    override fun onEvent(event: BackgroundEvent) {
        when (event) {
            is BackgroundEvent.SetStyle -> {
                edit { it.copy(backgroundStyle = event.style) }
            }

            is BackgroundEvent.SetSource -> {
                edit { it.copy(artworkSource = event.source) }
            }

            is BackgroundEvent.SetOpacity -> {
                edit { it.copy(artworkOpacity = event.value) }
            }

            is BackgroundEvent.SetOverlay -> {
                edit { it.copy(artworkOverlay = event.value) }
            }

            is BackgroundEvent.SetBlur -> {
                edit { it.copy(artworkBlur = event.value) }
            }

            BackgroundEvent.RestoreDefaults -> {
                edit {
                    it.copy(
                        backgroundStyle = BackgroundStyle.Default,
                        artworkSource = ArtworkSource.Default,
                        artworkOpacity = ARTWORK_OPACITY_DEFAULT,
                        artworkOverlay = ARTWORK_OVERLAY_DEFAULT,
                        artworkBlur = ARTWORK_BLUR_DEFAULT,
                    )
                }
            }
        }
    }

    // Reads the stored value first, so a choice that changes nothing makes no write.
    private fun edit(change: (AppearanceSettings) -> AppearanceSettings) {
        viewModelScope.launch {
            runDetached(onFailure = {}) {
                val current = preferences.settings.first()
                if (change(current).normalized() != current) preferences.update(change)
            }
        }
    }
}
