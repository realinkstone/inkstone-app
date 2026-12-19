package moe.boundless.core.preferences

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.library.TitleOverride
import moe.boundless.core.model.library.TitleOverrides
import moe.boundless.core.model.library.cleanDisplayTitle

/**
 * The stored document of the title overrides, byte compatible with the Flutter `title_override_store_v1`: `titles` holds one object
 * per `sourceId:mangaId` with an optional `title`, an optional `rating` (`mature` or `restricted`) and `updatedAt`. Reading is
 * lenient: a title is cleaned, any other rating name is dropped, and an entry left with nothing is dropped.
 */
public object TitleOverrideJson {
    private val json = Json { ignoreUnknownKeys = true }

    /** The document stored as [text], empty when there is none or it cannot be read. */
    public fun decode(text: String?): TitleOverrides {
        if (text.isNullOrBlank()) return TitleOverrides()
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return TitleOverrides()
        return decode(root)
    }

    /** The document [root] holds. */
    public fun decode(root: JsonObject): TitleOverrides {
        val titles = root["titles"] as? JsonObject ?: return TitleOverrides()
        val entries = LinkedHashMap<String, TitleOverride>()
        for ((key, value) in titles) {
            val entry = value as? JsonObject ?: continue
            val title = (entry["title"] as? JsonPrimitive)?.takeIf { it.isString }?.content.let { cleanDisplayTitle(it) }
            val rating =
                when ((entry["rating"] as? JsonPrimitive)?.takeIf { it.isString }?.content) {
                    "mature" -> ContentRating.Mature
                    "restricted" -> ContentRating.Restricted
                    else -> null
                }
            val override = TitleOverride(title, rating, stamp(entry["updatedAt"]))
            if (!override.isEmpty) entries[key] = override
        }
        return TitleOverrides(entries)
    }

    /** [overrides] as stored. */
    public fun encode(overrides: TitleOverrides): JsonObject =
        buildJsonObject {
            putJsonObject("titles") {
                for ((key, value) in overrides.entries) {
                    putJsonObject(key) {
                        value.title?.let { put("title", it) }
                        value.rating?.let { put("rating", it.name.lowercase()) }
                        put("updatedAt", value.updatedAt)
                    }
                }
            }
        }

    /** [overrides] as the text kept in the preferences. */
    public fun encodeText(overrides: TitleOverrides): String = encode(overrides).toString()

    private fun stamp(element: JsonElement?): Long {
        val primitive = element as? JsonPrimitive ?: return 0
        if (primitive is JsonNull || primitive.isString) return 0
        return primitive.content
            .toDoubleOrNull()
            ?.takeIf { it.isFinite() }
            ?.toLong() ?: 0
    }
}
