package moe.boundless.data.sources.engine.declarative

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.parseWebUrl

/** How a response is read: as a page of HTML with CSS selectors, or as JSON with paths. */
internal enum class BodyType { Html, Json }

/** One request: the address and what goes with it, each a template (see [Templates]). */
internal data class RequestSpec(
    val url: String,
    val method: String = "GET",
    val headers: Map<String, String> = emptyMap(),
    val body: String? = null,
)

/** A list the source reads: every node of [items] is one entry, and [fields] says how each part of it is found. */
internal data class ListSpec(
    val request: RequestSpec,
    val type: BodyType,
    val items: String,
    val fields: Map<String, String>,
    /** An expression that is non empty while there is a next page. Without it, a page that listed anything has a next one. */
    val hasNext: String?,
)

/** One thing the source reads whole: its [fields] are found in the response to [request]. */
internal data class ObjectSpec(
    val request: RequestSpec,
    val type: BodyType,
    val fields: Map<String, String>,
)

internal data class FeedSpec(
    val id: String,
    val title: String,
    val list: ListSpec,
)

/**
 * A source written as data, not as a program. It names the address of each page of the site and where, in the answer, the parts
 * of a title are: the app does the asking (through the same host check, pacing and security check handling as every source) and the
 * reading, natively. It carries no code, so a hostile spec can only ask for what the manifest lets its source reach.
 */
internal class DeclarativeSpec(
    val baseUrl: String,
    val headers: Map<String, String>,
    val feeds: List<FeedSpec>,
    val search: ListSpec?,
    val details: ObjectSpec,
    val chapters: ListSpec,
    val pages: ListSpec,
) {
    companion object {
        const val FORMAT = "boundless-declarative/1"

        private val json = Json

        /** Whether [code] is a spec and not a JavaScript program: a JSON object that names this format. */
        fun looksDeclarative(code: String): Boolean {
            val text = code.trimStart()
            return text.startsWith("{") && text.take(400).contains("\"format\"") && text.take(400).contains("boundless-declarative")
        }

        fun parse(code: String): Outcome<DeclarativeSpec> {
            val root =
                try {
                    json.parseToJsonElement(code) as? JsonObject
                } catch (_: kotlinx.serialization.SerializationException) {
                    null
                } ?: return fail("The source file is not a JSON object.")
            if (root.text("format") != FORMAT) return fail("The source file is not in the $FORMAT format.")
            val base = root.text("baseUrl") ?: return fail("The source file has no baseUrl.")
            if (parseWebUrl(base) == null) return fail("The baseUrl of the source file is not an http or https address.")
            val headers = root.textMap("headers")
            val feeds =
                (root["feeds"] as? JsonArray).orEmpty().mapIndexed { index, entry ->
                    val feed = entry as? JsonObject ?: return fail("Feed ${index + 1} is not an object.")
                    val id = feed.text("id") ?: return fail("Feed ${index + 1} has no id.")
                    FeedSpec(id, feed.text("title") ?: id, list(feed) ?: return fail("Feed $id is not a list."))
                }
            val search = (root["search"] as? JsonObject)?.let { list(it) ?: return fail("The search section is not a list.") }
            if (search == null && feeds.isEmpty()) return fail("The source file has neither a search nor a feed.")
            val details = (root["details"] as? JsonObject)?.let { obj(it) ?: return fail("The details section is not readable.") }
            val chapters = (root["chapters"] as? JsonObject)?.let { list(it) }
            val pages = (root["pages"] as? JsonObject)?.let { list(it) }
            return when {
                details == null -> fail("The source file has no details section.")
                chapters == null -> fail("The source file has no chapters section.")
                pages == null -> fail("The source file has no pages section.")
                else -> Outcome.Success(DeclarativeSpec(base.trimEnd('/'), headers, feeds, search, details, chapters, pages))
            }
        }

        private fun fail(message: String): Outcome.Failure = Outcome.Failure(AppError.Parse(message))

        private fun request(source: JsonObject): RequestSpec? {
            val request = source["request"]
            val url =
                when (request) {
                    is JsonPrimitive -> request.takeIf { it.isString }?.content
                    is JsonObject -> request.text("url")
                    else -> null
                } ?: return null
            val obj = request as? JsonObject
            return RequestSpec(
                url = url,
                method = obj?.text("method")?.uppercase() ?: "GET",
                headers = obj?.textMap("headers").orEmpty(),
                body = obj?.text("body"),
            )
        }

        private fun type(source: JsonObject): BodyType? =
            when (source.text("type")?.lowercase() ?: "html") {
                "html" -> BodyType.Html
                "json" -> BodyType.Json
                else -> null
            }

        private fun list(source: JsonObject): ListSpec? {
            val request = request(source) ?: return null
            val items = source.text("items") ?: return null
            val fields = source.textMap("fields")
            if (fields.isEmpty()) return null
            return ListSpec(request, type(source) ?: return null, items, fields, source.text("hasNext"))
        }

        private fun obj(source: JsonObject): ObjectSpec? {
            val request = request(source) ?: return null
            val fields = source.textMap("fields")
            if (fields.isEmpty()) return null
            return ObjectSpec(request, type(source) ?: return null, fields)
        }

        private fun JsonObject.text(key: String): String? =
            (this[key] as? JsonPrimitive)
                ?.takeIf {
                    it.isString
                }?.content
                ?.takeIf { it.isNotBlank() }

        private fun JsonObject.textMap(key: String): Map<String, String> =
            (this[key] as? JsonObject)
                ?.mapNotNull { (name, value) -> (value as? JsonPrimitive)?.takeIf { it.isString }?.let { name to it.content } }
                ?.toMap()
                .orEmpty()
    }
}
