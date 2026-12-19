package moe.boundless.data.social

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlin.time.Instant

private const val MILLIS_FLOOR = 100_000_000_000L
private const val MILLIS_PER_SECOND = 1_000L

internal fun JsonElement?.asObject(): JsonObject? = this as? JsonObject

internal fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

internal fun JsonObject.flag(key: String): Boolean? = (this[key] as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull

internal fun JsonObject.small(key: String): Int? = (this[key] as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull

internal fun JsonObject.whole(key: String): Long? = (this[key] as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull

internal fun JsonObject.decimal(key: String): Double? = (this[key] as? JsonPrimitive)?.takeUnless { it.isString }?.doubleOrNull

internal fun JsonObject.items(key: String): List<JsonObject> = (this[key] as? JsonArray).orEmpty().mapNotNull { it.asObject() }

internal fun JsonObject.words(key: String): List<String> =
    (this[key] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }

/** Text that is not blank, or null. */
internal fun JsonObject.say(key: String): String? = text(key)?.takeIf(String::isNotBlank)

/** A time as ISO text or as epoch seconds or milliseconds, in epoch milliseconds. */
internal fun JsonObject.moment(key: String): Long? {
    val primitive = this[key] as? JsonPrimitive ?: return null
    if (primitive is JsonNull) return null
    if (primitive.isString) return runCatching { Instant.parse(primitive.content).toEpochMilliseconds() }.getOrNull()
    val n = primitive.longOrNull ?: return null
    return if (n >= MILLIS_FLOOR) n else n * MILLIS_PER_SECOND
}
