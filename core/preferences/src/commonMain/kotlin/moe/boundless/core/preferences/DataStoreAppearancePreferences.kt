package moe.boundless.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.design.ARTWORK_BLUR_DEFAULT
import moe.boundless.core.model.design.ARTWORK_OPACITY_DEFAULT
import moe.boundless.core.model.design.ARTWORK_OVERLAY_DEFAULT
import moe.boundless.core.model.design.AccentPalettes
import moe.boundless.core.model.design.AppearanceDefaults
import moe.boundless.core.model.design.AppearanceMode
import moe.boundless.core.model.design.AppearanceSettings
import moe.boundless.core.model.design.ArtworkSource
import moe.boundless.core.model.design.BackgroundStyle
import moe.boundless.core.model.design.BrowseLayout
import moe.boundless.core.model.design.BrowseStart
import moe.boundless.core.model.design.CatalogueCoverSize
import moe.boundless.core.model.design.CatalogueEdgeBlur
import moe.boundless.core.model.design.CatalogueLayout
import moe.boundless.core.model.design.ChromeFinish
import moe.boundless.core.model.design.LookPlatform
import moe.boundless.core.model.design.OnboardingStatus
import moe.boundless.core.model.design.ProgressStyle
import moe.boundless.core.model.design.ProgressWeight
import moe.boundless.core.model.design.TEXT_SCALE_DEFAULT
import moe.boundless.core.model.design.UiFont
import moe.boundless.core.model.design.normalizeArtworkLevel
import moe.boundless.core.model.design.normalizeUiTextScale

