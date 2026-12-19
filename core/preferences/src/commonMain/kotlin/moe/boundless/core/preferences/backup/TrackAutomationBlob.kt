package moe.boundless.core.preferences.backup

import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import moe.boundless.core.model.tracking.TrackAutomationSettings
import moe.boundless.core.model.tracking.TrackerId
import moe.boundless.core.preferences.TrackAutomationPreferences
import moe.boundless.core.preferences.reader.array
import moe.boundless.core.preferences.reader.names

/**
 * `tracking_automation_store_v1` over [TrackAutomationPreferences]: `autoLink` and `autoStatus` (lists of tracker names),
 * `dropAfterDays` and `autoStatusSince` (tracker name to the time the switch went on). The Flutter app had no such store, so the key
 * is new here.
 */
internal class TrackAutomationBlob(
    private val preferences: TrackAutomationPreferences,
    retained: RetainedBlobs,
) : MappedBlob(StoreKeys.TRACK_AUTOMATION, retained, setOf("autoLink", "autoStatus", "dropAfterDays", "autoStatusSince")) {
    override suspend fun currentFields(): JsonObject {
        val settings = preferences.settings.first()
        return buildJsonObject {
            put("autoLink", JsonArray(settings.autoLink.map { JsonPrimitive(it.storedName) }))
            put("autoStatus", JsonArray(settings.autoStatus.map { JsonPrimitive(it.storedName) }))
            put("dropAfterDays", settings.dropAfterDays)
            put(
                "autoStatusSince",
                buildJsonObject { settings.autoStatusSince.forEach { (tracker, at) -> put(tracker.storedName, at) } },
            )
        }
    }

    override suspend fun apply(incoming: JsonObject) {
        val defaults = TrackAutomationSettings()
        preferences.update {
            TrackAutomationSettings(
                autoLink = incoming.trackers("autoLink"),
                autoStatus = incoming.trackers("autoStatus"),
                dropAfterDays = incoming.wholeNumber("dropAfterDays")?.let(TrackAutomationSettings::clampDrop) ?: defaults.dropAfterDays,
                autoStatusSince = incoming.since("autoStatusSince"),
            )
        }
    }

    private fun JsonObject.since(key: String): Map<TrackerId, Long> =
        (this[key] as? JsonObject)
            ?.mapNotNull { (name, value) ->
                val tracker = TrackerId.of(name)
                val at = (value as? JsonPrimitive)?.content?.toLongOrNull()
                if (tracker == null || at == null) null else tracker to at
            }?.toMap()
            .orEmpty()

    private fun JsonObject.trackers(key: String): Set<TrackerId> =
        array(key)
            ?.names()
            .orEmpty()
            .mapNotNull(TrackerId::of)
            .toSet()
}
