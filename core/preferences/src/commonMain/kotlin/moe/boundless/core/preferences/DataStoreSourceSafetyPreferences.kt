package moe.boundless.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.security.IncognitoRule
import moe.boundless.core.model.security.SafetyHideLevel
import moe.boundless.core.model.security.SafetySurface
import moe.boundless.core.model.security.SourceSafetySettings
import moe.boundless.core.model.security.TitleSafety

internal class DataStoreSourceSafetyPreferences(
    private val store: DataStore<Preferences>,
) : SourceSafetyPreferences {
    // Other keys share this file, so without this an unrelated write would wake every screen that hides by safety.
    override val settings: Flow<SourceSafetySettings> = store.data.map { it.toSettings() }.distinctUntilChanged()

    override suspend fun update(change: (SourceSafetySettings) -> SourceSafetySettings) {
        store.edit { preferences ->
            val next = change(preferences.toSettings())
            for (surface in SafetySurface.entries) preferences[levelKey(surface)] = next.levelFor(surface).storedName
            preferences[RULE] = next.incognitoRule.storedName
            preferences[MIN_LEVEL] = next.incognitoMinLevel.storedName
            preferences[PAUSE_TRACKERS] = next.pauseTrackersWhileIncognito
            preferences[KEEP_AT_LAUNCH] = next.keepIncognitoAtLaunch
            preferences[HIDDEN_SOURCES] = next.hiddenSourceIds
            preferences[HIDE_MATURE] = next.hideMatureFromLibrary
            preferences[HIDE_RESTRICTED] = next.hideRestrictedFromLibrary
        }
    }

    private fun Preferences.toSettings(): SourceSafetySettings {
        val defaults = SourceSafetySettings()
        val minLevel = TitleSafety.of(this[MIN_LEVEL], defaults.incognitoMinLevel)
        return SourceSafetySettings(
            levels = SafetySurface.entries.associateWith { SafetyHideLevel.of(this[levelKey(it)]) },
            incognitoRule = IncognitoRule.of(this[RULE], defaults.incognitoRule),
            // Safe is no minimum: the rule never applies to a safe title, so it reads as the default.
            incognitoMinLevel = if (minLevel == TitleSafety.Safe) defaults.incognitoMinLevel else minLevel,
            pauseTrackersWhileIncognito = this[PAUSE_TRACKERS] ?: defaults.pauseTrackersWhileIncognito,
            keepIncognitoAtLaunch = this[KEEP_AT_LAUNCH] ?: defaults.keepIncognitoAtLaunch,
            hiddenSourceIds = this[HIDDEN_SOURCES] ?: defaults.hiddenSourceIds,
            hideMatureFromLibrary = this[HIDE_MATURE] ?: defaults.hideMatureFromLibrary,
            hideRestrictedFromLibrary = this[HIDE_RESTRICTED] ?: defaults.hideRestrictedFromLibrary,
        )
    }

    private fun levelKey(surface: SafetySurface) = stringPreferencesKey("safety_level_${surface.storedName}")

    private companion object {
        val RULE = stringPreferencesKey("safety_incognito_rule")
        val MIN_LEVEL = stringPreferencesKey("safety_incognito_min_level")
        val PAUSE_TRACKERS = booleanPreferencesKey("safety_pause_trackers")
        val KEEP_AT_LAUNCH = booleanPreferencesKey("safety_keep_incognito_at_launch")
        val HIDDEN_SOURCES = stringSetPreferencesKey("safety_hidden_sources")
        val HIDE_MATURE = booleanPreferencesKey("safety_hide_mature_from_library")
        val HIDE_RESTRICTED = booleanPreferencesKey("safety_hide_restricted_from_library")
    }
}
