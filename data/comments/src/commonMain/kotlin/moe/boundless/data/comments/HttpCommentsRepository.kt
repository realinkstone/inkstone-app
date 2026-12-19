package moe.boundless.data.comments

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ServerSourceIds
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.network.TransportRequest
import moe.boundless.core.network.TransportResponse
import kotlin.coroutines.cancellation.CancellationException

internal const val COMMENTS_API = "https://boundless.moe/api/app"

private const val SUCCESS_FROM = 200
private const val SUCCESS_BELOW = 300
private const val STATUS_UNAUTHORIZED = 401
private const val STATUS_FORBIDDEN = 403
private const val STATUS_RATE_LIMITED = 429
private const val BYTE_MASK = 0xFF
private const val ASCII_LIMIT = 128
private const val HEX = 16

/** What the reader is told when the site's firewall or rate limit answers instead of its API. */
internal const val FIREWALL_MESSAGE = "Blocked by the firewall or rate limited. Please try again later."

/** [CommentsRepository] over the app's HTTP transport. The calls are the signed out routes of boundless.moe's app API. */
internal class HttpCommentsRepository(
    private val transport: HttpTransport,
    private val userAgent: String,
    private val base: String = COMMENTS_API,
) : CommentsRepository {
    override suspend fun thread(target: CommentTarget): Outcome<CommentThread> {
        // A title of the reader's own server is never sent to ours.
        if (ServerSourceIds.isServer(target.sourceId)) {
            return Outcome.Failure(AppError.InvalidInput("Comments are not available for titles from your own server."))
        }
        val body =
            buildJsonObject {
                put("sourceId", target.sourceId)
                put("mangaId", target.mangaId)
                put("title", target.title)
                put("medium", target.medium)
                put("coverUrl", target.coverUrl?.let { JsonPrimitive(it) } ?: JsonNull)
            }
        val request = TransportRequest("POST", "$base/comments/thread", headers(json = true), body.toString())
        return read(request) { root -> parseThread(root)?.let { Outcome.Success(it) } ?: unreadable("thread") }
    }

    override suspend fun preview(threadId: String): Outcome<CommentThread> =
        read(TransportRequest("GET", "$base/threads/${threadId.encodePath()}", headers(json = false))) { root ->
            parseThread(root)?.let { Outcome.Success(it) } ?: unreadable("thread")
        }

    override suspend fun comments(
        threadId: String,
        accessToken: String?,
    ): Outcome<List<Comment>> =
        read(TransportRequest("GET", "$base/comments/${threadId.encodePath()}", headers(json = false, token = accessToken))) { root ->
            val list = (root.asObjectOrNull()?.get("comments") as? JsonArray) ?: return@read unreadable("comment list")
            Outcome.Success(list.mapNotNull(::parseComment))
        }

    override suspend fun post(
        accessToken: String,
        draft: CommentDraft,
    ): Outcome<Comment> {
        val body =
            buildJsonObject {
                put("threadId", draft.threadId)
                put("parentId", draft.parentId?.let { JsonPrimitive(it) } ?: JsonNull)
                put("body", draft.body)
                put("isSpoiler", draft.isSpoiler)
                put("chapterLabel", draft.chapterLabel?.let { JsonPrimitive(it) } ?: JsonNull)
                draft.chapterNumber?.let { put("chapterNumber", it) }
                draft.rating?.let { put("rating", it) }
                draft.gifUrl?.let { put("gifUrl", it) }
            }
        val request = TransportRequest("POST", "$base/comments", headers(json = true, token = accessToken), body.toString())
        return read(request) { root -> parseComment(root)?.let { Outcome.Success(it) } ?: unreadable("comment") }
    }

    override suspend fun delete(
        accessToken: String,
        commentId: String,
    ): Outcome<Unit> =
        done(TransportRequest("DELETE", "$base/comments/${commentId.encodePath()}", headers(json = false, token = accessToken)))

    override suspend fun vote(
        accessToken: String,
        commentId: String,
        value: Int?,
    ): Outcome<Unit> {
        val id = commentId.encodePath()
        return if (value == null) {
            done(TransportRequest("POST", "$base/comments/$id/unvote", headers(json = false, token = accessToken)))
        } else {
            done(
                TransportRequest(
                    "POST",
                    "$base/comments/$id/vote",
                    headers(json = true, token = accessToken),
                    buildJsonObject { put("value", value) }.toString(),
                ),
            )
        }
    }

    override suspend fun react(
        accessToken: String,
        commentId: String,
        emoji: String,
        add: Boolean,
    ): Outcome<List<CommentReaction>> {
        val action = if (add) "react" else "unreact"
        val request =
            TransportRequest(
                "POST",
                "$base/comments/${commentId.encodePath()}/$action",
                headers(json = true, token = accessToken),
                buildJsonObject { put("emoji", emoji) }.toString(),
            )
        return read(request) { root ->
            val list = root.asObjectOrNull()?.get("reactions") as? JsonArray ?: return@read unreadable("reaction list")
            Outcome.Success(list.mapNotNull(::parseReaction))
        }
    }

    override suspend fun report(
        accessToken: String,
        commentId: String,
        reason: String,
    ): Outcome<Unit> =
        done(
            TransportRequest(
                "POST",
                "$base/comments/${commentId.encodePath()}/report",
                headers(json = true, token = accessToken),
                buildJsonObject { put("reason", reason) }.toString(),
            ),
        )

    override suspend fun gifs(
        accessToken: String,
        query: String,
        cursor: String?,
    ): Outcome<GifPage> {
        val params =
            buildString {
                append("limit=24")
                if (query.isNotBlank()) append("&q=").append(query.trim().take(100).encodeQuery())
                if (!cursor.isNullOrBlank()) append("&pos=").append(cursor.encodeQuery())
            }
        val request = TransportRequest("GET", "$base/gifs/search?$params", headers(json = false, token = accessToken))
        return read(request) { root -> parseGifPage(root)?.let { Outcome.Success(it) } ?: unreadable("GIF list") }
    }

    override suspend fun block(
        accessToken: String,
        userId: String,
        blocked: Boolean,
    ): Outcome<Unit> =
        done(
            TransportRequest(
                "POST",
                "$base/users/${userId.encodePath()}/${if (blocked) "block" else "unblock"}",
                headers(json = false, token = accessToken),
            ),
        )

    // A call whose answer is a success or a refusal and nothing more to read.
    private suspend fun done(request: TransportRequest): Outcome<Unit> =
        when (val sent = send(request)) {
            is Outcome.Failure -> sent
            is Outcome.Success -> Outcome.Success(Unit)
        }

    private fun headers(
        json: Boolean,
        token: String? = null,
    ): Map<String, String> =
        buildMap {
            put("User-Agent", userAgent)
            put("Accept", "application/json")
            if (json) put("Content-Type", "application/json")
            if (token != null) put("Authorization", "Bearer $token")
        }

    private suspend fun <T> read(
        request: TransportRequest,
        map: (JsonElement) -> Outcome<T>,
    ): Outcome<T> =
        when (val sent = send(request)) {
            is Outcome.Failure -> {
                sent
            }

            is Outcome.Success -> {
                val parsed = runCatching { Json.parseToJsonElement(sent.value.body.decodeToString()) }.getOrNull()
                if (parsed == null) unreadable("answer") else map(parsed)
            }
        }

    // The response of a call that worked; a firewall page, a refusal and a lost connection are failures with words safe to show.
    private suspend fun send(request: TransportRequest): Outcome<TransportResponse> =
        when (val sent = executeSafely(request)) {
            is Outcome.Failure -> {
                sent
            }

            is Outcome.Success -> {
                val response = sent.value
                if (looksBlocked(response)) {
                    Outcome.Failure(AppError.Blocked(FIREWALL_MESSAGE))
                } else if (response.status !in SUCCESS_FROM until SUCCESS_BELOW) {
                    Outcome.Failure(
                        AppError.Http(
                            response.status,
                            serverMessage(response) ?: "boundless.moe returned HTTP ${response.status}",
                        ),
                    )
                } else {
                    sent
                }
            }
        }

    // A firewall or a rate limiter answers with a page, not the API's JSON: an HTML body where success or a refusal should be JSON, or
    // a 429, or a 401 or 403 with no JSON error in it. A refusal that carries the API's own message stays a plain HTTP failure.
    private fun looksBlocked(response: TransportResponse): Boolean {
        val status = response.status
        if (status == STATUS_RATE_LIMITED) return true
        val text = response.body.decodeToString().trimStart()
        val page = text.startsWith("<") || response.headers["content-type"]?.contains("text/html", ignoreCase = true) == true
        return when (status) {
            in SUCCESS_FROM until SUCCESS_BELOW -> page
            STATUS_UNAUTHORIZED, STATUS_FORBIDDEN -> page || text.isEmpty()
            else -> false
        }
    }

    private suspend fun executeSafely(request: TransportRequest): Outcome<TransportResponse> =
        try {
            transport.execute(request)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            Outcome.Failure(AppError.Network(failure.message ?: "The request failed."))
        }

    private fun serverMessage(response: TransportResponse): String? =
        runCatching { Json.parseToJsonElement(response.body.decodeToString()).asObjectOrNull()?.get("error") }
            .getOrNull()
            ?.let { (it as? JsonPrimitive)?.takeIf { primitive -> primitive.isString }?.content }
            ?.takeIf { it.isNotBlank() }

    private fun <T> unreadable(what: String): Outcome<T> =
        Outcome.Failure(AppError.Parse("boundless.moe sent a $what that could not be read."))

    // A query value, percent encoded as UTF-8 so a search such as "café" or "😂" reaches the server as it was typed.
    private fun String.encodeQuery(): String =
        buildString {
            for (byte in this@encodeQuery.encodeToByteArray()) {
                val code = byte.toInt() and BYTE_MASK
                val char = code.toChar()
                if (code < ASCII_LIMIT && (char.isLetterOrDigit() || char == '-' || char == '_' || char == '.' || char == '~')) {
                    append(char)
                } else {
                    append('%').append(code.toString(HEX).uppercase().padStart(2, '0'))
                }
            }
        }

    // A thread id is opaque; keep anything that is not a plain id character out of the path.
    private fun String.encodePath(): String =
        map {
            if (it.isLetterOrDigit() || it == '-' ||
                it == '_'
            ) {
                it.toString()
            } else {
                "%" +
                    it.code
                        .toString(16)
                        .uppercase()
                        .padStart(2, '0')
            }
        }.joinToString("")
}
