package moe.boundless.data.servers.kavita

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.network.TransportRequest
import moe.boundless.core.network.TransportResponse
import moe.boundless.data.servers.ServerAuthKind
import moe.boundless.data.servers.ServerLogin
import moe.boundless.data.servers.komga.LOGIN_REFUSED
import moe.boundless.data.servers.komga.NO_LOGIN
import moe.boundless.data.servers.komga.SERVER_TIMEOUT_MILLIS
import moe.boundless.data.servers.komga.encode
import moe.boundless.data.servers.statusFailure
import okio.ByteString.Companion.decodeBase64
import kotlin.time.Clock

private const val JSON_CAP_BYTES: Long = 32L * 1024 * 1024
private const val USER_AGENT = "Boundless"
private const val PLUGIN_NAME = "Boundless"
private const val FRESH_MARGIN_MILLIS = 60_000L

internal val kavitaJson =
    Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }

/** What a signed in Kavita session holds. It lives in memory only: the login is the one thing saved, and in the secret store. */
internal class KavitaSession(
    val token: String,
    val refreshToken: String,
    /** The key some Kavita versions want in the query of a picture, or null when the server gave none. */
    val apiKey: String?,
    val expiresAtMillis: Long?,
) {
    fun fresh(now: Long): Boolean = expiresAtMillis == null || expiresAtMillis - now > FRESH_MARGIN_MILLIS
}

/** The sessions of the saved Kavita servers, by server id, shared by the client, the progress queue and the picture loaders. */
internal class KavitaSessions {
    private val gate = Mutex()
    private val kept = HashMap<String, KavitaSession>()

    suspend fun current(id: String): KavitaSession? = gate.withLock { kept[id] }

    suspend fun store(
        id: String,
        session: KavitaSession,
    ) {
        gate.withLock { kept[id] = session }
    }

    suspend fun forget(id: String) {
        gate.withLock { kept.remove(id) }
    }

    /** One sign in or refresh at a time, so a page of covers does not sign in once each. */
    val exclusive: Mutex = Mutex()
}

/** A page of a list: [last] is true when there is no page after it. */
internal class KavitaListing<T>(
    val items: List<T>,
    val last: Boolean,
)

/**
 * Kavita's REST API over one server's [transport]. The login is read for every sign in from [login] and goes only into that call.
 * Requests carry a JWT: an API key is exchanged for one with `Plugin/authenticate`, a name and password with `Account/login`. A 401
 * renews the JWT once (refresh token, then a new sign in) and retries once; a second 401 is a refused login.
 */
