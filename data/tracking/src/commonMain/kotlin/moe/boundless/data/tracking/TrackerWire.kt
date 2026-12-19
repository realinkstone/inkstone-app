package moe.boundless.data.tracking

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.network.TransportRequest
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** One response with its text and, when it is JSON, the tree. */
internal class Answer(
    val status: Int,
    val text: String,
    /** Header names in lower case. */
    val headers: Map<String, String> = emptyMap(),
) {
    val ok: Boolean get() = status in 200..299

    /** The whole seconds a `Retry-After` header asks for. A date form, a negative number or text that is not a number reads as none. */
    val retryAfterSeconds: Int? get() = headers["retry-after"]?.trim()?.toIntOrNull()?.takeIf { it >= 0 }

    val json: JsonElement? by lazy { if (text.isBlank()) null else runCatching { Json.parseToJsonElement(text) }.getOrNull() }
}

/** True for a GraphQL document that only reads, which may be sent twice (see [TransportRequest.repeatable]); a mutation may not. */
internal fun onlyReads(document: String): Boolean = !document.trimStart().startsWith("mutation")

/** Sends [request] and answers whatever status came back. Only a request that got no response is a failure. */
internal suspend fun HttpTransport.answer(request: TransportRequest): Outcome<Answer> =
    try {
        when (val sent = execute(request)) {
            is Outcome.Failure -> sent
            is Outcome.Success -> Outcome.Success(Answer(sent.value.status, sent.value.body.decodeToString(), sent.value.headers))
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (
        @Suppress("TooGenericExceptionCaught") failure: Exception,
    ) {
        Outcome.Failure(AppError.Network(failure.message ?: "The request failed."))
    }

internal inline fun <T> Outcome<T>.orReturn(early: (Outcome.Failure) -> Nothing): T =
    when (this) {
        is Outcome.Failure -> early(this)
        is Outcome.Success -> value
    }

/** The failure for a response the tracker refused, 401 first so a caller can tell a dead token from the rest. */
internal fun refused(
    tracker: String,
    status: Int,
    detail: String?,
    retryAfterSeconds: Int? = null,
): Outcome.Failure =
    if (status == TrackerAdapter.UNAUTHORIZED) {
        Outcome.Failure(AppError.Http(status, "$tracker: unauthorized (401)"))
    } else {
        Outcome.Failure(AppError.Http(status, "$tracker: ${detail?.takeIf { it.isNotBlank() } ?: "HTTP $status"}", retryAfterSeconds))
    }

internal fun parseFailure(
    tracker: String,
    what: String,
): Outcome.Failure = Outcome.Failure(AppError.Parse("$tracker: $what"))

internal val JsonElement?.obj: JsonObject? get() = this as? JsonObject
internal val JsonElement?.arr: JsonArray? get() = this as? JsonArray

internal fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

internal fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.let { it.intOrNull ?: it.doubleOrNull?.toInt() }

internal fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull

internal fun JsonObject.num(key: String): Double? = (this[key] as? JsonPrimitive)?.doubleOrNull

internal fun JsonObject.flag(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull

internal fun JsonObject.child(key: String): JsonObject? = this[key] as? JsonObject

internal fun JsonObject.list(key: String): JsonArray? = this[key] as? JsonArray

/** Any scalar as text: an id may arrive as a number or a string. */
internal fun JsonObject.idText(key: String): String? =
    (this[key] as? JsonPrimitive)?.takeUnless { it is JsonNull }?.content?.takeIf { it.isNotEmpty() }

/** The reader's token as a header value. */
internal fun bearer(token: String): String = "Bearer $token"

private const val HEX = "0123456789ABCDEF"

/** Percent encodes everything but the unreserved characters, the way a form and a query string want it. */
internal fun encode(value: String): String =
    buildString {
        for (byte in value.encodeToByteArray()) {
            val c = byte.toInt() and 0xFF
            val plain = c < 0x80 && (c.toChar().isLetterOrDigit() || c.toChar() in "-._~")
            if (plain) append(c.toChar()) else append('%').append(HEX[c shr 4]).append(HEX[c and 15])
        }
    }

internal fun formBody(fields: Map<String, String>): String = fields.entries.joinToString("&") { "${encode(it.key)}=${encode(it.value)}" }

/** An expiry [seconds] from [now], as the ISO-8601 text the server rows hold. */
internal fun expiryText(
    now: Instant,
    seconds: Long,
): String = (now + seconds.seconds).toString()

/** True when [expiresAt] is within [margin] seconds of [now]. Text that is not a date counts as expired. */
internal fun endsWithin(
    expiresAt: String,
    now: Instant,
    marginSeconds: Long,
): Boolean {
    val ends = runCatching { Instant.parse(expiresAt) }.getOrNull() ?: return true
    return now >= ends - marginSeconds.seconds
}
