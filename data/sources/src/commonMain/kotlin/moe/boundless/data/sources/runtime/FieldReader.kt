package moe.boundless.data.sources.runtime

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Reads the fields of one JSON item a source returned, the way the Flutter models cast them: a missing or null field is
 * absent, and a field of the wrong type makes the whole item unreadable. [readable] turns false on the first wrong type,
 * so a mapper reads every field and then decides, with no exception for control flow.
 */
internal class FieldReader(
    private val json: JsonObject,
) {
    var readable: Boolean = true
        private set

    /** Whether [key] holds anything but a missing key or `null`. */
    fun present(key: String): Boolean = value(key) != null

    fun text(key: String): String? {
        val primitive = primitive(key) ?: return null
        return if (primitive.isString) primitive.content else unreadable()
    }

    /** A JSON number as a double. A string of digits is the wrong type, as `as num?` rejects it in Dart. */
    fun number(key: String): Double? {
        val primitive = primitive(key) ?: return null
        return (if (primitive.isString) null else primitive.content.toDoubleOrNull()) ?: unreadable()
    }

    fun flag(key: String): Boolean? {
        val primitive = primitive(key) ?: return null
        return (if (primitive.isString) null else primitive.content.toBooleanStrictOrNull()) ?: unreadable()
    }

    fun list(key: String): JsonArray? {
        val element = value(key) ?: return null
        return element as? JsonArray ?: unreadable()
    }

    private fun value(key: String): JsonElement? = json[key]?.takeUnless { it is JsonNull }

    private fun primitive(key: String): JsonPrimitive? {
        val element = value(key) ?: return null
        return element as? JsonPrimitive ?: unreadable()
    }

    private fun <T> unreadable(): T? {
        readable = false
        return null
    }
}

/**
 * The text Dart's `'$value'` makes of any JSON value: a string as it is, a number or boolean in JSON form, `null` as the
 * word. Ids, tags and page URLs are read this way, so a number id from a source stays usable.
 */
internal fun JsonElement.interpolated(): String = if (this is JsonPrimitive) content else toString()

/** An id as text, or null when the source left it out or sent something that is not a single value. */
internal fun JsonElement?.idOrNull(): String? = if (this is JsonPrimitive && this !is JsonNull) content else null

/** The entries of a JSON object as text, or null when [element] is not an object. Dart's `_stringMap`. */
internal fun stringMapOrNull(element: JsonElement?): Map<String, String>? =
    (element as? JsonObject)?.mapValues { (_, value) -> value.interpolated() }
