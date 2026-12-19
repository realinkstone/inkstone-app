package moe.boundless.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.series.SeriesBannerLook
import moe.boundless.core.model.series.SeriesBannerRange
import moe.boundless.core.model.series.SeriesDefaultPane
import moe.boundless.core.model.series.SeriesPageSettings

internal class DataStoreSeriesPagePreferences(
    private val store: DataStore<Preferences>,
    override val expandsSynopsisByDefault: Boolean = false,
) : SeriesPagePreferences {
    override val settings: Flow<SeriesPageSettings> = store.data.map { read(it) }.distinctUntilChanged()

    override suspend fun update(change: (SeriesPageSettings) -> SeriesPageSettings) {
        store.edit { prefs ->
            val next = change(read(prefs))
            prefs[ENABLED] = next.bannerEnabled
            prefs[RANGE] = next.bannerRange.storedName
            prefs[BLUR] = next.bannerLook.blur.coerceIn(SeriesBannerLook.MIN, SeriesBannerLook.MAX)
            prefs[TOP_OPACITY] = next.bannerLook.topOpacity.coerceIn(SeriesBannerLook.MIN, SeriesBannerLook.MAX)
            prefs[TRANSITION] = next.bannerLook.transition.coerceIn(SeriesBannerLook.MIN, SeriesBannerLook.MAX)
            prefs[LINKED] = next.bannerScrollLinked
            val synopsis = next.synopsisExpandedByDefault
            if (synopsis == null) prefs.remove(SYNOPSIS) else prefs[SYNOPSIS] = synopsis
            prefs[PANE] = next.defaultPane.storedName
            prefs[LAST_PANE] =
                if (next.lastPane == SeriesPageSettings.PANE_READ) SeriesPageSettings.PANE_READ else SeriesPageSettings.PANE_INFO
            prefs[TAP_EXPAND] = next.tapToExpandInfo
        }
    }

    override suspend fun current(): SeriesPageSettings = settings.first()

    override suspend fun setLastPane(page: Int) {
        if (!SeriesPageSettings.isReopenable(page)) return
        store.edit { prefs -> if (prefs[LAST_PANE] != page) prefs[LAST_PANE] = page }
    }

    private fun read(prefs: Preferences): SeriesPageSettings {
        val defaults = SeriesPageSettings()
        return SeriesPageSettings(
            bannerEnabled = prefs[ENABLED] ?: defaults.bannerEnabled,
            bannerRange = SeriesBannerRange.of(prefs[RANGE], defaults.bannerRange),
            bannerLook =
                SeriesBannerLook.clamped(
                    blur = prefs[BLUR] ?: defaults.bannerLook.blur,
                    transition = prefs[TRANSITION] ?: defaults.bannerLook.transition,
                    topOpacity = prefs[TOP_OPACITY] ?: defaults.bannerLook.topOpacity,
                ),
            bannerScrollLinked = prefs[LINKED] ?: defaults.bannerScrollLinked,
            synopsisExpandedByDefault = prefs[SYNOPSIS],
            defaultPane = SeriesDefaultPane.of(prefs[PANE], defaults.defaultPane),
            lastPane = if (prefs[LAST_PANE] == SeriesPageSettings.PANE_READ) SeriesPageSettings.PANE_READ else SeriesPageSettings.PANE_INFO,
            tapToExpandInfo = prefs[TAP_EXPAND] ?: defaults.tapToExpandInfo,
        )
    }

    private companion object {
        val ENABLED = booleanPreferencesKey("series_banner_enabled")
        val RANGE = stringPreferencesKey("series_banner_range")
        val BLUR = intPreferencesKey("series_banner_blur")
        val TOP_OPACITY = intPreferencesKey("series_banner_top_opacity")
        val TRANSITION = intPreferencesKey("series_banner_transition")
        val LINKED = booleanPreferencesKey("series_banner_scroll_linked")
        val SYNOPSIS = booleanPreferencesKey("series_synopsis_expanded_default")
        val PANE = stringPreferencesKey("series_default_pane")
        val LAST_PANE = intPreferencesKey("series_last_pane")
        val TAP_EXPAND = booleanPreferencesKey("series_tap_to_expand_info")
    }
}
