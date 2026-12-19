package moe.boundless.core.preferences

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import moe.boundless.core.model.library.ChapterStars

/**
 * The stored document of the starred chapters, byte compatible with the Flutter `chapter_bookmarks_store_v1`: one list of chapter
 * ids per title key (the shape the first version had, so an older reader still finds its titles), and under `_stamps` and
 * `_removed` the time of each star and of each unstar. Reading is lenient: a value of the wrong type is ignored.
 */
public object ChapterStarsJson {
    private const val STAMPS = "_stamps"
    private const val REMOVED = "_removed"

    private val json = Json { ignoreUnknownKeys = true }

    /** The document stored as [text], empty when there is none or it cannot be read. */
    public fun decode(text: String?): ChapterStars {
        if (text.isNullOrBlank()) return ChapterStars()
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return ChapterStars()
        return decode(root)
    }

    /** The document [root] holds. */
    public fun decode(root: JsonObject): ChapterStars {
        val starred = LinkedHashMap<String, Set<String>>()
        for ((key, value) in root) {
            if (key == STAMPS || key == REMOVED || value !is JsonArray) continue
            val ids = value.mapNotNullTo(LinkedHashSet()) { idOf(it) }
            if (ids.isNotEmpty()) starred[key] = ids
        }
        return ChapterStars(starred, times(root[STAMPS]), times(root[REMOVED]))
    }

    /** [stars] as stored. */
    public fun encode(stars: ChapterStars): JsonObject =
        buildJsonObject {
            for ((title, ids) in stars.starred) {
                if (ids.isNotEmpty()) put(title, buildJsonArray { ids.forEach { add(JsonPrimitive(it)) } })
            }
            writeTimes(STAMPS, stars.stamps)
            writeTimes(REMOVED, stars.removed)
        }

    /** [stars] as the text kept in the preferences. */
    public fun encodeText(stars: ChapterStars): String = encode(stars).toString()

    private fun kotlinx.serialization.json.JsonObjectBuilder.writeTimes(
        name: String,
        times: Map<String, Map<String, Long>>,
    ) {
        val filled = times.filterValues { it.isNotEmpty() }
        if (filled.isEmpty()) return
        putJsonObject(name) {
            for ((title, chapters) in filled) putJsonObject(title) { chapters.forEach { (id, at) -> put(id, at) } }
        }
    }

    // A title key to the time of each chapter. A title that is not an object, and a time that is not a number, are left out.
    private fun times(element: JsonElement?): Map<String, Map<String, Long>> {
        val titles = element as? JsonObject ?: return emptyMap()
        val out = LinkedHashMap<String, Map<String, Long>>()
        for ((title, value) in titles) {
            val chapters = value as? JsonObject ?: continue
            val read = LinkedHashMap<String, Long>()
            for ((id, stamp) in chapters) timeOf(stamp)?.let { read[id] = it }
            if (read.isNotEmpty()) out[title] = read
        }
        return out
    }

    private fun timeOf(element: JsonElement): Long? {
        val primitive = element as? JsonPrimitive ?: return null
        if (primitive is JsonNull || primitive.isString) return null
        return primitive.content
            .toDoubleOrNull()
            ?.takeIf { it.isFinite() }
            ?.toLong()
    }

    // The Flutter reader wrote an id with '$id', so a number is its text.
    private fun idOf(element: JsonElement): String? = (element as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
}
