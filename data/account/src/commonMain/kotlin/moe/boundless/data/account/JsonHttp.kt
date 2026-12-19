package moe.boundless.data.account

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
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
import moe.boundless.core.network.TransportResponse
import kotlin.coroutines.cancellation.CancellationException

private const val SUCCESS_FROM = 200
private const val SUCCESS_BELOW = 300
private const val STATUS_UNAUTHORIZED = 401
private const val STATUS_FORBIDDEN = 403
private const val STATUS_RATE_LIMITED = 429

/** What the reader is told when a firewall or a rate limit answers instead of the API. */
internal const val BLOCKED_MESSAGE = "Blocked by the firewall or rate limited. Please try again later."

/** The keys a server writes its refusal in: GoTrue uses `msg`, the site's API uses `error`, older GoTrue uses `error_description`. */
private val MESSAGE_KEYS = listOf("msg", "message", "error_description", "error")

private val lenientJson = Json { ignoreUnknownKeys = true }

/** A status and the JSON object that came with it, successful or not. */
internal class RefusableAnswer(
    val status: Int,
    val body: JsonObject,
) {
    val ok: Boolean get() = status in SUCCESS_FROM until SUCCESS_BELOW
}

/**
 * Sends a request and reads the answer as a JSON object. A refusal is [AppError.Http] with the server's own words, a page where
 * JSON should be is [AppError.Blocked], and failing to get any answer is [AppError.Network].
 */
internal class JsonHttp(
    private val transport: HttpTransport,
) {
    suspend fun send(
        request: TransportRequest,
        bodyExpected: Boolean = true,
    ): Outcome<JsonObject> =
        when (val sent = executeSafely(request)) {
            is Outcome.Failure -> {
                sent
            }

            is Outcome.Success -> {
                val response = sent.value
                val text = response.body.decodeToString()
                when {
                    looksBlocked(response, text) -> {
                        Outcome.Failure(AppError.Blocked(BLOCKED_MESSAGE))
                    }

                    response.status !in SUCCESS_FROM until SUCCESS_BELOW -> {
                        Outcome.Failure(
                            AppError.Http(
                                response.status,
                                refusalMessage(text) ?: "The server returned HTTP ${response.status}.",
                            ),
                        )
                    }

                    !bodyExpected && text.isBlank() -> {
                        Outcome.Success(JsonObject(emptyMap()))
                    }

                    else -> {
                        (parse(text) as? JsonObject)?.let { Outcome.Success(it) }
                            ?: Outcome.Failure(AppError.Parse("The server sent an answer that could not be read."))
                    }
                }
            }
        }

    /**
     * Like [send], but a refusal that carries a JSON object comes back as an answer with its status instead of an error, for a call
     * whose refusals are data (a form's field errors). A page where JSON should be and a failure to get an answer are still errors.
     */
    suspend fun sendKeepingRefusal(request: TransportRequest): Outcome<RefusableAnswer> =
        when (val sent = executeSafely(request)) {
            is Outcome.Failure -> {
                sent
            }

            is Outcome.Success -> {
                val response = sent.value
                val text = response.body.decodeToString()
                val parsed = parse(text) as? JsonObject
                when {
                    looksBlocked(response, text) -> {
                        Outcome.Failure(AppError.Blocked(BLOCKED_MESSAGE))
                    }

                    parsed != null -> {
                        Outcome.Success(RefusableAnswer(response.status, parsed))
                    }

                    response.status in SUCCESS_FROM until SUCCESS_BELOW -> {
                        Outcome.Failure(AppError.Parse("The server sent an answer that could not be read."))
                    }

                    else -> {
                        Outcome.Failure(AppError.Http(response.status, "The server returned HTTP ${response.status}."))
                    }
                }
            }
        }

    /** Like [send] for an answer that is a JSON array, such as a list of rows. */
    suspend fun sendArray(request: TransportRequest): Outcome<JsonArray> =
        when (val sent = executeSafely(request)) {
            is Outcome.Failure -> {
                sent
            }

            is Outcome.Success -> {
                val response = sent.value
                val text = response.body.decodeToString()
                when {
                    looksBlocked(response, text) -> {
                        Outcome.Failure(AppError.Blocked(BLOCKED_MESSAGE))
                    }

                    response.status !in SUCCESS_FROM until SUCCESS_BELOW -> {
                        Outcome.Failure(
                            AppError.Http(
                                response.status,
                                refusalMessage(text) ?: "The server returned HTTP ${response.status}.",
                            ),
                        )
                    }

                    else -> {
                        (parse(text) as? JsonArray)?.let { Outcome.Success(it) }
                            ?: Outcome.Failure(AppError.Parse("The server sent an answer that could not be read."))
                    }
                }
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

    // A firewall answers with a page, not JSON: an HTML body where success should be JSON, a 429, or a 401 or 403 with no JSON in it.
    private fun looksBlocked(
        response: TransportResponse,
        text: String,
    ): Boolean {
        if (response.status == STATUS_RATE_LIMITED) return true
        val trimmed = text.trimStart()
        val page = trimmed.startsWith("<") || response.headers["content-type"]?.contains("text/html", ignoreCase = true) == true
        return when (response.status) {
            in SUCCESS_FROM until SUCCESS_BELOW -> page
            STATUS_UNAUTHORIZED, STATUS_FORBIDDEN -> page || trimmed.isEmpty()
            else -> false
        }
    }

    private fun refusalMessage(text: String): String? {
        val root = parse(text) as? JsonObject ?: return null
        return MESSAGE_KEYS.firstNotNullOfOrNull { root.text(it)?.takeIf(String::isNotBlank) }
    }

    private fun parse(text: String): JsonElement? = runCatching { lenientJson.parseToJsonElement(text) }.getOrNull()
}

internal fun JsonElement?.asObject(): JsonObject? = this as? JsonObject

internal fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

internal fun JsonObject.flag(key: String): Boolean? = (this[key] as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull

internal fun JsonObject.whole(key: String): Long? = (this[key] as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull

internal fun JsonObject.small(key: String): Int? = (this[key] as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull

internal fun JsonObject.decimal(key: String): Double? = (this[key] as? JsonPrimitive)?.takeUnless { it.isString }?.doubleOrNull
