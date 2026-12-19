package moe.boundless.data.sources.engine

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.model.SourceFeed

/**
 * The browse sections a source declared, from the JSON of `getSourceFeeds()`. A result that is not an array means no
 * feeds, and so does text that is not JSON. An entry that is not an object or has no id is skipped and the rest are
 * kept. The id is read as text whatever its type, as the Flutter app did, and a missing name falls back to the id.
 */
internal fun parseFeeds(json: String): List<SourceFeed> {
    val array =
        try {
            Json.parseToJsonElement(json) as? JsonArray
        } catch (_: SerializationException) {
            null
        } ?: return emptyList()
    return array.mapNotNull { entry ->
        val feed = entry as? JsonObject ?: return@mapNotNull null
        val id = feed["id"] as? JsonPrimitive ?: return@mapNotNull null
        if (id is JsonNull) return@mapNotNull null
        SourceFeed(id = id.content, name = feed.textOrNull("name") ?: id.content)
    }
}
