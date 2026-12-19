package moe.boundless.core.preferences.backup

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import moe.boundless.core.preferences.reader.bool
import moe.boundless.core.preferences.reader.names
import kotlin.math.floor

// Typed reads of a blob. A value of the wrong type reads as absent, so the default of the field applies.

/** The switch under [key], or [default] when it is missing or not a switch. */
internal fun JsonObject.flag(
    key: String,
    default: Boolean,
): Boolean = bool(key) ?: default

/** The whole number under [key]: an int, or a double with no fraction (backup design 3.5). Null for anything else. */
internal fun JsonObject.wholeNumber(key: String): Int? {
    val value = (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull ?: return null
    val inRange = value >= Int.MIN_VALUE.toDouble() && value <= Int.MAX_VALUE.toDouble()
    return if (inRange && value == floor(value)) value.toInt() else null
}

/** The strings of the array under [key], or null when it is missing or not an array. Other items are skipped. */
internal fun JsonObject.stringList(key: String): List<String>? = (this[key] as? JsonArray)?.names()

/** [this] without [names]. */
internal fun JsonObject.without(names: Set<String>): JsonObject = JsonObject(filterKeys { it !in names })
