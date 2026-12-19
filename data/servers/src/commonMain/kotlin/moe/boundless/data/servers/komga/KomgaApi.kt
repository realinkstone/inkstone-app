package moe.boundless.data.servers.komga

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.network.TransportRequest
import moe.boundless.core.network.TransportResponse
import moe.boundless.data.servers.ServerLogin

internal const val SERVER_TIMEOUT_MILLIS: Long = 45_000
private const val JSON_CAP_BYTES: Long = 32L * 1024 * 1024
private const val USER_AGENT = "Boundless"

/** What a reader is told when the server refuses the login. A screen reads the status (401 or 403) to show it as an auth error. */
internal const val LOGIN_REFUSED = "Your server refused the login. Check the API key, or the username and password."
internal const val ACCESS_DENIED = "Your server does not let this account read that."
internal const val NO_LOGIN = "No login is saved for this server. Edit the server and enter it again."

internal val komgaJson =
    Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }

/**
 * Komga's REST API over one server's [transport]. The login is read for every call from [login] and goes only into that call's request
 * headers. A refused login is an [AppError.Http] 401 or 403 with a sentence a reader can act on; nothing else carries it.
 */
internal class KomgaApi(
    private val baseUrl: String,
    private val transport: HttpTransport,
    private val login: suspend () -> ServerLogin?,
) {
    suspend fun me(): Outcome<KomgaUser> = get("/api/v2/users/me", emptyList(), KomgaUser.serializer())

    suspend fun libraries(): Outcome<List<KomgaLibrary>> = get("/api/v1/libraries", emptyList(), ListSerializer(KomgaLibrary.serializer()))

    /** A page of series from [path] such as `/api/v1/series/latest`. [page] counts from 0. */
    suspend fun series(
        path: String,
        page: Int,
        size: Int,
        query: List<Pair<String, String>> = emptyList(),
    ): Outcome<KomgaPage<KomgaSeries>> =
        get(path, query + listOf("page" to page.toString(), "size" to size.toString()), KomgaPage.serializer(KomgaSeries.serializer()))

    suspend fun onDeck(
        page: Int,
        size: Int,
    ): Outcome<KomgaPage<KomgaBook>> =
        get(
            "/api/v1/books/ondeck",
            listOf("page" to page.toString(), "size" to size.toString()),
            KomgaPage.serializer(KomgaBook.serializer()),
        )

    suspend fun series(id: String): Outcome<KomgaSeries> = get("/api/v1/series/${segment(id)}", emptyList(), KomgaSeries.serializer())

    /** Every book of a series in reading order. */
    suspend fun books(seriesId: String): Outcome<List<KomgaBook>> =
        get(
            "/api/v1/series/${segment(seriesId)}/books",
            listOf("unpaged" to "true", "sort" to "metadata.numberSort,asc"),
            KomgaPage.serializer(KomgaBook.serializer()),
        ).let { answer ->
            when (answer) {
                is Outcome.Success -> Outcome.Success(answer.value.content.filterNot { it.deleted })
                is Outcome.Failure -> answer
            }
        }

    suspend fun book(id: String): Outcome<KomgaBook> = get("/api/v1/books/${segment(id)}", emptyList(), KomgaBook.serializer())

    suspend fun pages(bookId: String): Outcome<List<KomgaPageInfo>> =
        get("/api/v1/books/${segment(bookId)}/pages", emptyList(), ListSerializer(KomgaPageInfo.serializer()))

    suspend fun setProgress(
        bookId: String,
        page: Int?,
        completed: Boolean,
    ): Outcome<Unit> {
        val body = komgaJson.encodeToString(KomgaProgressBody.serializer(), KomgaProgressBody(page = page, completed = completed))
        return empty("PATCH", "/api/v1/books/${segment(bookId)}/read-progress", body)
    }

    suspend fun clearProgress(bookId: String): Outcome<Unit> = empty("DELETE", "/api/v1/books/${segment(bookId)}/read-progress", null)

    /** The address of a series cover. The picture loader adds the login for this origin when it fetches. */
    fun seriesThumbnailUrl(id: String): String = "$baseUrl/api/v1/series/${segment(id)}/thumbnail"

    fun pageUrl(
        bookId: String,
        number: Int,
        convert: Boolean,
    ): String = "$baseUrl/api/v1/books/${segment(bookId)}/pages/$number" + if (convert) "?convert=jpeg" else ""

    fun fileUrl(bookId: String): String = "$baseUrl/api/v1/books/${segment(bookId)}/file"

    private suspend fun <T> get(
        path: String,
        query: List<Pair<String, String>>,
        serializer: KSerializer<T>,
    ): Outcome<T> =
        when (val answer = send("GET", path, query, null, JSON_CAP_BYTES)) {
            is Outcome.Failure -> answer
            is Outcome.Success -> parse(answer.value, serializer)
        }

    private suspend fun empty(
        verb: String,
        path: String,
        body: String?,
    ): Outcome<Unit> =
        when (val answer = send(verb, path, emptyList(), body, JSON_CAP_BYTES)) {
            is Outcome.Failure -> answer
            is Outcome.Success -> Outcome.Success(Unit)
        }

    private suspend fun send(
        verb: String,
        path: String,
        query: List<Pair<String, String>>,
        body: String?,
        cap: Long,
    ): Outcome<TransportResponse> {
        val signedIn = login() ?: return Outcome.Failure(AppError.Http(HTTP_UNAUTHORIZED, NO_LOGIN))
        val headers = LinkedHashMap<String, String>()
        headers["Accept"] = "application/json"
        headers["User-Agent"] = USER_AGENT
        if (body != null) headers["Content-Type"] = "application/json"
        headers.putAll(signedIn.headers())
        val url = baseUrl + path + if (query.isEmpty()) "" else "?" + query.joinToString("&") { (k, v) -> "${encode(k)}=${encode(v)}" }
        val request =
            TransportRequest(
                method = verb,
                url = url,
                headers = headers,
                body = body,
                timeoutMillis = SERVER_TIMEOUT_MILLIS,
                repeatable = verb != "POST",
                maxBodyBytes = cap,
            )
        return when (val answer = transport.execute(request)) {
            is Outcome.Failure -> answer
            is Outcome.Success -> statusOrNull(answer.value)?.let { Outcome.Failure(it) } ?: answer
        }
    }

    private fun <T> parse(
        response: TransportResponse,
        serializer: KSerializer<T>,
    ): Outcome<T> =
        try {
            Outcome.Success(komgaJson.decodeFromString(serializer, response.body.decodeToString()))
        } catch (_: SerializationException) {
            Outcome.Failure(AppError.Parse("This address answered, but not like a Komga server. Check the address."))
        } catch (_: IllegalArgumentException) {
            Outcome.Failure(AppError.Parse("This address answered, but not like a Komga server. Check the address."))
        }

    private fun statusOrNull(response: TransportResponse): AppError? =
        when (response.status) {
            in HTTP_OK..HTTP_LAST_OK -> null
            HTTP_UNAUTHORIZED -> AppError.Http(HTTP_UNAUTHORIZED, LOGIN_REFUSED)
            HTTP_FORBIDDEN -> AppError.Http(HTTP_FORBIDDEN, ACCESS_DENIED)
            HTTP_NOT_FOUND -> AppError.NotFound("Your server does not have that.")
            else -> AppError.Http(response.status, "Your server answered with HTTP ${response.status}.", retryAfterSeconds(response))
        }

    private fun retryAfterSeconds(response: TransportResponse): Int? = response.headers["retry-after"]?.trim()?.toIntOrNull()

    private fun segment(id: String): String = encode(id)

    private companion object {
        const val HTTP_OK = 200
        const val HTTP_LAST_OK = 299
        const val HTTP_UNAUTHORIZED = 401
        const val HTTP_FORBIDDEN = 403
        const val HTTP_NOT_FOUND = 404
    }
}

private const val HEX = "0123456789ABCDEF"

/** Percent encodes everything but the unreserved characters, as the UTF-8 bytes. */
internal fun encode(value: String): String =
    buildString {
        for (byte in value.encodeToByteArray()) {
            val code = byte.toInt() and 0xFF
            val char = code.toChar()
            if (code < 0x80 && (char in 'a'..'z' || char in 'A'..'Z' || char in '0'..'9' || char in "-._~")) {
                append(char)
            } else {
                append('%').append(HEX[code shr 4]).append(HEX[code and 0x0F])
            }
        }
    }
