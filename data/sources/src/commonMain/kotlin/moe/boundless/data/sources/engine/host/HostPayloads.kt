package moe.boundless.data.sources.engine.host

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import moe.boundless.data.sources.engine.HostReply

// A script can send any message itself, so a handler trusts nothing about a payload: every read checks the type and
// answers the default the prelude would have, and none throws.

/** The reply of a channel that never rejects: `{error: message}`. */
internal fun errorReply(message: String): HostReply.Resolve = HostReply.Resolve(JsonObject(mapOf("error" to JsonPrimitive(message))))

/** The value as a number, or null when it is missing, JSON null or not a JSON number. A string of digits does not count. */
internal fun JsonElement?.numberOrNull(): Double? = (this as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull

/**
 * The object under [key] as text pairs, each value made a string as JavaScript's `String(value)` would. Anything that is
 * not an object is an empty map, which is what the prelude sends for headers that are not an object.
 */
internal fun JsonObject.textMapOrEmpty(key: String): Map<String, String> =
    (this[key] as? JsonObject)?.mapValues { it.value.asJsString() }.orEmpty()

/** The text JavaScript's `String(value)` gives, close enough for the values a forged message can carry. */
private fun JsonElement.asJsString(): String =
    when (this) {
        is JsonNull -> "null"
        is JsonPrimitive -> content
        is JsonArray -> joinToString(",") { if (it is JsonNull) "" else it.asJsString() }
        is JsonObject -> "[object Object]"
    }
