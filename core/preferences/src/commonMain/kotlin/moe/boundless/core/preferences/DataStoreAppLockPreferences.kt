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
import moe.boundless.core.model.security.AppLockSettings
import moe.boundless.core.model.security.LockoutState
import moe.boundless.core.model.security.ScreenshotPolicy

internal class DataStoreAppLockPreferences(
    private val store: DataStore<Preferences>,
) : AppLockPreferences {
    // Other keys share this file, so without this an unrelated write would wake the lock.
    override val settings: Flow<AppLockSettings> = store.data.map { it.toSettings() }.distinctUntilChanged()

    override suspend fun wasEverSaved(): Boolean = store.data.first().contains(ENABLED)

    override suspend fun update(change: (AppLockSettings) -> AppLockSettings) {
        store.edit { preferences ->
            val next = change(preferences.toSettings())
            // Every field is written, so the first write of any of them marks the settings as saved.
            preferences[ENABLED] = next.isEnabled
            preferences[BIOMETRIC] = next.useBiometric
            preferences[GRACE] = next.graceMinutes
            preferences[HIDE_IN_SWITCHER] = next.hideInAppSwitcher
            preferences[SCREENSHOTS] = next.screenshotPolicy.storedName
            preferences[NEEDS_NEW_PIN] = next.needsNewPin
        }
    }

    override suspend fun lockout(): LockoutState = store.data.first().toLockout()

    override suspend fun setLockout(state: LockoutState) {
        store.edit { preferences ->
            preferences[FAILED] = state.failedAttempts
            val until = state.lockedUntilEpochMillis
            if (until == null) preferences.remove(LOCKED_UNTIL) else preferences[LOCKED_UNTIL] = until
        }
    }

    private fun Preferences.toSettings(): AppLockSettings {
        val defaults = AppLockSettings()
        return AppLockSettings(
            isEnabled = this[ENABLED] ?: defaults.isEnabled,
            useBiometric = this[BIOMETRIC] ?: defaults.useBiometric,
            graceMinutes = (this[GRACE] ?: defaults.graceMinutes).takeIf { it in AppLockSettings.GRACE_CHOICES } ?: defaults.graceMinutes,
            hideInAppSwitcher = this[HIDE_IN_SWITCHER] ?: defaults.hideInAppSwitcher,
            screenshotPolicy = ScreenshotPolicy.of(this[SCREENSHOTS], defaults.screenshotPolicy),
            needsNewPin = this[NEEDS_NEW_PIN] ?: defaults.needsNewPin,
        )
    }

    private fun Preferences.toLockout(): LockoutState = LockoutState(this[FAILED] ?: 0, this[LOCKED_UNTIL])

    private companion object {
        val ENABLED = booleanPreferencesKey("app_lock_enabled")
        val BIOMETRIC = booleanPreferencesKey("app_lock_use_biometric")
        val GRACE = intPreferencesKey("app_lock_grace_minutes")
        val HIDE_IN_SWITCHER = booleanPreferencesKey("app_lock_hide_in_switcher")
        val SCREENSHOTS = stringPreferencesKey("app_lock_screenshot_policy")
        val NEEDS_NEW_PIN = booleanPreferencesKey("app_lock_needs_new_pin")
        val FAILED = intPreferencesKey("app_lock_failed_attempts")
        val LOCKED_UNTIL = longPreferencesKey("app_lock_locked_until")
    }
}
