package moe.boundless.data.sources.state

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import moe.boundless.core.model.SettingsField
import moe.boundless.core.model.SettingsOption

/**
 * The text kept in `settingsSchemaJson`, in the shape of the Dart `SettingsField.toJson`: a type name, a key, a label,
 * and only the extras a field really has. Reading never fails: a column that is not a JSON array is an empty schema,
 * and a field that names no key is dropped, so one bad field cannot hide the others.
 */
internal object SettingsSchemaJson {
    private val json = Json

    fun encode(schema: List<SettingsField>): String = JsonArray(schema.map(::encodeField)).toString()

    fun decode(text: String): List<SettingsField> {
        val array =
            try {
                json.parseToJsonElement(text) as? JsonArray
            } catch (_: IllegalArgumentException) {
                null
            } ?: return emptyList()
        return array.mapNotNull { (it as? JsonObject)?.let(::decodeField) }
    }

    private fun encodeField(field: SettingsField): JsonElement =
        buildJsonObject {
            when (field) {
                is SettingsField.Text -> {
                    put("type", TEXT)
                    put("key", field.key)
                    put("label", field.label)
                    if (field.secure) put("secure", true)
                    field.placeholder?.let { put("placeholder", it) }
                }

                is SettingsField.Toggle -> {
                    put("type", TOGGLE)
                    put("key", field.key)
                    put("label", field.label)
                    field.default?.let { put("default", it) }
                }

                is SettingsField.Select -> {
                    put("type", SELECT)
                    put("key", field.key)
                    put("label", field.label)
                    field.default?.let { put("default", it) }
                    putOptions(field.options)
                }

                is SettingsField.MultiSelect -> {
                    put("type", MULTI_SELECT)
                    put("key", field.key)
                    put("label", field.label)
                    field.default?.let { values -> put("default", JsonArray(values.map(::JsonPrimitive))) }
                    putOptions(field.options)
                }

                is SettingsField.Section -> {
                    put("type", SECTION)
                    put("label", field.label)
                }
            }
        }

    private fun JsonObjectBuilder.putOptions(options: List<SettingsOption>) {
        if (options.isEmpty()) return
        put(
            "options",
            buildJsonArray {
                for (option in options) {
                    add(
                        buildJsonObject {
                            put("value", option.value)
                            put("label", option.label)
                        },
                    )
                }
            },
        )
    }

    private fun decodeField(obj: JsonObject): SettingsField? {
        val label = obj.text("label").orEmpty()
        val type = obj.text("type")
        if (type == SECTION) return SettingsField.Section(label)
        val key = obj.text("key") ?: return null
        return when (type) {
            TOGGLE -> SettingsField.Toggle(key, label, default = obj["default"].asBooleanOrNull())
            SELECT -> SettingsField.Select(key, label, decodeOptions(obj), default = obj["default"].asTextOrNull())
            MULTI_SELECT -> SettingsField.MultiSelect(key, label, decodeOptions(obj), default = obj["default"].asTextListOrNull())
            else -> SettingsField.Text(key, label, secure = obj.flag("secure"), placeholder = obj.text("placeholder"))
        }
    }

    private fun decodeOptions(obj: JsonObject): List<SettingsOption> =
        (obj["options"] as? JsonArray).orEmpty().mapNotNull { element ->
            val option = element as? JsonObject ?: return@mapNotNull null
            val value = option["value"]?.asText() ?: return@mapNotNull null
            SettingsOption(value = value, label = option.text("label") ?: value)
        }

    private fun JsonObject.text(name: String): String? = (this[name] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull

    private fun JsonObject.flag(name: String): Boolean = (this[name] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull ?: false

    private fun JsonElement.asText(): String = (this as? JsonPrimitive)?.contentOrNull ?: toString()

    private fun JsonElement?.asTextOrNull(): String? =
        when (this) {
            null, JsonNull -> null
            else -> asText()
        }

    private fun JsonElement?.asBooleanOrNull(): Boolean? = (this as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull

    private fun JsonElement?.asTextListOrNull(): List<String>? = (this as? JsonArray)?.map { it.asText() }

    private const val TEXT = "text"
    private const val TOGGLE = "toggle"
    private const val SELECT = "select"
    private const val MULTI_SELECT = "multiSelect"
    private const val SECTION = "section"
}
