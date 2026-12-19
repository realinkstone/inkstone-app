package moe.boundless.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import moe.boundless.core.model.security.LockoutState
import moe.boundless.core.model.security.ParentalSettings

internal class DataStoreParentalControlsPreferences(
    private val store: DataStore<Preferences>,
) : ParentalControlsPreferences {
    // Other keys share this file, so without this an unrelated write would wake every screen that gates on the rules.
    override val settings: Flow<ParentalSettings> = store.data.map { it.toSettings() }.distinctUntilChanged()

    override suspend fun update(change: (ParentalSettings) -> ParentalSettings) {
        store.edit { preferences ->
            val next = change(preferences.toSettings()).bounded()
            preferences[HOURS_ENABLED] = next.readingHoursEnabled
            preferences[START] = next.startMinute
            preferences[END] = next.endMinute
            preferences[KEYWORDS] = JsonArray(next.blockedKeywords.map(::JsonPrimitive)).toString()
            preferences[NEEDS_NEW_PIN] = next.needsNewPin
        }
    }

    override suspend fun lockout(): LockoutState {
        val preferences = store.data.first()
        return LockoutState(preferences[FAILED] ?: 0, preferences[LOCKED_UNTIL])
    }

    override suspend fun setLockout(state: LockoutState) {
        store.edit { preferences ->
            preferences[FAILED] = state.failedAttempts
            val until = state.lockedUntilEpochMillis
            if (until == null) preferences.remove(LOCKED_UNTIL) else preferences[LOCKED_UNTIL] = until
        }
    }

    private fun Preferences.toSettings(): ParentalSettings {
        val defaults = ParentalSettings()
        return ParentalSettings(
            readingHoursEnabled = this[HOURS_ENABLED] ?: defaults.readingHoursEnabled,
            startMinute = this[START] ?: defaults.startMinute,
            endMinute = this[END] ?: defaults.endMinute,
            blockedKeywords = decodeKeywords(this[KEYWORDS]),
            needsNewPin = this[NEEDS_NEW_PIN] ?: defaults.needsNewPin,
        ).bounded()
    }

    private fun decodeKeywords(stored: String?): List<String> {
        if (stored == null) return emptyList()
        val array = runCatching { Json.parseToJsonElement(stored) as? JsonArray }.getOrNull() ?: return emptyList()
        return array.mapNotNull { (it as? JsonPrimitive)?.takeIf { primitive -> primitive.isString }?.contentOrNull }.distinct()
    }

    private companion object {
        val HOURS_ENABLED = booleanPreferencesKey("parental_hours_enabled")
        val START = intPreferencesKey("parental_hours_start")
        val END = intPreferencesKey("parental_hours_end")
        val KEYWORDS = stringPreferencesKey("parental_keywords")
        val NEEDS_NEW_PIN = booleanPreferencesKey("parental_needs_new_pin")
        val FAILED = intPreferencesKey("parental_failed_attempts")
        val LOCKED_UNTIL = longPreferencesKey("parental_locked_until")
    }
}
