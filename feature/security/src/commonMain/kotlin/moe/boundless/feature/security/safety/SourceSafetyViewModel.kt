package moe.boundless.feature.security.safety

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.security.SafetyHideLevel
import moe.boundless.core.model.security.SafetySurface
import moe.boundless.core.model.security.SourceSafetySettings
import moe.boundless.core.model.security.TitleSafety
import moe.boundless.core.model.security.incognitoMinLevelOptions
import moe.boundless.core.preferences.SourceSafetyPreferences
import moe.boundless.data.content.ContentAccess
import moe.boundless.data.library.IncognitoSession
import moe.boundless.data.sources.state.InstalledSourceRepository

/**
 * State holder of the Source Safety page: how much each outward surface hides, the Library hide and the hidden sources, and the
 * incognito rule. Every choice is written at once. Hiding is display only and never lifts a Parental Controls block.
 *
 * Only the surfaces that exist in this app are listed. Discord presence and the home screen widget have levels in the settings (a
 * backup carries them) and join the page when their platform says it has them ([SafetySurfaceOffers]).
 */
public class SourceSafetyViewModel internal constructor(
    private val preferences: SourceSafetyPreferences,
    private val incognito: IncognitoSession,
    content: ContentAccess,
    private val installed: InstalledSourceRepository,
    private val dispatchers: DispatcherProvider,
    offers: SafetySurfaceOffers = SafetySurfaceOffers(),
) : ScreenViewModel<SourceSafetyUiState, SourceSafetyEvent>() {
    private val mutableState = MutableStateFlow(SourceSafetyUiState())
    override val state: StateFlow<SourceSafetyUiState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch(dispatchers.default) {
            val inputs = combine(preferences.settings, content.rules, installed.installed, incognito.active, ::SafetyInputs)
            combine(inputs, offers.extra) { (settings, rules, sources, active), extra ->
                val unlocked = rules.settings.unrestrictedUnlocked
                SourceSafetyUiState(
                    isLoaded = true,
                    unrestrictedUnlocked = unlocked,
                    surfaces =
                        (extra + SURFACES).map {
                            SurfaceRow(
                                it,
                                settings.levelFor(it),
                                levelOptions(unlocked, settings.levelFor(it)),
                            )
                        },
                    hideMature = settings.hideMatureFromLibrary,
                    hideRestricted = settings.hideRestrictedFromLibrary,
                    hiddenSourceCount = settings.hiddenSourceIds.size,
                    sources =
                        sources.filterNot { it.builtIn }.map { source ->
                            SafetySourceRow(
                                id = source.id,
                                name = source.name,
                                hidden = settings.isSourceHidden(source.id),
                                ratingLabel =
                                    TitleSafety
                                        .ofSource(source.effectiveRating)
                                        .takeIf {
                                            source.effectiveRating !=
                                                SourceContentRating.Safe
                                        }?.label,
                            )
                        },
                    incognitoActive = active,
                    keepIncognitoAtLaunch = settings.keepIncognitoAtLaunch,
                    incognitoRule = settings.incognitoRule,
                    incognitoMinLevel = settings.incognitoMinLevel,
                    incognitoMinOptions = incognitoMinLevelOptions(unlocked, settings.incognitoMinLevel),
                    pauseTrackers = settings.pauseTrackersWhileIncognito,
                )
            }.collect { next -> mutableState.update { next.copy(sourcesShown = it.sourcesShown) } }
        }
    }

    override fun onEvent(event: SourceSafetyEvent) {
        when (event) {
            is SourceSafetyEvent.SetLevel -> write { it.withLevel(event.surface, event.level) }
            is SourceSafetyEvent.SetHideMature -> write { it.copy(hideMatureFromLibrary = event.hide) }
            is SourceSafetyEvent.SetHideRestricted -> write { it.copy(hideRestrictedFromLibrary = event.hide) }
            is SourceSafetyEvent.SetSourceHidden -> write { it.withSourceHidden(event.sourceId, event.hidden) }
            SourceSafetyEvent.OpenSources -> mutableState.update { it.copy(sourcesShown = true) }
            SourceSafetyEvent.CloseSources -> mutableState.update { it.copy(sourcesShown = false) }
            is SourceSafetyEvent.SetIncognito -> incognito.set(event.on)
            is SourceSafetyEvent.SetKeepIncognitoAtLaunch -> write { it.copy(keepIncognitoAtLaunch = event.keep) }
            is SourceSafetyEvent.SetRule -> write { it.copy(incognitoRule = event.rule) }
            is SourceSafetyEvent.SetMinLevel -> write { it.copy(incognitoMinLevel = event.level) }
            is SourceSafetyEvent.SetPauseTrackers -> write { it.copy(pauseTrackersWhileIncognito = event.pause) }
        }
    }

    private fun write(change: (SourceSafetySettings) -> SourceSafetySettings) {
        viewModelScope.launch(dispatchers.default) { preferences.update(change) }
    }

    private data class SafetyInputs(
        val settings: SourceSafetySettings,
        val rules: ContentRules,
        val sources: List<InstalledSource>,
        val active: Boolean,
    )

    /** The surfaces the page lists, in the order of the Flutter page. */
    public companion object {
        /** The outward surfaces this app has. */
        public val SURFACES: List<SafetySurface> =
            listOf(SafetySurface.UpdateNotifications, SafetySurface.HistoryAndContinue, SafetySurface.UpdatesFeed)

        /** Off; Unrestricted only once unlocked or when already chosen, so a stored level is never unselected; Mature and Unrestricted. */
        public fun levelOptions(
            unrestrictedUnlocked: Boolean,
            current: SafetyHideLevel,
        ): List<SafetyHideLevel> =
            buildList {
                add(SafetyHideLevel.Off)
                if (unrestrictedUnlocked || current == SafetyHideLevel.Restricted) add(SafetyHideLevel.Restricted)
                add(SafetyHideLevel.MatureAndRestricted)
            }
    }
}
