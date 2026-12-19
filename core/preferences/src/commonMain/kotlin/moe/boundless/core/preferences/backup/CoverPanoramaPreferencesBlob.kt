package moe.boundless.core.preferences.backup

import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import moe.boundless.core.model.panorama.CoverPanoramaSettings
import moe.boundless.core.model.panorama.PanoramaLook
import moe.boundless.core.model.panorama.PanoramaSpeed
import moe.boundless.core.preferences.CoverPanoramaPreferences
import moe.boundless.core.preferences.reader.text

/** `cover_panorama_store_v1` over [CoverPanoramaPreferences], under the Flutter names: `enabled`, `look`, `motion` and `speed`. */
internal class CoverPanoramaPreferencesBlob(
    private val preferences: CoverPanoramaPreferences,
    retained: RetainedBlobs,
) : MappedBlob(StoreKeys.COVER_PANORAMA, retained, FIELDS) {
    override suspend fun currentFields(): JsonObject {
        val settings = preferences.settings.first()
        return buildJsonObject {
            put("enabled", settings.enabled)
            put("look", settings.look.storedName)
            put("motion", settings.motion)
            put("speed", settings.speed.storedName)
        }
    }

    override suspend fun apply(incoming: JsonObject) {
        val defaults = CoverPanoramaSettings()
        val restored =
            CoverPanoramaSettings(
                enabled = incoming.flag("enabled", defaults.enabled),
                look = PanoramaLook.of(incoming.text("look"), defaults.look),
                motion = incoming.flag("motion", defaults.motion),
                speed = PanoramaSpeed.of(incoming.text("speed"), defaults.speed),
            )
        preferences.update { restored }
    }

    private companion object {
        val FIELDS = setOf("enabled", "look", "motion", "speed")
    }
}
