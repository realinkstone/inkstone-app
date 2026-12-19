package moe.boundless.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.panorama.CoverPanoramaSettings
import moe.boundless.core.model.panorama.PanoramaLook
import moe.boundless.core.model.panorama.PanoramaSpeed

internal class DataStoreCoverPanoramaPreferences(
    private val store: DataStore<Preferences>,
) : CoverPanoramaPreferences {
    override val settings: Flow<CoverPanoramaSettings> = store.data.map { read(it) }.distinctUntilChanged()

    override suspend fun update(change: (CoverPanoramaSettings) -> CoverPanoramaSettings) {
        store.edit { prefs ->
            val next = change(read(prefs))
            prefs[ENABLED] = next.enabled
            prefs[LOOK] = next.look.storedName
            prefs[MOTION] = next.motion
            prefs[SPEED] = next.speed.storedName
        }
    }

    override suspend fun current(): CoverPanoramaSettings = settings.first()

    private fun read(prefs: Preferences): CoverPanoramaSettings {
        val defaults = CoverPanoramaSettings()
        return CoverPanoramaSettings(
            enabled = prefs[ENABLED] ?: defaults.enabled,
            look = PanoramaLook.of(prefs[LOOK], defaults.look),
            motion = prefs[MOTION] ?: defaults.motion,
            speed = PanoramaSpeed.of(prefs[SPEED], defaults.speed),
        )
    }

    private companion object {
        val ENABLED = booleanPreferencesKey("panorama_enabled")
        val LOOK = stringPreferencesKey("panorama_look")
        val MOTION = booleanPreferencesKey("panorama_motion")
        val SPEED = stringPreferencesKey("panorama_speed")
    }
}
