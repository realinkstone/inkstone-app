package moe.boundless.data.sources.engine.declarative

import com.fleeksoft.ksoup.Ksoup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceFeed
import moe.boundless.data.sources.SourceLimits
import moe.boundless.data.sources.engine.HostContext
import moe.boundless.data.sources.engine.HostErrorKind
import moe.boundless.data.sources.engine.HostReply
import moe.boundless.data.sources.engine.HostServices
import moe.boundless.data.sources.engine.KnownHeaders
import moe.boundless.data.sources.engine.SourceEngine
import moe.boundless.data.sources.engine.host.RequestHandler

/**
 * A [SourceEngine] that reads a [DeclarativeSpec] instead of running a program. It answers the four calls of the source contract
 * (`getSearchResults`, `getMangaDetails`, `getChapters`, `getChapterDetails`) with the same JSON a script would, so everything
 * above it (the client, the reader, the library) cannot tell the two apart. Every request goes through the request handler the
 * scripts use, so the host check, the pacing, the saved session and the security check handling are the same ones.
 */
internal class DeclarativeSourceEngine(
    override val sourceId: String,
    private val sourceName: String,
    private val spec: DeclarativeSpec,
    services: HostServices,
) : SourceEngine {
    private val known = KnownHeaders()
    private val context = HostContext(sourceId, sourceName, services, known)
    private val requests = RequestHandler()
    private var closed = false

    override val feeds: List<SourceFeed> = spec.feeds.map { SourceFeed(it.id, it.title) }

    override suspend fun hasMethod(name: String): Boolean = name in METHODS

    override suspend fun knownHeaders(origin: String): Map<String, String>? = known.forOrigin(origin)

    override suspend fun close() {
        closed = true
    }

    override suspend fun call(
        method: String,
        args: List<JsonElement?>,
    ): Outcome<JsonElement?> {
        if (closed) return Outcome.Failure(AppError.NotFound("$sourceName is no longer available."))
        return try {
            // The same budget as a script's call: a spec answers through requests that wait on the network, and on a page of any size.
            withTimeoutOrNull(SourceLimits.engineCall) {
                when (method) {
                    "getSearchResults" -> search(args.getOrNull(0) as? JsonObject ?: JsonObject(emptyMap()), args.getOrNull(1))
                    "getMangaDetails" -> details(text(args.getOrNull(0)))
                    "getChapters" -> chapters(text(args.getOrNull(0)))
                    "getChapterDetails" -> pages(text(args.getOrNull(0)), text(args.getOrNull(1)))
                    else -> Outcome.Failure(AppError.Source("$sourceName does not implement $method."))
                }
            } ?: Outcome.Failure(AppError.Network("$sourceName did not answer in time."))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            Outcome.Failure(AppError.Source("$sourceName could not be read: ${failure.message ?: "unknown error"}"))
        }
    }

    // MARK: the four calls

    private suspend fun search(
        request: JsonObject,
        metadata: JsonElement?,
    ): Outcome<JsonElement?> {
        val page = ((metadata as? JsonObject)?.get("page") as? JsonPrimitive)?.intOrNull ?: 1
        val title = request.textOf("title").orEmpty()
        val feedId = request.textOf("feed")
        val list =
            if (title.isNotEmpty()) {
                spec.search ?: return Outcome.Failure(AppError.Source("$sourceName cannot search."))
            } else {
                spec.feeds.firstOrNull { it.id == feedId }?.list ?: spec.feeds.firstOrNull()?.list ?: spec.search
                    ?: return Outcome.Failure(AppError.Source("$sourceName has nothing to browse."))
            }
        val variables =
            mapOf(
                "query" to title,
                "page" to page.toString(),
                "feed" to feedId.orEmpty(),
                "tags" to tagIds(request["includedTags"]),
                "excluded" to tagIds(request["excludedTags"]),
            )
        val read =
            when (val fetched = fetch(list.request, list.type, variables)) {
                is Outcome.Failure -> return fetched
                is Outcome.Success -> fetched.value
            }
        val results = items(list, read).mapNotNull { node -> mangaOf(list.fields, node, read.url, requireTitle = false) }
        val more = if (list.hasNext != null) Expressions.first(list.hasNext, read.root, read.url) != null else results.isNotEmpty()
        return Outcome.Success(
            buildJsonObject {
                put("results", JsonArray(results))
                put("metadata", if (more) buildJsonObject { put("page", page + 1) } else JsonNull)
            },
        )
    }

    private suspend fun details(id: String): Outcome<JsonElement?> {
        val read =
            when (val fetched = fetch(spec.details.request, spec.details.type, mapOf("id" to id))) {
                is Outcome.Failure -> return fetched
                is Outcome.Success -> fetched.value
            }
        val info =
            mangaOf(spec.details.fields, read.root, read.url, requireTitle = true, id = id)
                ?: return Outcome.Failure(AppError.Parse("$sourceName answered a page with no title in it."))
        return Outcome.Success(buildJsonObject { put("mangaInfo", info) })
    }

    private suspend fun chapters(id: String): Outcome<JsonElement?> {
        val list = spec.chapters
        val read =
            when (val fetched = fetch(list.request, list.type, mapOf("id" to id))) {
                is Outcome.Failure -> return fetched
                is Outcome.Success -> fetched.value
            }
        val entries =
            items(list, read).mapNotNull { node ->
                val fields = list.fields.mapValues { (_, expression) -> Expressions.first(expression, node, read.url) }
                val chapterId = fields["id"]?.let { resolved(it) } ?: return@mapNotNull null
                val name = fields["name"]
                val number = fields["number"]?.toDoubleOrNull() ?: name?.let { NUMBER.find(it)?.value?.toDoubleOrNull() }
                buildJsonObject {
                    put("id", chapterId)
                    name?.let { put("name", it) }
                    number?.let { put("number", it) }
                    fields["time"]?.toDoubleOrNull()?.let { put("time", it) }
                    fields["group"]?.let { put("group", it) }
                    fields["volume"]?.let { put("volume", it) }
                }
            }
        return Outcome.Success(JsonArray(entries))
    }

    private suspend fun pages(
        mangaId: String,
        chapterId: String,
    ): Outcome<JsonElement?> {
        val list = spec.pages
        val read =
            when (val fetched = fetch(list.request, list.type, mapOf("id" to mangaId, "chapterId" to chapterId))) {
                is Outcome.Failure -> return fetched
                is Outcome.Success -> fetched.value
            }
        val urlExpression = list.fields["url"] ?: return Outcome.Failure(AppError.Parse("$sourceName names no field for a page's address."))
        val urls = items(list, read).flatMap { Expressions.values(urlExpression, it, read.url) }.map { resolved(it) }
        return Outcome.Success(
            buildJsonObject {
                put("pages", JsonArray(urls.map { JsonPrimitive(it) }))
                put(
                    "referer",
                    spec.headers.entries
                        .firstOrNull { it.key.equals("referer", ignoreCase = true) }
                        ?.value ?: "${spec.baseUrl}/",
                )
            },
        )
    }

    // MARK: reading

    private class Read(
        val url: String,
        val root: Node,
    )

    private fun items(
        list: ListSpec,
        read: Read,
    ): List<Node> = Expressions.items(list.items, read.root)

    private fun mangaOf(
        fields: Map<String, String>,
        node: Node,
        pageUrl: String,
        requireTitle: Boolean,
        id: String? = null,
    ): JsonObject? {
        val values = fields.mapValues { (_, expression) -> Expressions.values(expression, node, pageUrl) }
        val title = values["title"]?.firstOrNull()
        if (requireTitle && title == null) return null
        val mangaId = values["mangaId"]?.firstOrNull()?.let { resolved(it) } ?: id ?: return null
        return buildJsonObject {
            put("mangaId", mangaId)
            for ((key, list) in values) {
                if (key == "mangaId" || list.isEmpty()) continue
                when (key) {
                    "tags" -> put(key, JsonArray(list.map { JsonPrimitive(it) }))
                    "image" -> put(key, resolved(list.first()))
                    "chapters", "rating", "ageRating" -> list.first().toDoubleOrNull()?.let { put(key, it) }
                    "completed" -> put(key, list.first().lowercase() in COMPLETED_WORDS)
                    else -> put(key, list.first())
                }
            }
        }
    }

    private suspend fun fetch(
        request: RequestSpec,
        type: BodyType,
        variables: Map<String, String>,
    ): Outcome<Read> {
        val all = variables + ("baseUrl" to spec.baseUrl)
        val url = resolved(Templates.fill(request.url, all))
        val headers = (spec.headers + request.headers).mapValues { (_, value) -> Templates.fill(value, all) }
        val payload =
            buildJsonObject {
                put(
                    "request",
                    buildJsonObject {
                        put("url", url)
                        put("method", request.method)
                        put("headers", JsonObject(headers.mapValues { JsonPrimitive(it.value) }))
                        request.body?.let { put("body", Templates.fill(it, all)) }
                    },
                )
            }
        return when (val reply = requests.handle(payload, context)) {
            is HostReply.Resolve -> read(reply.value as? JsonObject, type, url)
            is HostReply.Reject -> Outcome.Failure(failure(reply))
            HostReply.None -> Outcome.Failure(AppError.Source("$sourceName did not answer."))
        }
    }

    private fun read(
        answer: JsonObject?,
        type: BodyType,
        url: String,
    ): Outcome<Read> {
        val status =
            (answer?.get("status") as? JsonPrimitive)?.intOrNull ?: return Outcome.Failure(AppError.Source("$sourceName did not answer."))
        val body = (answer["data"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        if (status !in 200..299) {
            val wait = ((answer["headers"] as? JsonObject)?.get("retry-after") as? JsonPrimitive)?.contentOrNull?.toIntOrNull()
            return Outcome.Failure(AppError.Http(status, "$sourceName answered HTTP $status.", wait))
        }
        return try {
            val root =
                when (type) {
                    BodyType.Html -> Node.Html(Ksoup.parse(body, url))
                    BodyType.Json -> Node.Json(Json.parseToJsonElement(body))
                }
            Outcome.Success(Read(url, root))
        } catch (_: SerializationException) {
            Outcome.Failure(AppError.Parse("$sourceName answered something that is not JSON."))
        }
    }

    private fun failure(reply: HostReply.Reject): AppError =
        when (reply.kind) {
            HostErrorKind.Challenge -> reply.origin?.let { AppError.Challenge(it, reply.message) } ?: AppError.Source(reply.message)
            HostErrorKind.Blocked -> AppError.Blocked(reply.message)
            HostErrorKind.NotFound -> AppError.NotFound(reply.message)
            else -> AppError.Source(reply.message)
        }

    /** [value] as a full address: a relative one is resolved against the source's base address. */
    private fun resolved(value: String): String = Expressions.absolute(value, "${spec.baseUrl}/")

    private fun text(value: JsonElement?): String = (value as? JsonPrimitive)?.contentOrNull.orEmpty()

    private fun JsonObject.textOf(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }

    private fun tagIds(value: JsonElement?): String =
        (value as? JsonArray)?.mapNotNull { ((it as? JsonObject)?.get("id") as? JsonPrimitive)?.contentOrNull }?.joinToString(",").orEmpty()

    private companion object {
        val METHODS = setOf("getSearchResults", "getMangaDetails", "getChapters", "getChapterDetails")
        val NUMBER = Regex("""\d+(?:\.\d+)?""")
        val COMPLETED_WORDS = setOf("true", "completed", "complete", "finished", "ended")
    }
}
