package moe.boundless.data.sources.engine

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull

// A script can send any message itself, so every read checks the type and answers null instead of throwing.

/** The string under [key], or null when it is missing or not a string. */
internal fun JsonObject.textOrNull(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

/** The whole number under [key], or null. A string of digits does not count, so only a real JSON number is read. */
internal fun JsonObject.wholeNumberOrNull(key: String): Long? = (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull

/** The boolean under [key], or null. */
internal fun JsonObject.flagOrNull(key: String): Boolean? = (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull
