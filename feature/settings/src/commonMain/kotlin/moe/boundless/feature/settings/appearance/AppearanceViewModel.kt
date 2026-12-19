package moe.boundless.feature.settings.appearance

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.common.UserMessage
import moe.boundless.core.common.runDetached
import moe.boundless.core.model.design.AccentPalettes
import moe.boundless.core.model.design.AppearanceSettings
import moe.boundless.core.model.design.ChromeFinish
import moe.boundless.core.model.design.GlassTier
import moe.boundless.core.model.design.LookEnvironment
import moe.boundless.core.model.design.ResolvedLook
import moe.boundless.core.model.design.normalizeUiTextScale
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.model.navigation.NavBarStyle
import moe.boundless.core.model.navigation.NavLayout
import moe.boundless.core.preferences.AppearancePreferences
import moe.boundless.core.preferences.NavBarStylePreferences
import moe.boundless.core.preferences.NavLayoutPreferences

private const val SAVE_FAILED = "Could not save that setting."
private const val LOAD_FAILED = "Could not read the appearance settings."

/**
 * State holder of the Appearance page. It shows the stored choices beside the look they produce, and turns each event into one
 * write of one setting. A choice equal to the stored one writes nothing. The store is the truth, so a restore or a change from
 * another place shows at once, and the look comes from [LookService] so the preview is exactly what the app draws.
 */
public class AppearanceViewModel internal constructor(
    private val preferences: AppearancePreferences,
    service: LookService,
    private val hub: LookEnvironmentHub,
    private val navBar: NavBarStylePreferences? = null,
    navLayout: NavLayoutPreferences? = null,
) : ScreenViewModel<AppearanceUiState, AppearanceEvent>() {
    private val mutableState = MutableStateFlow(AppearanceUiState())
    override val state: StateFlow<AppearanceUiState> = mutableState.asStateFlow()

    private val ids = IdSequence()

    init {
        viewModelScope.launch {
            runDetached(onFailure = { post(LOAD_FAILED) }) {
                val bar = navBar?.style ?: flowOf(NavBarStyle.Default)
                val tabs = navLayout?.layout ?: flowOf(NavLayout())
                val base = combine(preferences.settings, service.look, hub.environment, bar, ::stateOf)
                combine(base, tabs) { loaded, layout -> loaded.copy(barTabs = layout.barTabs()) }.collect { loaded ->
                    mutableState.update { loaded.copy(message = it.message) }
                }
            }
        }
    }

    override fun onEvent(event: AppearanceEvent) {
        when (event) {
            is AppearanceEvent.SetAccent -> edit { it.withAccent(event.accentId) }
            is AppearanceEvent.SetDisplayMode -> edit { it.copy(mode = event.mode) }
            is AppearanceEvent.SetLook -> edit { it.copy(finish = event.finish) }
            is AppearanceEvent.SetReduceEffects -> edit { it.copy(reduceVisualEffects = event.enabled) }
            is AppearanceEvent.SetFont -> edit { it.copy(uiFont = event.font) }
            is AppearanceEvent.SetBrowseLayout -> edit { it.copy(browseLayout = event.layout) }
            is AppearanceEvent.SetBrowseStart -> edit { it.copy(browseStart = event.start) }
            is AppearanceEvent.SetShowAllSources -> edit { it.copy(showAllSources = event.shown) }
            is AppearanceEvent.SetCatalogueRow -> edit { it.copy(catalogue = it.catalogue.withRow(event.row, event.shown)) }
            is AppearanceEvent.SetCatalogueGenreRows -> edit { it.copy(catalogue = it.catalogue.copy(genreRows = event.count)) }
            is AppearanceEvent.SetCatalogueRowSize -> edit { it.copy(catalogue = it.catalogue.copy(rowSize = event.count)) }
            is AppearanceEvent.SetCatalogueCoverSize -> edit { it.copy(catalogue = it.catalogue.copy(coverSize = event.size)) }
            is AppearanceEvent.SetCatalogueSourceBadge -> edit { it.copy(catalogue = it.catalogue.copy(sourceBadge = event.shown)) }
            is AppearanceEvent.SetCatalogueAltTitles -> edit { it.copy(catalogue = it.catalogue.copy(matchAltTitles = event.enabled)) }
            is AppearanceEvent.SetCatalogueEdgeBlur -> edit { it.copy(catalogue = it.catalogue.copy(edgeBlur = event.blur)) }
            is AppearanceEvent.SetDynamicCoverAccent -> edit { it.copy(dynamicCoverAccentEnabled = event.enabled) }
            is AppearanceEvent.SetLaunchFlip -> edit { it.copy(launchFlip = event.enabled) }
            is AppearanceEvent.SetCompactTops -> edit { it.copy(compactTops = event.enabled) }
            is AppearanceEvent.SetTextScale -> edit { it.copy(uiTextScale = normalizeUiTextScale(event.scale)) }
            is AppearanceEvent.SetCoverFly -> edit { it.copy(coverFlyEnabled = event.enabled) }
            is AppearanceEvent.SetProgressWeight -> edit { it.copy(progressWeight = event.weight) }
            is AppearanceEvent.SetProgressStyle -> edit { it.copy(progressStyle = event.style) }
            is AppearanceEvent.SetNavBarStyle -> setNavBar(event.style)
            is AppearanceEvent.MessageShown -> mutableState.update { if (it.message?.id == event.id) it.copy(message = null) else it }
        }
    }

    // Stores the old Nova name as Nova. An unknown id, or Wallpaper without a system color, changes nothing.
    private fun AppearanceSettings.withAccent(requested: String): AppearanceSettings {
        val wanted = AccentPalettes.canonicalId(requested)
        val isWallpaper = wanted == AccentPalettes.WALLPAPER_ID
        val offered =
            AccentPalettes.byId(wanted) != null || wanted in AccentPalettes.MINT_ONLY_IDS ||
                (isWallpaper && wallpaperOffered(hub.environment.value, this))
        return if (wanted == null || !offered || AccentPalettes.canonicalId(accentId) == wanted) this else copy(accentId = wanted)
    }

    // Reads the stored value first, so a choice that changes nothing makes no write even before the first emission arrived.
    private fun edit(change: (AppearanceSettings) -> AppearanceSettings) {
        viewModelScope.launch {
            runDetached(onFailure = { post(SAVE_FAILED) }) {
                val current = preferences.settings.first()
                if (change(current) != current) preferences.update(change)
            }
        }
    }

    private fun setNavBar(style: NavBarStyle) {
        val store = navBar ?: return
        viewModelScope.launch {
            runDetached(onFailure = { post(SAVE_FAILED) }) { if (store.style.first() != style) store.setStyle(style) }
        }
    }

    private fun post(text: String) {
        val message = UserMessage(id = ids.next(), text = text, isError = true)
        mutableState.update { it.copy(message = message) }
    }
}

private fun stateOf(
    settings: AppearanceSettings,
    look: ResolvedLook,
    environment: LookEnvironment,
    navBarStyle: NavBarStyle,
): AppearanceUiState {
    val supported = liquidGlassSupported(environment)
    return AppearanceUiState(
        settings = settings,
        look = look,
        wallpaperOffered = wallpaperOffered(environment, settings),
        liquidGlassSupported = supported,
        glassHeldOff = supported && look.tier == GlassTier.Flat,
        navBarStyle = navBarStyle,
        isLoaded = true,
    )
}
