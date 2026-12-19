package moe.boundless.feature.sources.settings.form

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive

/** A toggle is stored as the text `true` or `false`. A value never set is the field's declared default, else off. */
internal fun readToggleSetting(
    raw: String?,
    fallback: Boolean?,
): Boolean = if (raw == null) fallback ?: false else raw == "true"

/**
 * A multi select is stored as a JSON array of strings, which the source's own script parses back through
 * `App.getSourceSetting`. A value never set is the declared default, else empty. A value that is not an array, or not JSON
 * at all, reads as empty and never throws; entries that are not strings are skipped.
 */
internal fun readMultiSelectSetting(
    raw: String?,
    fallback: List<String>?,
): List<String> {
    if (raw == null) return fallback.orEmpty()
    val parsed =
        try {
            Json.parseToJsonElement(raw)
        } catch (_: IllegalArgumentException) {
            return emptyList()
        }
    val array = parsed as? JsonArray ?: return emptyList()
    return array.mapNotNull { element -> (element as? JsonPrimitive)?.takeIf { it.isString }?.content }
}

/** The text a multi select is stored as: a real JSON array, because the source's script parses it. */
internal fun writeMultiSelectSetting(values: List<String>): String = JsonArray(values.map { JsonPrimitive(it) }).toString()

/** [current] with [value] added at the end, or taken out when it is already chosen. A repeat in [current] counts once. */
internal fun toggledSelection(
    current: List<String>,
    value: String,
): List<String> {
    val chosen = current.distinct()
    return if (value in chosen) chosen - value else chosen + value
}
