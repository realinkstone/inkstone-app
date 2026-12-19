package moe.boundless.data.social

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.network.TransportRequest
import moe.boundless.core.network.TransportResponse
import kotlin.coroutines.cancellation.CancellationException

/** The mobile facing API of boundless.moe. */
internal const val COMMUNITY_API = "https://boundless.moe/api/app"

private const val SUCCESS_FROM = 200
private const val SUCCESS_BELOW = 300
private const val STATUS_UNAUTHORIZED = 401
private const val STATUS_FORBIDDEN = 403
private const val STATUS_NOT_FOUND = 404
private const val STATUS_RATE_LIMITED = 429
private const val BLOCKED_MESSAGE = "Blocked by the firewall or rate limited. Please try again later."

private val lenientJson = Json { ignoreUnknownKeys = true }

/** Whether a call needs the reader's token. A board read signed out is the only call that does not. */
internal enum class Auth { Required, Optional }

/**
 * Sends a community call and reads the answer. A refusal is read by the server's error code into a [CommunityError], so no
 * repository looks at a status. A page where JSON should be is a firewall, not an answer.
 */
internal class CommunityHttp(
    private val auth: CommunityAuth,
    private val transport: HttpTransport,
    private val userAgent: String,
    private val base: String = COMMUNITY_API,
) {
    suspend fun get(
        path: String,
        query: List<Pair<String, String?>> = emptyList(),
        mode: Auth = Auth.Required,
    ): CommunityResult<JsonElement> = send("GET", path, query, null, mode)

    suspend fun post(
        path: String,
        body: JsonObject? = null,
    ): CommunityResult<JsonElement> = send("POST", path, emptyList(), body ?: JsonObject(emptyMap()), Auth.Required)

    suspend fun put(
        path: String,
        body: JsonObject,
    ): CommunityResult<JsonElement> = send("PUT", path, emptyList(), body, Auth.Required)

    suspend fun delete(path: String): CommunityResult<JsonElement> = send("DELETE", path, emptyList(), null, Auth.Required)

    private suspend fun send(
        method: String,
        path: String,
        query: List<Pair<String, String?>>,
        body: JsonObject?,
        mode: Auth,
    ): CommunityResult<JsonElement> {
        val token = auth.accessToken()
        if (token == null && mode == Auth.Required) return CommunityResult.Failure(CommunityError.Unauthorized())
        val headers = mutableMapOf("User-Agent" to userAgent, "Accept" to "application/json")
        if (token != null) headers["Authorization"] = "Bearer $token"
        if (body != null) headers["Content-Type"] = "application/json"
        val request = TransportRequest(method, base + path + queryString(query), headers, body?.toString())
        val sent: Outcome<TransportResponse> =
            try {
                transport.execute(request)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (
                @Suppress("TooGenericExceptionCaught") failure: Exception,
            ) {
                Outcome.Failure(AppError.Network(failure.message ?: "The request failed."))
            }
        return when (sent) {
            is Outcome.Failure -> CommunityResult.Failure(CommunityError.Failed(sent.error))
            is Outcome.Success -> read(sent.value)
        }
    }

    private fun read(response: TransportResponse): CommunityResult<JsonElement> {
        val text = response.body.decodeToString()
        val parsed = runCatching { lenientJson.parseToJsonElement(text) }.getOrNull()
        val status = response.status
        if (status in SUCCESS_FROM until SUCCESS_BELOW) {
            return when {
                text.isBlank() -> CommunityResult.Success(JsonNull)
                parsed == null -> CommunityResult.Failure(looksPage(response, text))
                else -> CommunityResult.Success(parsed)
            }
        }
        val obj = parsed as? JsonObject
        return CommunityResult.Failure(
            if (obj == null) {
                nonJson(status, response, text)
            } else {
                communityError(status, obj)
            },
        )
    }

    private fun looksPage(
        response: TransportResponse,
        text: String,
    ): CommunityError =
        if (isPage(response, text)) {
            CommunityError.Failed(AppError.Blocked(BLOCKED_MESSAGE))
        } else {
            CommunityError.Failed(AppError.Parse("The server sent an answer that could not be read."))
        }

    private fun nonJson(
        status: Int,
        response: TransportResponse,
        text: String,
    ): CommunityError =
        when {
            isPage(response, text) || status == STATUS_RATE_LIMITED -> CommunityError.Failed(AppError.Blocked(BLOCKED_MESSAGE))
            status == STATUS_UNAUTHORIZED -> CommunityError.Unauthorized()
            status == STATUS_FORBIDDEN -> CommunityError.Forbidden()
            status == STATUS_NOT_FOUND -> CommunityError.NotFound()
            else -> CommunityError.Failed(AppError.Http(status, "The server returned HTTP $status."))
        }

    private fun isPage(
        response: TransportResponse,
        text: String,
    ): Boolean = text.trimStart().startsWith("<") || response.headers["content-type"]?.contains("text/html", ignoreCase = true) == true
}

/** Query text for [pairs]; a null value is left out. */
internal fun queryString(pairs: List<Pair<String, String?>>): String {
    val parts = pairs.mapNotNull { (key, value) -> value?.let { "$key=${encode(it)}" } }
    return if (parts.isEmpty()) "" else parts.joinToString("&", prefix = "?")
}

private const val HEX = "0123456789ABCDEF"
private const val BYTE_MASK = 0xFF
private const val NIBBLE_BITS = 4
private const val NIBBLE_MASK = 0x0F

/** Percent encodes one path piece or query value. Only letters, digits and `-._~` stay as they are. */
internal fun encode(text: String): String =
    buildString {
        text.encodeToByteArray().forEach { byte ->
            val c = (byte.toInt() and BYTE_MASK).toChar()
            if (c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '-' || c == '.' || c == '_' || c == '~') {
                append(c)
            } else {
                val v = byte.toInt() and BYTE_MASK
                append('%').append(HEX[v shr NIBBLE_BITS]).append(HEX[v and NIBBLE_MASK])
            }
        }
    }
