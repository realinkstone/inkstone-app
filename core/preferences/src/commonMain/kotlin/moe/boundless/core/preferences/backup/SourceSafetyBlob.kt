package moe.boundless.core.preferences.backup

import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import moe.boundless.core.model.security.IncognitoRule
import moe.boundless.core.model.security.SafetyHideLevel
import moe.boundless.core.model.security.SafetySurface
import moe.boundless.core.model.security.SourceSafetySettings
import moe.boundless.core.model.security.TitleSafety
import moe.boundless.core.preferences.SourceSafetyPreferences
import moe.boundless.core.preferences.reader.obj
import moe.boundless.core.preferences.reader.text

/** `source_safety_preferences_store_v1` over [SourceSafetyPreferences], filed with the content rating rules. */
internal class SourceSafetyBlob(
    private val preferences: SourceSafetyPreferences,
    retained: RetainedBlobs,
) : MappedBlob(StoreKeys.SOURCE_SAFETY, retained, FIELDS) {
    override suspend fun currentFields(): JsonObject {
        val settings = preferences.settings.first()
        return buildJsonObject {
            putJsonObject(
                "levels",
            ) { for (surface in SafetySurface.entries) put(surface.storedName, settings.levelFor(surface).storedName) }
            put("incognitoRule", settings.incognitoRule.storedName)
            put("incognitoMinLevel", settings.incognitoMinLevel.storedName)
            put("pauseTrackersWhileIncognito", settings.pauseTrackersWhileIncognito)
            put("keepIncognitoAtLaunch", settings.keepIncognitoAtLaunch)
            put("hiddenSourceIds", JsonArray(settings.hiddenSourceIds.sorted().map(::JsonPrimitive)))
            put("hideMatureFromLibrary", settings.hideMatureFromLibrary)
            put("hideRestrictedFromLibrary", settings.hideRestrictedFromLibrary)
        }
    }

    override suspend fun apply(incoming: JsonObject) {
        val defaults = SourceSafetySettings()
        val levels = incoming.obj("levels")
        val minLevel = TitleSafety.of(incoming.text("incognitoMinLevel"), defaults.incognitoMinLevel)
        preferences.update {
            SourceSafetySettings(
                levels = SafetySurface.entries.associateWith { SafetyHideLevel.of(levels?.text(it.storedName)) },
                incognitoRule = IncognitoRule.of(incoming.text("incognitoRule"), defaults.incognitoRule),
                incognitoMinLevel = if (minLevel == TitleSafety.Safe) defaults.incognitoMinLevel else minLevel,
                pauseTrackersWhileIncognito = incoming.flag("pauseTrackersWhileIncognito", defaults.pauseTrackersWhileIncognito),
                keepIncognitoAtLaunch = incoming.flag("keepIncognitoAtLaunch", defaults.keepIncognitoAtLaunch),
                hiddenSourceIds = incoming.stringList("hiddenSourceIds")?.toSet() ?: defaults.hiddenSourceIds,
                hideMatureFromLibrary = incoming.flag("hideMatureFromLibrary", defaults.hideMatureFromLibrary),
                hideRestrictedFromLibrary = incoming.flag("hideRestrictedFromLibrary", defaults.hideRestrictedFromLibrary),
            )
        }
    }

    private companion object {
        val FIELDS =
            setOf(
                "levels",
                "incognitoRule",
                "incognitoMinLevel",
                "pauseTrackersWhileIncognito",
                "keepIncognitoAtLaunch",
                "hiddenSourceIds",
                "hideMatureFromLibrary",
                "hideRestrictedFromLibrary",
            )
    }
}