internal class DataStoreAppearancePreferences(
    private val store: DataStore<Preferences>,
) : AppearancePreferences {
    // Other keys share this file, so without this an unrelated write would wake the root.
    override val settings: Flow<AppearanceSettings> = store.data.map { it.toSettings() }.distinctUntilChanged()

    override suspend fun update(change: (AppearanceSettings) -> AppearanceSettings) {
        store.edit { preferences ->
            val current = preferences.toSettings()
            val next = change(current).normalized()
            // Even a write equal to the current value marks the document stored, so a restore of defaults is not a first run.
            if (next != current || preferences[STORED] != true) preferences.write(next)
        }
    }

    override suspend fun ensureFirstRun(platform: LookPlatform) {
        store.edit { preferences ->
            if (preferences[STORED] != true) {
                preferences.write(AppearanceDefaults.firstRun(platform))
                preferences[ONBOARDING_COMPLETE] = false
            }
        }
    }

    // No value with settings stored is an install from before the introduction; no value and no settings is a fresh install that
    // has not stored its first run yet.
    override val onboarding: Flow<OnboardingStatus> =
        store.data
            .map { preferences ->
                when (preferences[ONBOARDING_COMPLETE]) {
                    true -> OnboardingStatus.Complete
                    false -> OnboardingStatus.Pending
                    null -> if (preferences[STORED] == true) OnboardingStatus.Complete else OnboardingStatus.Unknown
                }
            }.distinctUntilChanged()

    override suspend fun completeOnboarding() {
        store.edit { it[ONBOARDING_COMPLETE] = true }
    }

    // Each field reads on its own, so one damaged value costs only that field.
    private fun Preferences.toSettings(): AppearanceSettings =
        AppearanceSettings(
            accentId = this[ACCENT_ID]?.takeIf { it.isNotBlank() } ?: AccentPalettes.DEFAULT_ID,
            mode = AppearanceMode.parse(this[MODE]),
            finish = ChromeFinish.parse(this[FINISH]),
            reduceVisualEffects = this[REDUCE_EFFECTS] ?: false,
            uiFont = UiFont.parse(this[UI_FONT]),
            browseLayout = BrowseLayout.parse(this[BROWSE_LAYOUT]),
            browseStart = BrowseStart.parse(this[BROWSE_START]),
            showAllSources = this[SHOW_ALL_SOURCES] ?: true,
            buildWholeCatalogue = this[BUILD_WHOLE_CATALOGUE] ?: true,
            dynamicCoverAccentEnabled = this[DYNAMIC_COVER_ACCENT] ?: true,
            launchFlip = this[LAUNCH_FLIP] ?: true,
            backgroundStyle = BackgroundStyle.parse(this[BACKGROUND_STYLE]),
            artworkSource = ArtworkSource.parse(this[ARTWORK_SOURCE]),
            artworkOpacity = normalizeArtworkLevel(this[ARTWORK_OPACITY] ?: ARTWORK_OPACITY_DEFAULT),
            artworkOverlay = normalizeArtworkLevel(this[ARTWORK_OVERLAY] ?: ARTWORK_OVERLAY_DEFAULT),
            artworkBlur = normalizeArtworkLevel(this[ARTWORK_BLUR] ?: ARTWORK_BLUR_DEFAULT),
            uiTextScale = this[TEXT_SCALE]?.let(::normalizeUiTextScale) ?: TEXT_SCALE_DEFAULT,
            systemAccentSeed = this[SYSTEM_ACCENT_SEED],
            coverFlyEnabled = this[COVER_FLY] ?: true,
            compactTops = this[COMPACT_TOPS] ?: false,
            progressWeight = ProgressWeight.parse(this[PROGRESS_WEIGHT]),
            progressStyle = ProgressStyle.parse(this[PROGRESS_STYLE]),
            catalogue = toCatalogue(),
        )

    // Read on their own, a damaged value costing one choice, and snapped to the choices the page offers.
    private fun Preferences.toCatalogue(): CatalogueLayout {
        val defaults = CatalogueLayout.Default
        return CatalogueLayout(
            showLatest = this[CAT_LATEST] ?: defaults.showLatest,
            showPopular = this[CAT_POPULAR] ?: defaults.showPopular,
            showYourCatalogue = this[CAT_YOURS] ?: defaults.showYourCatalogue,
            showGenres = this[CAT_GENRES] ?: defaults.showGenres,
            genreRows = this[CAT_GENRE_ROWS] ?: defaults.genreRows,
            rowSize = this[CAT_ROW_SIZE] ?: defaults.rowSize,
            coverSize = CatalogueCoverSize.parse(this[CAT_COVER_SIZE]),
            sourceBadge = this[CAT_BADGE] ?: defaults.sourceBadge,
            edgeBlur = CatalogueEdgeBlur.parse(this[CAT_EDGE_BLUR]),
            matchAltTitles = this[CAT_ALT_TITLES] ?: defaults.matchAltTitles,
        ).normalized()
    }

    private fun MutablePreferences.writeCatalogue(layout: CatalogueLayout) {
        this[CAT_LATEST] = layout.showLatest
        this[CAT_POPULAR] = layout.showPopular
        this[CAT_YOURS] = layout.showYourCatalogue
        this[CAT_GENRES] = layout.showGenres
        this[CAT_GENRE_ROWS] = layout.genreRows
        this[CAT_ROW_SIZE] = layout.rowSize
        this[CAT_COVER_SIZE] = layout.coverSize.storedName
        this[CAT_BADGE] = layout.sourceBadge
        this[CAT_EDGE_BLUR] = layout.edgeBlur.storedName
        this[CAT_ALT_TITLES] = layout.matchAltTitles
    }

    private fun MutablePreferences.write(settings: AppearanceSettings) {
        this[ACCENT_ID] = settings.accentId
        this[MODE] = settings.mode.storedName
        this[FINISH] = settings.finish.storedName
        this[REDUCE_EFFECTS] = settings.reduceVisualEffects
        this[UI_FONT] = settings.uiFont.storedName
        this[BROWSE_LAYOUT] = settings.browseLayout.storedName
        this[BROWSE_START] = settings.browseStart.storedName
        this[SHOW_ALL_SOURCES] = settings.showAllSources
        // Written only when off, so a reader who never touched it keeps following the default.
        if (settings.buildWholeCatalogue) remove(BUILD_WHOLE_CATALOGUE) else this[BUILD_WHOLE_CATALOGUE] = false
        this[DYNAMIC_COVER_ACCENT] = settings.dynamicCoverAccentEnabled
        this[LAUNCH_FLIP] = settings.launchFlip
        this[BACKGROUND_STYLE] = settings.backgroundStyle.storedName
        this[ARTWORK_SOURCE] = settings.artworkSource.storedName
        this[ARTWORK_OPACITY] = settings.artworkOpacity
        this[ARTWORK_OVERLAY] = settings.artworkOverlay
        this[ARTWORK_BLUR] = settings.artworkBlur
        this[TEXT_SCALE] = settings.uiTextScale
        this[COVER_FLY] = settings.coverFlyEnabled
        this[COMPACT_TOPS] = settings.compactTops
        this[PROGRESS_WEIGHT] = settings.progressWeight.storedName
        this[PROGRESS_STYLE] = settings.progressStyle.storedName
        writeCatalogue(settings.catalogue)
        val seed = settings.systemAccentSeed
        if (seed == null) remove(SYSTEM_ACCENT_SEED) else this[SYSTEM_ACCENT_SEED] = seed
        this[STORED] = true
    }

    private companion object {
        val ACCENT_ID = stringPreferencesKey("appearance_accent_id")
        val MODE = stringPreferencesKey("appearance_mode")
        val FINISH = stringPreferencesKey("appearance_chrome_finish")
        val REDUCE_EFFECTS = booleanPreferencesKey("appearance_reduce_visual_effects")
        val UI_FONT = stringPreferencesKey("appearance_ui_font")
        val BROWSE_LAYOUT = stringPreferencesKey("appearance_browse_layout")
        val BROWSE_START = stringPreferencesKey("appearance_browse_start")
        val SHOW_ALL_SOURCES = booleanPreferencesKey("appearance_show_all_sources")
        val CAT_LATEST = booleanPreferencesKey("appearance_catalogue_latest")
        val CAT_POPULAR = booleanPreferencesKey("appearance_catalogue_popular")
        val CAT_YOURS = booleanPreferencesKey("appearance_catalogue_yours")
        val CAT_GENRES = booleanPreferencesKey("appearance_catalogue_genres")
        val CAT_GENRE_ROWS = intPreferencesKey("appearance_catalogue_genre_rows")
        val CAT_ROW_SIZE = intPreferencesKey("appearance_catalogue_row_size")
        val CAT_COVER_SIZE = stringPreferencesKey("appearance_catalogue_cover_size")
        val CAT_BADGE = booleanPreferencesKey("appearance_catalogue_source_badge")
        val CAT_EDGE_BLUR = stringPreferencesKey("appearance_catalogue_edge_blur")
        val CAT_ALT_TITLES = booleanPreferencesKey("appearance_catalogue_alt_titles")
        val BUILD_WHOLE_CATALOGUE = booleanPreferencesKey("appearance_build_whole_catalogue")
        val DYNAMIC_COVER_ACCENT = booleanPreferencesKey("appearance_dynamic_cover_accent")
        val LAUNCH_FLIP = booleanPreferencesKey("appearance_launch_flip")
        val COMPACT_TOPS = booleanPreferencesKey("appearance_compact_tops")
        val BACKGROUND_STYLE = stringPreferencesKey("appearance_background_style")
        val ARTWORK_SOURCE = stringPreferencesKey("appearance_artwork_source")
        val ARTWORK_OPACITY = intPreferencesKey("appearance_artwork_opacity")
        val ARTWORK_OVERLAY = intPreferencesKey("appearance_artwork_overlay")
        val ARTWORK_BLUR = intPreferencesKey("appearance_artwork_blur")
        val TEXT_SCALE = doublePreferencesKey("appearance_ui_text_scale")
        val COVER_FLY = booleanPreferencesKey("appearance_cover_fly")
        val PROGRESS_WEIGHT = stringPreferencesKey("appearance_progress_weight")
        val PROGRESS_STYLE = stringPreferencesKey("appearance_progress_style")
        val SYSTEM_ACCENT_SEED = intPreferencesKey("appearance_system_accent_seed")
        val STORED = booleanPreferencesKey("appearance_document_stored")
        val ONBOARDING_COMPLETE = booleanPreferencesKey("appearance_onboarding_complete")
    }
}
