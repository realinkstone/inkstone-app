package moe.boundless.data.sources.runtime

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import moe.boundless.core.common.Outcome
import moe.boundless.data.sources.engine.SourceEngine

/**
 * The genre picker entries a source declares with `getSearchTags()`, fetched once for the life of the engine because a
 * source's tag list does not change within a version. A source without the method, or one whose result is not an array,
 * is remembered as having none. A failed call is not remembered: the engine already logged it, and the next ask tries again.
 */
internal class DeclaredTags(
    private val engine: SourceEngine,
    /** `getSearchTags`, or `getSortOptions`, which answers the same kind of `{id, label}` list. */
    private val method: String = METHOD,
) {
    private val lock = Mutex()
    private var remembered: List<JsonObject>? = null

    /** The entries, or none when the call failed. For a caller that treats a missing picker and a broken one alike. */
    suspend fun get(): List<JsonObject> = (load() as? Outcome.Success)?.value.orEmpty()

    /** The entries, or the failure of the call. Only a good answer is remembered. */
    suspend fun load(): Outcome<List<JsonObject>> =
        lock.withLock {
            remembered?.let { return@withLock Outcome.Success(it) }
            val fetched = fetch()
            if (fetched is Outcome.Success) remembered = fetched.value
            fetched
        }

    private suspend fun fetch(): Outcome<List<JsonObject>> {
        if (!engine.hasMethod(method)) return Outcome.Success(emptyList())
        return when (val result = engine.call(method, emptyList())) {
            is Outcome.Failure -> result
            is Outcome.Success -> Outcome.Success((result.value as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty())
        }
    }

    private companion object {
        const val METHOD = "getSearchTags"
    }
}

/**
 * The source's own tag id for each of a title's tags, in the title's order. For each tag the first declared entry whose
 * label (its name when it has no label) equals it ignoring case is the only one looked at: with an id it contributes that
 * id as text, without one it contributes nothing, and a later entry with the same label is never tried. Stops at
 * [MAX_TAG_IDS].
 */
internal fun resolveTagIds(
    titleTags: List<String>,
    declared: List<JsonObject>,
): List<String> {
    val ids = mutableListOf<String>()
    for (name in titleTags) {
        val wanted = name.lowercase()
        val match = declared.firstOrNull { it.labelOrName().lowercase() == wanted }
        val id = match?.get("id")
        if (id != null && id !is JsonNull) ids += id.interpolated()
        if (ids.size == MAX_TAG_IDS) break
    }
    return ids
}

/** How many genres of a title are looked up. More would over constrain most catalogs and cost a search each. */
internal const val MAX_TAG_IDS = 4

private fun JsonObject.labelOrName(): String {
    val label = this["label"]?.takeUnless { it is JsonNull }
    val name = this["name"]?.takeUnless { it is JsonNull }
    return (label ?: name)?.interpolated().orEmpty()
}
