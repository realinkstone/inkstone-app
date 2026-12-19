package moe.boundless.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.translation.NovelDisplay
import moe.boundless.core.model.translation.TranslationSettings

internal class DataStoreTranslationPreferences(
    private val store: DataStore<Preferences>,
) : TranslationPreferences {
    override val settings: Flow<TranslationSettings> = store.data.map { read(it) }.distinctUntilChanged()

    override suspend fun update(change: (TranslationSettings) -> TranslationSettings) {
        store.edit { prefs ->
            val next = change(read(prefs))
            prefs[TARGET] = next.target
            prefs[SOURCE] = next.source
            prefs[WIFI_ONLY] = next.wifiOnly
            prefs[NOVEL_SOURCE] = next.novelSource
            prefs[NOVEL_DISPLAY] = next.novelDisplay.wire
            prefs[NOVEL_AUTO] = next.novelAutoTitles
        }
    }

    override suspend fun current(): TranslationSettings = settings.first()

    private fun read(prefs: Preferences): TranslationSettings =
        TranslationSettings(
            target = prefs[TARGET].orEmpty(),
            source = prefs[SOURCE] ?: TranslationSettings.AUTO,
            wifiOnly = prefs[WIFI_ONLY] ?: true,
            novelSource = prefs[NOVEL_SOURCE] ?: TranslationSettings.AUTO,
            novelDisplay = NovelDisplay.fromWire(prefs[NOVEL_DISPLAY]),
            novelAutoTitles = prefs[NOVEL_AUTO].orEmpty(),
        )

    private companion object {
        val TARGET = stringPreferencesKey("translation_target")
        val SOURCE = stringPreferencesKey("translation_source")
        val WIFI_ONLY = booleanPreferencesKey("translation_wifi_only")
        val NOVEL_SOURCE = stringPreferencesKey("translation_novel_source")
        val NOVEL_DISPLAY = stringPreferencesKey("translation_novel_display")
        val NOVEL_AUTO = stringSetPreferencesKey("translation_novel_auto_titles")
    }
}