internal class KavitaApi(
    private val serverId: String,
    private val baseUrl: String,
    private val transport: HttpTransport,
    private val sessions: KavitaSessions,
    private val clock: Clock = Clock.System,
    private val login: suspend () -> ServerLogin?,
) {
    /** A valid session: the kept one, or a new one when there is none or it is about to end. */
    suspend fun session(): Outcome<KavitaSession> {
        val now = clock.now().toEpochMilliseconds()
        sessions.current(serverId)?.takeIf { it.fresh(now) }?.let { return Outcome.Success(it) }
        return sessions.exclusive.withLock {
            val again = sessions.current(serverId)
            if (again != null && again.fresh(clock.now().toEpochMilliseconds())) Outcome.Success(again) else renew(again)
        }
    }

    private suspend fun renewAfterRefusal(used: KavitaSession): Outcome<KavitaSession> =
        sessions.exclusive.withLock {
            val now = sessions.current(serverId)
            if (now != null && now.token != used.token) Outcome.Success(now) else renew(now)
        }

    private suspend fun renew(stale: KavitaSession?): Outcome<KavitaSession> {
        if (stale != null && stale.refreshToken.isNotBlank()) {
            val refreshed = refresh(stale)
            if (refreshed != null) {
                sessions.store(serverId, refreshed)
                return Outcome.Success(refreshed)
            }
        }
        val signedIn = login() ?: return Outcome.Failure(AppError.Http(HTTP_UNAUTHORIZED, NO_LOGIN))
        val answer = authenticate(signedIn)
        if (answer is Outcome.Success) sessions.store(serverId, answer.value) else sessions.forget(serverId)
        return answer
    }

    private suspend fun refresh(stale: KavitaSession): KavitaSession? {
        val body =
            buildJsonObject {
                put("token", stale.token)
                put("refreshToken", stale.refreshToken)
            }.toString()
        val response =
            (
                transport.execute(
                    request("POST", "/api/Account/refresh-token", emptyList(), body, null),
                ) as? Outcome.Success
            )?.value
        if (response == null || response.status !in HTTP_OK..HTTP_LAST_OK) return null
        val tokens = decode(response, KavitaTokens.serializer(), "Kavita") as? Outcome.Success ?: return null
        if (tokens.value.token.isBlank()) return null
        return KavitaSession(
            token = tokens.value.token,
            refreshToken = tokens.value.refreshToken.ifBlank { stale.refreshToken },
            apiKey = stale.apiKey,
            expiresAtMillis = expiryOf(tokens.value.token),
        )
    }

    private suspend fun authenticate(signedIn: ServerLogin): Outcome<KavitaSession> {
        val call =
            if (signedIn.authKind == ServerAuthKind.ApiKey) {
                request(
                    "POST",
                    "/api/Plugin/authenticate",
                    listOf("apiKey" to signedIn.secret, "pluginName" to PLUGIN_NAME),
                    null,
                    null,
                )
            } else {
                val body =
                    buildJsonObject {
                        put("username", signedIn.username.orEmpty())
                        put("password", signedIn.secret)
                    }.toString()
                request("POST", "/api/Account/login", emptyList(), body, null)
            }
        val response =
            when (val answer = transport.execute(call)) {
                is Outcome.Failure -> return answer
                is Outcome.Success -> answer.value
            }
        if (response.status in REFUSED_ON_SIGN_IN) return Outcome.Failure(AppError.Http(HTTP_UNAUTHORIZED, LOGIN_REFUSED))
        statusFailure(response)?.let { return Outcome.Failure(it) }
        val user =
            when (val parsed = decode(response, KavitaUser.serializer(), "Kavita")) {
                is Outcome.Failure -> return parsed
                is Outcome.Success -> parsed.value
            }
        if (user.token.isBlank()) return Outcome.Failure(AppError.Http(HTTP_UNAUTHORIZED, LOGIN_REFUSED))
        val pictureKey = if (signedIn.authKind == ServerAuthKind.ApiKey) signedIn.secret else user.apiKey.ifBlank { null }
        return Outcome.Success(KavitaSession(user.token, user.refreshToken, pictureKey, expiryOf(user.token)))
    }

    suspend fun libraries(): Outcome<List<KavitaLibrary>> =
        get("/api/Library/libraries", emptyList(), ListSerializer(KavitaLibrary.serializer()))

    /** Every series of the server (or of [libraryId]) by name. [page] counts from 0. */
    suspend fun allSeries(
        page: Int,
        size: Int,
        libraryId: String?,
    ): Outcome<KavitaListing<KavitaSeries>> =
        listing(
            "/api/Series/all-v2",
            page,
            size,
            filterBody(libraryId, sortByName = true),
            ListSerializer(KavitaSeries.serializer()),
        )

    suspend fun recentlyAdded(
        page: Int,
        size: Int,
    ): Outcome<KavitaListing<KavitaSeries>> =
        listing(
            "/api/Series/recently-added-v2",
            page,
            size,
            filterBody(null, sortByName = false),
            ListSerializer(KavitaSeries.serializer()),
        )

    suspend fun recentlyUpdated(
        page: Int,
        size: Int,
    ): Outcome<KavitaListing<KavitaGroupedSeries>> =
        listing("/api/Series/recently-updated-series", page, size, null, ListSerializer(KavitaGroupedSeries.serializer()))

    suspend fun onDeck(
        page: Int,
        size: Int,
    ): Outcome<KavitaListing<KavitaSeries>> = listing("/api/Series/on-deck", page, size, null, ListSerializer(KavitaSeries.serializer()))

    suspend fun search(text: String): Outcome<KavitaSearchResults> =
        get(
            "/api/Search/search",
            listOf("queryString" to text, "includeChapterAndFiles" to "false"),
            KavitaSearchResults.serializer(),
        )

    suspend fun series(id: String): Outcome<KavitaSeries> = get("/api/Series/${encode(id)}", emptyList(), KavitaSeries.serializer())

    suspend fun metadata(seriesId: String): Outcome<KavitaMetadata> =
        get("/api/Series/metadata", listOf("seriesId" to seriesId), KavitaMetadata.serializer())

    suspend fun volumes(seriesId: String): Outcome<List<KavitaVolume>> =
        get("/api/Series/volumes", listOf("seriesId" to seriesId), ListSerializer(KavitaVolume.serializer()))

    /** The pages and the ids of a chapter. Kavita prepares the chapter's pictures for reading as it answers. */
    suspend fun chapterInfo(chapterId: String): Outcome<KavitaChapterInfo> =
        get("/api/Reader/chapter-info", listOf("chapterId" to chapterId, "includeDimensions" to "false"), KavitaChapterInfo.serializer())

    suspend fun saveProgress(body: KavitaProgressBody): Outcome<Unit> =
        empty("/api/Reader/progress", kavitaJson.encodeToString(KavitaProgressBody.serializer(), body))

    suspend fun markRead(body: KavitaMarkReadBody): Outcome<Unit> =
        empty("/api/Reader/mark-chapter-read", kavitaJson.encodeToString(KavitaMarkReadBody.serializer(), body))

    suspend fun markUnread(body: KavitaMarkUnreadBody): Outcome<Unit> =
        empty("/api/Reader/mark-multiple-unread", kavitaJson.encodeToString(KavitaMarkUnreadBody.serializer(), body))

    /** The address of a series cover. The picture loader adds the login for this origin when it fetches. */
    fun seriesCoverUrl(id: String): String = "$baseUrl/api/Image/series-cover?seriesId=${encode(id)}"

    /** Page [page] (0 based) of a chapter. */
    fun pageUrl(
        chapterId: String,
        page: Int,
    ): String = "$baseUrl/api/Reader/image?chapterId=${encode(chapterId)}&page=$page"

    fun fileUrl(chapterId: String): String = "$baseUrl/api/Download/chapter?chapterId=${encode(chapterId)}"

    private suspend fun <T> listing(
        path: String,
        page: Int,
        size: Int,
        body: String?,
        serializer: KSerializer<List<T>>,
    ): Outcome<KavitaListing<T>> {
        val query = listOf("PageNumber" to (page + 1).toString(), "PageSize" to size.toString())
        val response =
            when (val answer = send("POST", path, query, body)) {
                is Outcome.Failure -> return answer
                is Outcome.Success -> answer.value
            }
        val items =
            when (val parsed = decode(response, serializer, "Kavita")) {
                is Outcome.Failure -> return parsed
                is Outcome.Success -> parsed.value
            }
        return Outcome.Success(KavitaListing(items, lastPage(response, page + 1, size, items.size)))
    }

    private fun lastPage(
        response: TransportResponse,
        number: Int,
        size: Int,
        count: Int,
    ): Boolean {
        val header = response.headers["pagination"]
        if (header != null) {
            val info = runCatching { kavitaJson.decodeFromString(KavitaPagination.serializer(), header) }.getOrNull()
            if (info != null && info.totalPages > 0) return number >= info.totalPages
        }
        return count < size
    }

    private fun filterBody(
        libraryId: String?,
        sortByName: Boolean,
    ): String =
        buildJsonObject {
            putJsonArray("statements") {
                if (libraryId != null) {
                    add(
                        buildJsonObject {
                            put("comparison", COMPARE_EQUAL)
                            put("field", FIELD_LIBRARIES)
                            put("value", libraryId)
                        },
                    )
                }
            }
            put("combination", COMBINE_AND)
            if (sortByName) {
                putJsonObject("sortOptions") {
                    put("sortField", SORT_NAME)
                    put("isAscending", true)
                }
            }
            put("limitTo", 0)
        }.toString()

    private suspend fun <T> get(
        path: String,
        query: List<Pair<String, String>>,
        serializer: KSerializer<T>,
    ): Outcome<T> =
        when (val answer = send("GET", path, query, null)) {
            is Outcome.Failure -> answer
            is Outcome.Success -> decode(answer.value, serializer, "Kavita")
        }

    private suspend fun empty(
        path: String,
        body: String,
    ): Outcome<Unit> =
        when (val answer = send("POST", path, emptyList(), body)) {
            is Outcome.Failure -> answer
            is Outcome.Success -> Outcome.Success(Unit)
        }

    private suspend fun send(
        verb: String,
        path: String,
        query: List<Pair<String, String>>,
        body: String?,
    ): Outcome<TransportResponse> {
        var session =
            when (val answer = session()) {
                is Outcome.Failure -> return answer
                is Outcome.Success -> answer.value
            }
        var answer = transport.execute(request(verb, path, query, body, session))
        if (answer is Outcome.Success && answer.value.status == HTTP_UNAUTHORIZED) {
            session =
                when (val renewed = renewAfterRefusal(session)) {
                    is Outcome.Failure -> return renewed
                    is Outcome.Success -> renewed.value
                }
            answer = transport.execute(request(verb, path, query, body, session))
        }
        return when (answer) {
            is Outcome.Failure -> answer
            is Outcome.Success -> statusFailure(answer.value)?.let { Outcome.Failure(it) } ?: answer
        }
    }

    private fun request(
        verb: String,
        path: String,
        query: List<Pair<String, String>>,
        body: String?,
        session: KavitaSession?,
    ): TransportRequest {
        val headers = LinkedHashMap<String, String>()
        headers["Accept"] = "application/json"
        headers["User-Agent"] = USER_AGENT
        if (body != null) headers["Content-Type"] = "application/json"
        if (session != null) headers["Authorization"] = "Bearer ${session.token}"
        val url = baseUrl + path + if (query.isEmpty()) "" else "?" + query.joinToString("&") { (k, v) -> "${encode(k)}=${encode(v)}" }
        return TransportRequest(
            method = verb,
            url = url,
            headers = headers,
            body = body,
            timeoutMillis = SERVER_TIMEOUT_MILLIS,
            repeatable = verb == "GET",
            maxBodyBytes = JSON_CAP_BYTES,
        )
    }

    private companion object {
        const val HTTP_OK = 200
        const val HTTP_LAST_OK = 299
        const val HTTP_UNAUTHORIZED = 401
        val REFUSED_ON_SIGN_IN = setOf(400, 401, 403)
        const val COMPARE_EQUAL = 0
        const val FIELD_LIBRARIES = 19
        const val COMBINE_AND = 1
        const val SORT_NAME = 1
    }
}

