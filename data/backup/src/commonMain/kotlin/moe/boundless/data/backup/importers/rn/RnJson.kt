package moe.boundless.data.backup.importers.rn

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.model.backup.FlutterTime
import kotlin.math.roundToLong

// The typed reads of a Boundless 2 file, as the Dart converter's _map, _list, _str, _bool, _int, _num and _iso: a value of
// the wrong type reads as absent and the default applies.

internal val EMPTY_OBJECT: JsonObject = JsonObject(emptyMap())

internal fun JsonElement?.obj(): JsonObject = this as? JsonObject ?: EMPTY_OBJECT

internal fun JsonElement?.objOrNull(): JsonObject? = this as? JsonObject

internal fun JsonElement?.list(): List<JsonElement> = (this as? JsonArray) ?: emptyList()

/** A non empty text. */
internal fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.takeIf { it.isString && it.content.isNotEmpty() }?.content

/** A switch, or a number that is not zero. */
internal fun JsonElement?.bool(): Boolean? {
    val value = this as? JsonPrimitive ?: return null
    if (value is JsonNull || value.isString) return null
    return when (value.content) {
        "true" -> {
            true
        }

        "false" -> {
            false
        }

        else -> {
            value.content
                .toDoubleOrNull()
                ?.takeIf { it.isFinite() }
                ?.let { it != 0.0 }
        }
    }
}

/** A number as a double, null for anything else. */
internal fun JsonElement?.num(): Double? {
    val value = this as? JsonPrimitive ?: return null
    if (value is JsonNull || value.isString) return null
    return value.content.toDoubleOrNull()?.takeIf { it.isFinite() }
}

/** A number cut at the point, null for anything else. */
internal fun JsonElement?.long(): Long? {
    val value = this as? JsonPrimitive ?: return null
    if (value is JsonNull || value.isString) return null
    value.content.toLongOrNull()?.let { return it }
    val double = value.content.toDoubleOrNull()?.takeIf { it.isFinite() && kotlin.math.abs(it) < LONG_LIMIT } ?: return null
    return double.toLong()
}

internal fun JsonElement?.int(): Int? = long()?.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong())?.toInt()

/** The text when it is one of [allowed]. */
internal fun JsonElement?.oneOf(vararg allowed: String): String? = str()?.takeIf { it in allowed }

/** A time as UTC milliseconds. RN wrote both `Z` and `+00:00` stamps; text with no zone is read as UTC. */
internal fun JsonElement?.millis(): Long? = str()?.let { FlutterTime.parse(it) { 0L } }?.epochMillis

internal fun JsonObjectBuilder.putOpt(
    key: String,
    value: String?,
) {
    if (value != null) put(key, JsonPrimitive(value))
}

internal fun JsonObjectBuilder.putOpt(
    key: String,
    value: Boolean?,
) {
    if (value != null) put(key, JsonPrimitive(value))
}

internal fun JsonObjectBuilder.putOpt(
    key: String,
    value: Double?,
) {
    if (value != null) put(key, JsonPrimitive(value))
}

internal fun JsonObjectBuilder.putOpt(
    key: String,
    value: Long?,
) {
    if (value != null) put(key, JsonPrimitive(value))
}

internal fun JsonObjectBuilder.putOpt(
    key: String,
    value: JsonElement?,
) {
    if (value != null && value !is JsonNull) put(key, value)
}

/** [scale] as a percentage, the way the Flutter settings keep a font size and a margin. */
internal fun scaled(scale: JsonElement?): Double? = scale.num()?.let { (it * PERCENT).roundToLong().toDouble() }

private const val LONG_LIMIT = 9.0e18
private const val PERCENT = 100.0
