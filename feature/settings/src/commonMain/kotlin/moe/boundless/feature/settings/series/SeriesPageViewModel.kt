package moe.boundless.feature.settings.series

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.model.series.SeriesBannerLook
import moe.boundless.core.model.series.SeriesBannerPreset
import moe.boundless.core.preferences.ChapterListPreferences
import moe.boundless.core.preferences.SeriesPagePreferences

/** State holder of the Series Page page. Every change is stored as it is made, so the series page reads the same numbers. */
public class SeriesPageViewModel internal constructor(
    private val preferences: SeriesPagePreferences,
    private val chapterList: ChapterListPreferences,
) : ScreenViewModel<SeriesPageUiState, SeriesPageEvent>() {
    private val mutableState = MutableStateFlow(SeriesPageUiState())
    override val state: StateFlow<SeriesPageUiState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            val both = combine(preferences.settings, chapterList.settings) { settings, chapters -> settings to chapters }
            both.collect { (settings, chapters) ->
                val before = mutableState.value
                mutableState.value =
                    SeriesPageUiState(
                        isLoaded = true,
                        settings = settings,
                        synopsisShown = settings.synopsisExpanded(preferences.expandsSynopsisByDefault),
                        // The first read decides whether Advanced starts open; after that only a tap moves it.
                        advancedOpen = if (before.isLoaded) before.advancedOpen else settings.bannerPreset == SeriesBannerPreset.Custom,
                        chapters = chapters,
                    )
            }
        }
    }

    override fun onEvent(event: SeriesPageEvent) {
        if (event is SeriesPageEvent.ToggleAdvanced) {
            mutableState.value = mutableState.value.let { it.copy(advancedOpen = !it.advancedOpen) }
            return
        }
        viewModelScope.launch {
            when (event) {
                is SeriesPageEvent.SetBannerEnabled -> {
                    preferences.update { it.copy(bannerEnabled = event.on) }
                }

                is SeriesPageEvent.SetRange -> {
                    preferences.update { it.copy(bannerRange = event.range) }
                }

                is SeriesPageEvent.SetPreset -> {
                    preferences.update { it.withPreset(event.preset) }
                }

                is SeriesPageEvent.SetScrollLinked -> {
                    preferences.update { it.copy(bannerScrollLinked = event.on) }
                }

                is SeriesPageEvent.SetLook -> {
                    preferences.update {
                        it.copy(bannerLook = SeriesBannerLook.clamped(event.look.blur, event.look.transition, event.look.topOpacity))
                    }
                }

                SeriesPageEvent.RestoreBalanced -> {
                    preferences.update { it.withPreset(SeriesBannerPreset.Balanced) }
                }

                is SeriesPageEvent.SetSynopsisExpanded -> {
                    preferences.update { it.copy(synopsisExpandedByDefault = event.on) }
                }

                is SeriesPageEvent.SetDefaultPane -> {
                    preferences.update { it.copy(defaultPane = event.pane) }
                }

                is SeriesPageEvent.SetTapToExpandInfo -> {
                    preferences.update { it.copy(tapToExpandInfo = event.on) }
                }

                is SeriesPageEvent.SetChaptersHideRead -> {
                    chapterList.setHideRead(event.on)
                }

                is SeriesPageEvent.SetChaptersMergeDuplicates -> {
                    chapterList.setMergeDuplicates(event.on)
                }

                is SeriesPageEvent.SetChaptersNewestFirst -> {
                    chapterList.setNewestFirst(event.on)
                }

                SeriesPageEvent.ToggleAdvanced -> {}
            }
        }
    }
}
