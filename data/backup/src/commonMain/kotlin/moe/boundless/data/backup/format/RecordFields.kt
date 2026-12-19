package moe.boundless.data.backup.format

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Why one record cannot be read. The pass counts it and moves on. */
internal class RecordProblem(
    message: String,
) : Exception(message)

/**
 * The typed reads of one record, with the strictness of Dart's `fromJson`: a field of the wrong type is a problem, a null
 * or missing optional field is its default, and a required text that is missing is a problem. Two leniencies only, both
 * pinned by tests: a whole number may be written as a double and is truncated, and (in the mapper) a history subtitle
 * that is missing reads as the empty text.
 */
internal class Fields(
    private val record: JsonObject,
) {
    /** A text that must be there. */
    fun text(key: String): String = textOrNull(key) ?: throw RecordProblem("$key is missing")

    fun textOrNull(key: String): String? {
        val value = record[key]
        return when {
            value == null || value is JsonNull -> null
            value is JsonPrimitive && value.isString -> value.content
            else -> throw RecordProblem("$key is not text")
        }
    }

    fun boolOrNull(key: String): Boolean? {
        val value = record[key]
        if (value == null || value is JsonNull) return null
        if (value is JsonPrimitive && !value.isString) {
            when (value.content) {
                "true" -> return true
                "false" -> return false
            }
        }
        throw RecordProblem("$key is not true or false")
    }

    /** A whole number. A double is cut at the point, as Dart's `toInt` does. */
    fun longOrNull(key: String): Long? {
        val value = numberOrNull(key) ?: return null
        return wholeNumber(value.content) ?: throw RecordProblem("$key is out of range")
    }

    fun intOrNull(key: String): Int? {
        val value = longOrNull(key) ?: return null
        if (value < Int.MIN_VALUE || value > Int.MAX_VALUE) throw RecordProblem("$key is out of range")
        return value.toInt()
    }

    fun doubleOrNull(key: String): Double? {
        val value = numberOrNull(key) ?: return null
        return value.content.toDoubleOrNull()?.takeIf { it.isFinite() } ?: throw RecordProblem("$key is out of range")
    }

    /** An array, or null when the key is missing or null. */
    fun arrayOrNull(key: String): JsonArray? {
        val value = record[key]
        return when {
            value == null || value is JsonNull -> null
            value is JsonArray -> value
            else -> throw RecordProblem("$key is not a list")
        }
    }

    /** An object of text values, or null. Dart casts it to `Map<String, String>`, so any other value is a problem. */
    fun textMapOrNull(key: String): Map<String, String>? {
        val value = record[key]
        if (value == null || value is JsonNull) return null
        if (value !is JsonObject) throw RecordProblem("$key is not an object")
        val result = LinkedHashMap<String, String>(value.size)
        for ((name, member) in value) {
            if (member !is JsonPrimitive || !member.isString) throw RecordProblem("$key has a value that is not text")
            result[name] = member.content
        }
        return result
    }

    /** A list of text that Dart casts with `cast<String>()`: an element of another type is a problem. Missing is empty. */
    fun strictTextList(key: String): List<String> =
        arrayOrNull(key)?.map { element ->
            textOf(element) ?: throw RecordProblem("$key has a value that is not text")
        } ?: emptyList()

    /** The text elements of a list, other elements dropped (Dart's `whereType<String>()`). A missing list is empty. */
    fun looseTextList(key: String): List<String> = arrayOrNull(key)?.mapNotNull(::textOf) ?: emptyList()

    /** Like [looseTextList], and a value that is not a list reads as empty too. */
    fun looseTextListOrEmpty(key: String): List<String> {
        val value = record[key]
        return if (value is JsonArray) value.mapNotNull(::textOf) else emptyList()
    }

    private fun numberOrNull(key: String): JsonPrimitive? {
        val value = record[key]
        if (value == null || value is JsonNull) return null
        if (value is JsonPrimitive && isNumber(value)) return value
        throw RecordProblem("$key is not a number")
    }

    companion object {
        private const val LONG_LIMIT = 9.223372036854775807E18

        fun textOf(element: JsonElement): String? = (element as? JsonPrimitive)?.takeIf { it.isString }?.content

        fun isNumber(primitive: JsonPrimitive): Boolean =
            !primitive.isString && primitive !is JsonNull && primitive.content != "true" && primitive.content != "false"

        /** The Long of a number's text, a fraction cut off, or null when it does not fit. */
        fun wholeNumber(text: String): Long? {
            text.toLongOrNull()?.let { return it }
            val double = text.toDoubleOrNull() ?: return null
            if (!double.isFinite() || double >= LONG_LIMIT || double < -LONG_LIMIT) return null
            return double.toLong()
        }
    }
}
