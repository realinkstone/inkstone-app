package moe.boundless.core.preferences

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import moe.boundless.core.model.library.ReleaseConfidence
import moe.boundless.core.model.library.UpcomingSettings

/** The stored form of [UpcomingSettings]: one JSON object, every field read on its own so a damaged one takes its default. */
internal object UpcomingSettingsJson {
    fun encode(settings: UpcomingSettings): String =
        buildJsonObject {
            put("horizonDays", settings.horizonDays)
            put("minimumConfidence", settings.minimumConfidence.name)
            put("showOverdue", settings.showOverdue)
            put("showStalled", settings.showStalled)
            put("onlyStarted", settings.onlyStarted)
            put("maxBacklog", settings.maxBacklog)
            put("pinnedOnly", settings.pinnedOnly)
            putJsonArray("skippedCategoryIds") { settings.skippedCategoryIds.sorted().forEach { add(JsonPrimitive(it)) } }
            put("includeUncategorized", settings.includeUncategorized)
            putJsonArray("skippedSourceIds") { settings.skippedSourceIds.sorted().forEach { add(JsonPrimitive(it)) } }
            putJsonObject("hiddenTitles") {
                settings.hiddenTitles.entries
                    .sortedBy { it.key }
                    .forEach { put(it.key, it.value) }
            }
        }.toString()

    fun decode(text: String?): UpcomingSettings {
        val defaults = UpcomingSettings()
        val json =
            try {
                text?.let { Json.parseToJsonElement(it) } as? JsonObject
            } catch (ignored: IllegalArgumentException) {
                null
            } ?: return defaults
        return UpcomingSettings(
            horizonDays = json.int("horizonDays")?.takeIf { it in 1..MAX_HORIZON } ?: defaults.horizonDays,
            minimumConfidence =
                ReleaseConfidence.entries.firstOrNull { it.name == json.text("minimumConfidence") } ?: defaults.minimumConfidence,
            showOverdue = json.flag("showOverdue") ?: defaults.showOverdue,
            showStalled = json.flag("showStalled") ?: defaults.showStalled,
            onlyStarted = json.flag("onlyStarted") ?: defaults.onlyStarted,
            maxBacklog = json.int("maxBacklog")?.takeIf { it >= 0 } ?: defaults.maxBacklog,
            pinnedOnly = json.flag("pinnedOnly") ?: defaults.pinnedOnly,
            skippedCategoryIds = json.strings("skippedCategoryIds"),
            includeUncategorized = json.flag("includeUncategorized") ?: defaults.includeUncategorized,
            skippedSourceIds = json.strings("skippedSourceIds"),
            hiddenTitles =
                (json["hiddenTitles"] as? JsonObject)
                    ?.mapNotNull { (key, value) ->
                        text(value)?.let { key to it }
                    }.orEmpty()
                    .toMap(),
        )
    }

    private const val MAX_HORIZON = 365

    private fun text(element: JsonElement?): String? = (element as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

    private fun JsonObject.text(key: String): String? = text(this[key])

    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull

    private fun JsonObject.flag(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull

    private fun JsonObject.strings(key: String): Set<String> = (this[key] as? JsonArray)?.mapNotNull { text(it) }.orEmpty().toSet()
}