internal fun <T> decode(
    response: TransportResponse,
    serializer: KSerializer<T>,
    kind: String,
): Outcome<T> =
    try {
        Outcome.Success(kavitaJson.decodeFromString(serializer, response.body.decodeToString()))
    } catch (_: SerializationException) {
        Outcome.Failure(AppError.Parse("This address answered, but not like a $kind server. Check the address."))
    } catch (_: IllegalArgumentException) {
        Outcome.Failure(AppError.Parse("This address answered, but not like a $kind server. Check the address."))
    }

/** The `exp` of a JWT in epoch milliseconds, or null when the token is not one. */
internal fun expiryOf(token: String): Long? {
    val payload =
        token
            .split('.')
            .getOrNull(1)
            ?.decodeBase64()
            ?.utf8() ?: return null
    val exp =
        try {
            (kavitaJson.parseToJsonElement(payload).jsonObject["exp"] as? JsonPrimitive)?.longOrNull
        } catch (_: IllegalArgumentException) {
            null
        }
    return exp?.times(MILLIS_PER_SECOND)
}

private const val MILLIS_PER_SECOND = 1000L

/** Where Kavita wants the login in the query of the picture and file addresses the loaders fetch (older versions, and `Reader/image`). */
internal object KavitaUrls {
    private val keyed = listOf("/api/Image/", "/api/Reader/image", "/api/Reader/pdf", "/api/Reader/bookmark-image")

    /** True for an address of [baseUrl] whose request takes `apiKey` in its query. */
    fun takesKey(
        baseUrl: String,
        url: String,
    ): Boolean {
        if (!url.startsWith(baseUrl)) return false
        val rest = url.substring(baseUrl.length)
        return keyed.any { rest.startsWith(it) } && "apiKey=" !in url
    }

    fun withKey(
        url: String,
        key: String,
    ): String = url + (if ('?' in url) "&" else "?") + "apiKey=" + encode(key)
}
