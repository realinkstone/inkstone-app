package moe.boundless.feature.library.tabs

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.model.library.UpcomingSettings
import moe.boundless.core.preferences.UpcomingPreferences
import moe.boundless.data.library.CategoryRepository
import moe.boundless.data.library.LibraryPages

/**
 * State holder of the Upcoming settings page: what the tab predicts and what it leaves out, with the shelves, the sources and the
 * hidden titles the reader can switch. Every change is one atomic write to the store the tab reads, so the tab follows at once, and
 * a write finishes even when the reader leaves the page.
 */
public class UpcomingSettingsViewModel internal constructor(
    private val preferences: UpcomingPreferences,
    categories: CategoryRepository,
    private val pages: LibraryPages,
) : ScreenViewModel<UpcomingSettingsUiState, UpcomingSettingsEvent>() {
    private val mutableState = MutableStateFlow(UpcomingSettingsUiState())
    override val state: StateFlow<UpcomingSettingsUiState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(preferences.settings, categories.summaries, pages.changes.onStart { emit(Unit) }) { settings, shelves, _ ->
                settings to
                    shelves
            }.collect { (settings, shelves) ->
                val sources = (pages.sourceOptions() as? Outcome.Success)?.value.orEmpty()
                mutableState.update {
                    UpcomingSettingsUiState(
                        isLoaded = true,
                        settings = settings,
                        horizonChoices = settings.horizonChoices(),
                        backlogChoices = settings.backlogChoices(),
                        shelves =
                            shelves.map {
                                UpcomingShelfRow(
                                    it.category.id,
                                    it.category.name,
                                    it.titleCount,
                                    it.category.id in settings.skippedCategoryIds,
                                )
                            },
                        sources =
                            sources.map {
                                UpcomingSourceRow(
                                    it.sourceId,
                                    it.label,
                                    it.titleCount,
                                    it.sourceId in settings.skippedSourceIds,
                                )
                            },
                        hiddenTitles =
                            settings.hiddenTitles
                                .map {
                                    HiddenTitleRow(
                                        it.key,
                                        it.value,
                                    )
                                }.sortedBy { it.title.lowercase() },
                        isCustom = settings != UpcomingSettings(),
                    )
                }
            }
        }
    }

    override fun onEvent(event: UpcomingSettingsEvent) {
        when (event) {
            is UpcomingSettingsEvent.SetHorizon -> {
                edit { it.copy(horizonDays = event.days) }
            }

            is UpcomingSettingsEvent.SetMinimumConfidence -> {
                edit { it.copy(minimumConfidence = event.confidence) }
            }

            is UpcomingSettingsEvent.SetShowOverdue -> {
                edit { it.copy(showOverdue = event.enabled) }
            }

            is UpcomingSettingsEvent.SetShowStalled -> {
                edit { it.copy(showStalled = event.enabled) }
            }

            is UpcomingSettingsEvent.SetOnlyStarted -> {
                edit { it.copy(onlyStarted = event.enabled) }
            }

            is UpcomingSettingsEvent.SetMaxBacklog -> {
                edit { it.copy(maxBacklog = event.chapters) }
            }

            is UpcomingSettingsEvent.SetPinnedOnly -> {
                edit { it.copy(pinnedOnly = event.enabled) }
            }

            is UpcomingSettingsEvent.SetShelfSkipped -> {
                edit {
                    it.copy(
                        skippedCategoryIds =
                            if (event.skipped) {
                                it.skippedCategoryIds + event.id
                            } else {
                                it.skippedCategoryIds -
                                    event.id
                            },
                    )
                }
            }

            is UpcomingSettingsEvent.SetIncludeUncategorized -> {
                edit { it.copy(includeUncategorized = event.enabled) }
            }

            is UpcomingSettingsEvent.SetSourceSkipped -> {
                edit { it.copy(skippedSourceIds = if (event.skipped) it.skippedSourceIds + event.id else it.skippedSourceIds - event.id) }
            }

            is UpcomingSettingsEvent.ShowTitleAgain -> {
                edit { it.copy(hiddenTitles = it.hiddenTitles - event.key) }
            }

            UpcomingSettingsEvent.ShowAllTitlesAgain -> {
                edit { it.copy(hiddenTitles = emptyMap()) }
            }

            UpcomingSettingsEvent.Reset -> {
                edit { UpcomingSettings() }
            }
        }
    }

    private fun edit(change: (UpcomingSettings) -> UpcomingSettings) {
        // Started at once and finished even when the reader leaves, so a tap just before going back is not lost.
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) { withContext(NonCancellable) { preferences.update(change) } }
    }
}
