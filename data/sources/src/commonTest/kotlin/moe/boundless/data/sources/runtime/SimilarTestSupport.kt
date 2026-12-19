package moe.boundless.data.sources.runtime

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceManga
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The title the similar titles tests ask about. */
internal val similarSelf = sourceManga("self", "Action", "Drama")

/** `{"mangaId":id,"tags":[...]}` as a source returns a search result. */
internal fun similarItem(
    id: String,
    vararg tags: String,
    title: String = id,
) = """{"mangaId":"$id","title":"$title","tags":[${tags.joinToString(",") { "\"$it\"" }}]}"""

/** The tag id a search asked for, or null for a plain search. */
internal fun askedTagId(args: List<JsonElement?>): String? =
    ((args[0] as JsonObject)["includedTags"] as? JsonArray)
        ?.single()
        ?.jsonObject
        ?.get("id")
        ?.jsonPrimitive
        ?.content

/** A harness whose picker declares [declared] (null means no `getSearchTags`) and whose catalog answers by tag id. */
internal fun TestScope.similarSource(
    declared: String? = """[{"id":"1","label":"Action"},{"id":"2","label":"Drama"}]""",
    catalog: (String?) -> List<String> = { emptyList() },
    tagCalls: MutableList<Unit> = mutableListOf(),
) = ClientHarness(
    this,
    methods = if (declared != null) setOf("getSearchTags") else emptySet(),
    respond = { method, args ->
        if (method == "getSearchTags") {
            tagCalls += Unit
            resolved(checkNotNull(declared))
        } else {
            resolved("""{"results":[${catalog(askedTagId(args)).joinToString(",")}]}""")
        }
    },
)

internal fun List<SourceManga>.mangaIds() = map { it.mangaId }

internal fun ClientHarness.searchRequests() = engine.calls.filter { it.first == "getSearchResults" }.map { it.second[0] as JsonObject }
