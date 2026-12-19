package moe.boundless.data.moderation

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.network.TransportRequest
import moe.boundless.core.network.TransportResponse
import kotlin.coroutines.cancellation.CancellationException

internal const val MODERATION_API = "https://boundless.moe/api/app/admin/panel"

private const val SUCCESS_FROM = 200
private const val SUCCESS_BELOW = 300
private const val STATUS_UNAUTHORIZED = 401
private const val STATUS_FORBIDDEN = 403
private const val STATUS_NOT_FOUND = 404
private const val STATUS_RATE_LIMITED = 429

/** What the creator is told when the site's firewall or rate limit answers instead of its API. */
internal const val MODERATION_BLOCKED = "Blocked by the firewall or rate limited. Please try again later."

/** What a server that has not been given the panel yet answers: the app asks for a route the website does not have. */
internal const val PANEL_MISSING = "The moderation panel is not on this server yet."

/** [ModerationRepository] over the app's HTTP transport, calling the creator-only `/api/app/admin/panel` routes of boundless.moe. */
internal class HttpModerationRepository(
    private val transport: HttpTransport,
    private val userAgent: String,
    private val base: String = MODERATION_API,
) : ModerationRepository {
    override suspend fun overview(accessToken: String): Outcome<PanelOverview> =
        read(get(accessToken, "/overview")) { Outcome.Success(parseOverview(it)) }

    override suspend fun reports(
        accessToken: String,
        status: ReportStatus,
        sort: ReportSort,
        page: Int,
    ): Outcome<ModerationPage<ReportGroup>> =
        read(get(accessToken, "/reports", "status" to status.key, "sort" to sort.key, "page" to page.toString())) {
            Outcome.Success(parsePage(it, "groups") { group -> parseReportGroup(group) })
        }

    override suspend fun held(
        accessToken: String,
        sort: HeldSort,
        page: Int,
    ): Outcome<ModerationPage<HeldComment>> =
        read(get(accessToken, "/held", "sort" to sort.key, "page" to page.toString())) {
            Outcome.Success(parsePage(it, "rows", ::parseHeld))
        }

    override suspend fun comments(
        accessToken: String,
        status: CommentStatus,
        query: String,
        username: String,
        page: Int,
    ): Outcome<CommentArchive> =
        read(get(accessToken, "/comments", "status" to status.key, "q" to query, "user" to username, "page" to page.toString())) {
            Outcome.Success(
                CommentArchive(
                    page = parsePage(it, "rows", ::parseComment),
                    counts = parseStatusCounts(it.obj("counts")),
                    author = parsePerson(it.obj("author")),
                ),
            )
        }

    override suspend fun standing(accessToken: String): Outcome<Standing> =
        read(get(accessToken, "/standing")) {
            Outcome.Success(
                Standing(
                    banned = it.list("banned").mapNotNull(::parseStandingEntry),
                    muted = it.list("muted").mapNotNull(::parseStandingEntry),
                    expired = it.list("expired").mapNotNull(::parseStandingEntry),
                ),
            )
        }

    override suspend fun log(
        accessToken: String,
        action: LogAction?,
        username: String,
        page: Int,
    ): Outcome<ModerationLog> =
        read(get(accessToken, "/log", "action" to (action?.key ?: "all"), "user" to username, "page" to page.toString())) { root ->
            val counts =
                root.obj("counts")?.mapNotNull { (key, value) ->
                    (value as? JsonPrimitive)?.content?.toIntOrNull()?.let { key to it }
                }
            Outcome.Success(ModerationLog(parsePage(root, "rows", ::parseLogEntry), counts.orEmpty().toMap()))
        }

    override suspend fun accounts(
        accessToken: String,
        query: String,
        filter: AccountFilter,
        sort: AccountSort,
        page: Int,
    ): Outcome<ModerationPage<AccountRow>> =
        read(get(accessToken, "/users", "q" to query, "filter" to filter.key, "sort" to sort.key, "page" to page.toString())) {
            Outcome.Success(parsePage(it, "accounts", ::parseAccountRow))
        }

    override suspend fun account(
        accessToken: String,
        username: String,
    ): Outcome<AccountDetail> =
        read(get(accessToken, "/users/${username.encodePath()}")) {
            parseAccountDetail(it)?.let { detail -> Outcome.Success(detail) } ?: unreadable("account")
        }

    override suspend fun resolveReport(
        accessToken: String,
        reportId: String,
    ): Outcome<String> = act(accessToken, "/reports/${reportId.encodePath()}/resolve")

    override suspend fun removeComment(
        accessToken: String,
        commentId: String,
        reason: String?,
        clearReports: Boolean,
    ): Outcome<String> =
        act(accessToken, "/comments/${commentId.encodePath()}/remove") {
            put("reason", reason.orNull())
            put("clear", clearReports)
        }

    override suspend fun releaseComment(
        accessToken: String,
        commentId: String,
        reason: String?,
    ): Outcome<String> = act(accessToken, "/comments/${commentId.encodePath()}/release") { put("reason", reason.orNull()) }

    override suspend fun clearReports(
        accessToken: String,
        commentId: String,
    ): Outcome<String> = act(accessToken, "/comments/${commentId.encodePath()}/clear-reports")

    override suspend fun mute(
        accessToken: String,
        userId: String,
        length: MuteLength,
        reason: String?,
    ): Outcome<String> =
        act(accessToken, "/users/${userId.encodePath()}/mute") {
            put("token", length.token)
            put("reason", reason.orNull())
        }

    override suspend fun unmute(
        accessToken: String,
        userId: String,
    ): Outcome<String> = act(accessToken, "/users/${userId.encodePath()}/unmute")

    override suspend fun ban(
        accessToken: String,
        userId: String,
        reason: String?,
    ): Outcome<String> = act(accessToken, "/users/${userId.encodePath()}/ban") { put("reason", reason.orNull()) }

    override suspend fun unban(
        accessToken: String,
        userId: String,
    ): Outcome<String> = act(accessToken, "/users/${userId.encodePath()}/unban")

    override suspend fun applyStanding(
        accessToken: String,
        username: String,
        ban: Boolean,
        length: MuteLength,
        reason: String?,
    ): Outcome<String> =
        act(accessToken, "/standing/apply") {
            put("username", username)
            put("action", if (ban) "ban" else "mute")
            put("token", length.token)
            put("reason", reason.orNull())
        }

    override suspend fun setVerified(
        accessToken: String,
        username: String,
        verified: Boolean,
    ): Outcome<String> = act(accessToken, "/users/${username.encodePath()}/verified") { put("verified", verified) }

    override suspend fun setPrivate(
        accessToken: String,
        username: String,
        isPrivate: Boolean,
    ): Outcome<String> = act(accessToken, "/users/${username.encodePath()}/private") { put("isPrivate", isPrivate) }

    override suspend fun setCanAnimate(
        accessToken: String,
        username: String,
        canAnimate: Boolean,
    ): Outcome<String> = act(accessToken, "/users/${username.encodePath()}/can-animate") { put("canAnimate", canAnimate) }

    override suspend fun setBio(
        accessToken: String,
        username: String,
        bio: String,
    ): Outcome<String> = act(accessToken, "/users/${username.encodePath()}/bio") { put("bio", bio) }

    override suspend fun removeAvatar(
        accessToken: String,
        username: String,
    ): Outcome<String> = act(accessToken, "/users/${username.encodePath()}/avatar/remove")

    override suspend fun removeBanner(
        accessToken: String,
        username: String,
    ): Outcome<String> = act(accessToken, "/users/${username.encodePath()}/banner/remove")

    private fun get(
        token: String,
        path: String,
        vararg query: Pair<String, String>,
    ): TransportRequest {
        val pairs = query.filter { it.second.isNotEmpty() }
        val url =
            if (pairs.isEmpty()) {
                "$base$path"
            } else {
                "$base$path?" +
                    pairs.joinToString("&") { "${it.first}=${it.second.encodeQuery()}" }
            }
        return TransportRequest("GET", url, headers(json = false, token = token))
    }

    // An action posts its body as JSON and answers with the sentence to show.
    private suspend fun act(
        token: String,
        path: String,
        body: (kotlinx.serialization.json.JsonObjectBuilder.() -> Unit)? = null,
    ): Outcome<String> {
        val json = buildJsonObject { body?.invoke(this) }.toString()
        val request = TransportRequest("POST", "$base$path", headers(json = true, token = token), json)
        return read(request) { Outcome.Success(it.text("message") ?: "Done.") }
    }

    private fun headers(
        json: Boolean,
        token: String,
    ): Map<String, String> =
        buildMap {
            put("User-Agent", userAgent)
            put("Accept", "application/json")
            if (json) put("Content-Type", "application/json")
            put("Authorization", "Bearer $token")
        }

    private suspend fun <T> read(
        request: TransportRequest,
        map: (JsonObject) -> Outcome<T>,
    ): Outcome<T> =
        when (val sent = send(request)) {
            is Outcome.Failure -> {
                sent
            }

            is Outcome.Success -> {
                val parsed = runCatching { Json.parseToJsonElement(sent.value.body.decodeToString()) }.getOrNull() as? JsonObject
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
                val text = response.body.decodeToString()
                if (looksBlocked(response, text)) {
                    Outcome.Failure(AppError.Blocked(MODERATION_BLOCKED))
                } else if (response.status !in SUCCESS_FROM until SUCCESS_BELOW) {
                    Outcome.Failure(AppError.Http(response.status, refusal(response.status, text)))
                } else {
                    sent
                }
            }
        }

    // A firewall or rate limiter answers with a page, not the API's JSON. A refusal that carries the API's own message stays a plain failure.
    private fun looksBlocked(
        response: TransportResponse,
        text: String,
    ): Boolean {
        if (response.status == STATUS_RATE_LIMITED) return true
        val page = text.trimStart().startsWith("<") || response.headers["content-type"]?.contains("text/html", ignoreCase = true) == true
        return when (response.status) {
            in SUCCESS_FROM until SUCCESS_BELOW -> page
            STATUS_UNAUTHORIZED, STATUS_FORBIDDEN -> page || text.isEmpty()
            else -> false
        }
    }

    private fun refusal(
        status: Int,
        text: String,
    ): String {
        val message =
            runCatching { Json.parseToJsonElement(text) as? JsonObject }
                .getOrNull()
                ?.text("error")
                ?.takeIf { it.isNotBlank() }
        return when {
            message == "Not found." || (status == STATUS_NOT_FOUND && message == null) -> PANEL_MISSING
            message != null -> message
            else -> "boundless.moe returned HTTP $status"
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

    private fun <T> unreadable(what: String): Outcome<T> =
        Outcome.Failure(AppError.Parse("boundless.moe sent a $what that could not be read."))

    private fun String?.orNull(): JsonElement = this?.trim()?.takeIf { it.isNotEmpty() }?.let { JsonPrimitive(it) } ?: JsonNull
}

// A path segment keeps letters, digits and the few marks a username or an id has; anything else is percent encoded.
private fun String.encodePath(): String =
    map {
        if (it.isLetterOrDigit() || it == '-' || it == '_' ||
            it == '.'
        ) {
            it.toString()
        } else {
            it.percent()
        }
    }.joinToString("")

private fun String.encodeQuery(): String =
    map {
        if (it.isLetterOrDigit() || it == '-' || it == '_' || it == '.' ||
            it == '~'
        ) {
            it.toString()
        } else {
            it.percent()
        }
    }.joinToString("")

private fun Char.percent(): String {
    val bytes = toString().encodeToByteArray()
    return bytes.joinToString("") { "%" + (it.toInt() and 0xFF).toString(16).uppercase().padStart(2, '0') }
}
