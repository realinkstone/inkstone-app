package moe.boundless.data.tracking

import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.tracking.LocalTrackStatus
import moe.boundless.core.model.tracking.RemoteLibraryItem
import moe.boundless.core.model.tracking.RemoteLibraryPage
import moe.boundless.core.model.tracking.TrackLibraryEntry
import moe.boundless.core.model.tracking.TrackSearchResult
import moe.boundless.core.model.tracking.TrackerId
import moe.boundless.core.model.tracking.UpdateLibraryEntryOptions
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.network.TransportRequest
import moe.boundless.core.security.SecureRandomBytes
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Boundless's MangaBaka app ("Native App", public, PKCE S256). */
public const val MANGABAKA_CLIENT_ID: String = "LQZrKeoNAmkGhvweiwztsYxmXQlcEgFM"

/** Where MangaBaka sends the reader back. */
public const val MANGABAKA_REDIRECT: String = "boundless://auth/mangabaka"

private const val ISSUER = "https://mangabaka.org/auth"
private const val SCOPES = "openid profile library.read library.write offline_access"
private const val AUTHORIZE = "https://mangabaka.org/auth/oauth2/authorize"
private const val TOKEN = "https://mangabaka.org/auth/oauth2/token"
private const val API = "https://api.mangabaka.org"
private const val NAME = "MangaBaka"
private const val DEFAULT_LIFETIME_SECONDS = 3600L
private const val REFRESH_SKEW_SECONDS = 120L
private const val RATE_LIMIT_RETRIES = 2
private const val MAX_INLINE_WAIT_SECONDS = 30
private const val FEED_LIMIT = 1000
private const val TOO_MANY = 429
private const val NOT_FOUND = 404
private val RATING_STEPS = setOf(1, 5, 10, 20, 25)

private const val LIST_PAGE = 100

/**
 * MangaBaka: OAuth2 code with PKCE S256 as a public client, all on the device, and a REST v1 API keyed by the MangaBaka series id,
 * which is also the entry id. Scores are 0 to 100 and 0 means unset. Every write and every single title read is v1 (stable). The
 * whole list is read through the v2 (beta) change feed, [libraryChanges]. A 429 is retried twice after its Retry-After, or after
 * a fixed delay when none comes, and a wait longer than [MAX_INLINE_WAIT_SECONDS] is handed to the caller instead. The last wire
 * state seen per title is kept so an edit never flattens `considering` into plan to read.
 */
internal class MangaBakaTracker(
    private val transport: HttpTransport,
    private val userAgent: String,
    private val random: SecureRandomBytes,
    private val clock: Clock = Clock.System,
    private val retryDelay: Duration = 5.seconds,
) : TrackerAdapter {
    override val id: TrackerId = TrackerId.MangaBaka
    override val signIn: TrackerSignInMethod = TrackerSignInMethod.RedirectOnDevice
    override val refreshes: Boolean = true
    override val hasLibraryChanges: Boolean = true

    private val lastWire = HashMap<String, String>()

    override fun authorize(): TrackerAuthChallenge {
        val verifier = Pkce.verifier(random)
        val state = Pkce.state(random)
        val query =
            listOf(
                "response_type=code",
                "client_id=${encode(MANGABAKA_CLIENT_ID)}",
                "redirect_uri=${encode(MANGABAKA_REDIRECT)}",
                "scope=${encode(SCOPES)}",
                "state=${encode(state)}",
                "code_challenge=${Pkce.challengeS256(verifier)}",
                "code_challenge_method=S256",
            ).joinToString("&")
        return TrackerAuthChallenge("$AUTHORIZE?$query", verifier = verifier, state = state)
    }

    override suspend fun exchangeCode(
        code: String,
        verifier: String?,
    ): Outcome<TrackerSignIn> {
        val tokens =
            tokenRequest(
                mapOf(
                    "grant_type" to "authorization_code",
                    "client_id" to MANGABAKA_CLIENT_ID,
                    "redirect_uri" to MANGABAKA_REDIRECT,
                    "code" to code,
                    "code_verifier" to (verifier ?: return Outcome.Failure(AppError.InvalidInput("$NAME needs the code verifier."))),
                ),
                previousRefresh = null,
            ).orReturn { return it }
        val profile = profile(tokens.accessToken).orReturn { return it }
        return Outcome.Success(TrackerSignIn(tokens, TrackerIdentity(profile.first, profile.second)))
    }

    override suspend fun refresh(refreshToken: String): Outcome<TrackerTokens> =
        tokenRequest(
            mapOf("grant_type" to "refresh_token", "client_id" to MANGABAKA_CLIENT_ID, "refresh_token" to refreshToken, "scope" to SCOPES),
            previousRefresh = refreshToken,
        )

    // Refresh two minutes early. A date that cannot be read counts as expired.
    override fun isExpired(
        expiresAt: String,
        now: Instant,
    ): Boolean = endsWithin(expiresAt, now, REFRESH_SKEW_SECONDS)

    override suspend fun scoreStep(token: String): Outcome<Int?> {
        val data = request("GET", "/v1/my/profile", token).orReturn { return it }.obj?.child("data") ?: return Outcome.Success(null)
        return Outcome.Success(data.int("rating_steps")?.takeIf { it in RATING_STEPS })
    }

    override suspend fun search(
        token: String,
        query: String,
    ): Outcome<List<TrackSearchResult>> {
        val raw = request("GET", "/v1/series/search?q=${encode(query)}&limit=20", token).orReturn { return it }.obj
        val data = raw?.list("data") ?: return Outcome.Success(emptyList())
        return Outcome.Success(data.mapNotNull { it.obj }.mapNotNull(::searchResult))
    }

    override suspend fun findEntry(
        token: String,
        trackerUserId: String,
        remoteId: String,
    ): Outcome<TrackLibraryEntry?> {
        val answer = request("GET", "/v1/my/library/$remoteId", token)
        if (answer is Outcome.Failure) {
            if ((answer.error as? AppError.Http)?.status == NOT_FOUND) {
                lastWire.remove(remoteId)
                return Outcome.Success(null)
            }
            return answer
        }
        val data = (answer as Outcome.Success).value.obj?.child("data") ?: return Outcome.Success(null)
        return Outcome.Success(entryOf(remoteId, data))
    }

    // The v1 `data` object and the feed's `current` carry the same fields.
    private fun entryOf(
        remoteId: String,
        data: JsonObject,
    ): TrackLibraryEntry {
        val wire = data.str("state") ?: "plan_to_read"
        lastWire[remoteId] = wire
        return TrackLibraryEntry(
            libraryEntryId = remoteId,
            progress = positive(data, "progress_chapter") ?: 0,
            status = wire,
            score = data.num("rating")?.let { kotlin.math.round(it).toInt() }?.takeIf { it > 0 },
            completedAt = day(data.str("finish_date")),
            startedAt = day(data.str("start_date")),
        )
    }

    // Lists and any type or action this build does not know are skipped. A delete carries only the series id.
    override suspend fun libraryChanges(
        token: String,
        cursor: String?,
    ): Outcome<LibraryChangesPage> {
        val query = "limit=$FEED_LIMIT" + (cursor?.let { "&cursor=${encode(it)}" } ?: "")
        val root = request("GET", "/v2/my/library/changes?$query", token).orReturn { return it }.obj
        val page = root?.child("pagination") ?: return parseFailure(NAME, "the change feed had no pagination")
        val next = page.str("cursor")?.takeIf { it.isNotEmpty() } ?: return parseFailure(NAME, "the change feed had no cursor")
        val more = page.flag("more") ?: return parseFailure(NAME, "the change feed did not say if there is more")
        val changes = root.list("data").orEmpty().mapNotNull { (it as? JsonObject)?.let(::feedChange) }
        return Outcome.Success(LibraryChangesPage(changes, next, more))
    }

    private fun feedChange(item: JsonObject): LibraryChange? {
        if (item.str("type") != "entry") return null
        val current = item.child("current") ?: return null
        val remoteId = current.idText("series_id") ?: return null
        return when (item.str("action")) {
            "upsert" -> {
                LibraryChange.Upsert(remoteId, entryOf(remoteId, current))
            }

            "delete" -> {
                lastWire.remove(remoteId)
                LibraryChange.Delete(remoteId)
            }

            else -> {
                null
            }
        }
    }

    override val hasLibraryList: Boolean = true

    // v1 lists the entries with their series. A page of entries with no series object anywhere is refused, so a change in what the
    // tracker sends shows as an error and not as an empty list.
    override suspend fun listLibrary(
        token: String,
        trackerUserId: String,
        cursor: String?,
    ): Outcome<RemoteLibraryPage> {
        val page = cursor?.toIntOrNull() ?: 1
        val root = request("GET", "/v1/my/library?limit=$LIST_PAGE&page=$page", token).orReturn { return it }.obj
        val rows = root?.list("data").orEmpty().mapNotNull { it.obj }
        val series = rows.map { it.child("series") ?: it.child("Series") }
        if (rows.isNotEmpty() && series.all { it == null }) return parseFailure(NAME, "the list had no titles")
        val items =
            rows.zip(series).mapNotNull { (entry, info) ->
                val found = info?.let(::searchResult) ?: return@mapNotNull null
                val state = entry.str("state") ?: "plan_to_read"
                RemoteLibraryItem(
                    tracker = id,
                    remoteId = found.remoteId,
                    entryId = found.remoteId,
                    title = found.title,
                    altTitles =
                        listOfNotNull(info.str("native_title"), info.str("romanized_title")).filter {
                            it.isNotBlank() &&
                                it != found.title
                        },
                    coverUrl = found.coverUrl,
                    status = parseStatus(state),
                    progress = positive(entry, "progress_chapter") ?: 0,
                    totalChapters = found.totalChapters,
                    score = entry.num("rating")?.let { kotlin.math.round(it).toInt() }?.takeIf { it > 0 },
                    format = found.format,
                )
            }
        val more = root?.child("pagination")?.str("next") != null
        return Outcome.Success(RemoteLibraryPage(items, if (more) (page + 1).toString() else null))
    }

    // The batch endpoint creates or patches, so an entry that exists is safe.
    override suspend fun createEntry(
        token: String,
        remoteId: String,
        progress: Int,
        status: LocalTrackStatus,
    ): Outcome<String> {
        val series = remoteId.toLongOrNull() ?: return Outcome.Failure(AppError.InvalidInput("$NAME needs a number for the title."))
        val body =
            buildJsonArray {
                add(
                    buildJsonObject {
                        put("series_id", series)
                        put("state", wire(status))
                        if (progress > 0) put("progress_chapter", progress)
                    },
                )
            }
        request("POST", "/v1/my/library/batch", token, body).orReturn { return it }
        lastWire[remoteId] = wire(status)
        return Outcome.Success(remoteId)
    }

    override suspend fun updateEntry(
        token: String,
        entryId: String,
        progress: Int,
        status: LocalTrackStatus,
        options: UpdateLibraryEntryOptions,
    ): Outcome<Unit> {
        val keepConsidering = lastWire[entryId] == "considering" && status == LocalTrackStatus.PlanToRead
        val wire = wire(status)
        val body =
            buildJsonObject {
                if (!keepConsidering) put("state", wire)
                put("progress_chapter", progress.coerceAtLeast(0))
                options.score?.let { put("rating", it.coerceIn(0, MAX_SCORE)) }
                options.completedAt?.let { put("finish_date", it) }
                options.startedAt?.let { put("start_date", it) }
            }
        request("PATCH", "/v1/my/library/$entryId", token, body).orReturn { return it }
        if (!keepConsidering) lastWire[entryId] = wire
        return Outcome.Success(Unit)
    }

    override suspend fun deleteEntry(
        token: String,
        entryId: String,
    ): Outcome<Unit> {
        val answer = request("DELETE", "/v1/my/library/$entryId", token)
        if (answer is Outcome.Failure && (answer.error as? AppError.Http)?.status != NOT_FOUND) return answer
        lastWire.remove(entryId)
        return Outcome.Success(Unit)
    }

    // `considering` and a state this build does not know read as plan to read.
    override fun parseStatus(wire: String): LocalTrackStatus =
        when (wire) {
            "reading" -> LocalTrackStatus.Reading
            "completed" -> LocalTrackStatus.Completed
            "dropped" -> LocalTrackStatus.Dropped
            "paused" -> LocalTrackStatus.OnHold
            "rereading" -> LocalTrackStatus.Repeating
            else -> LocalTrackStatus.PlanToRead
        }

    private fun wire(status: LocalTrackStatus): String =
        when (status) {
            LocalTrackStatus.Reading -> "reading"
            LocalTrackStatus.Completed -> "completed"
            LocalTrackStatus.PlanToRead -> "plan_to_read"
            LocalTrackStatus.Dropped -> "dropped"
            LocalTrackStatus.OnHold -> "paused"
            LocalTrackStatus.Repeating -> "rereading"
        }

    private suspend fun profile(token: String): Outcome<Pair<String, String>> {
        val data = request("GET", "/v1/my/profile", token).orReturn { return it }.obj?.child("data")
        val userId = data?.idText("id") ?: return parseFailure(NAME, "the profile had no user")
        val name = data.str("preferred_username")?.takeIf { it.isNotBlank() } ?: data.str("nickname")?.takeIf { it.isNotBlank() } ?: userId
        return Outcome.Success(userId to name)
    }

    private suspend fun tokenRequest(
        fields: Map<String, String>,
        previousRefresh: String?,
    ): Outcome<TrackerTokens> {
        val json = request("POST", TOKEN, null, form = formBody(fields)).orReturn { return it }.obj
        val access = json?.str("access_token")?.takeIf { it.isNotEmpty() } ?: return parseFailure(NAME, "sign in returned no access token")
        val lifetime = json.long("expires_in") ?: DEFAULT_LIFETIME_SECONDS
        // Rotation may omit a new refresh token: the old one stays good.
        val refresh = json.str("refresh_token")?.takeIf { it.isNotEmpty() } ?: previousRefresh
        return Outcome.Success(TrackerTokens(access, refresh, expiryText(clock.now(), lifetime)))
    }

    private fun searchResult(series: JsonObject): TrackSearchResult? {
        val merged = series.str("state") == "merged" && series["merged_with"] != null && series["merged_with"] !is JsonNull
        val id = (if (merged) series.idText("merged_with") else series.idText("id")) ?: return null
        val title = title(series) ?: return null
        val cover = series["cover"]
        val x250 = cover.obj?.get("x250")
        val coverUrl = x250.obj?.str("x1") ?: (x250 as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content
        val start = series.child("published")?.str("start_date")
        val rating = series.num("rating")
        return TrackSearchResult(
            tracker = this.id,
            remoteId = id,
            title = title,
            coverUrl = coverUrl,
            totalChapters = positive(series, "total_chapters"),
            meanScore = rating?.div(RATING_TO_TEN),
            year = start?.takeIf { it.length >= YEAR_LENGTH }?.substring(0, YEAR_LENGTH)?.toIntOrNull(),
            format = format(series.str("type")),
        )
    }

    private fun title(series: JsonObject): String? {
        series.str("title")?.takeIf { it.isNotBlank() }?.let { return it }
        val titles = series.list("titles")?.mapNotNull { it.obj } ?: return null
        val primary = titles.firstOrNull { it.flag("is_primary") == true } ?: titles.firstOrNull()
        return primary?.str("title")?.takeIf { it.isNotBlank() }
    }

    private fun format(type: String?): String? =
        when {
            type.isNullOrEmpty() -> null
            type == "oel" -> "OEL"
            else -> type.replaceFirstChar { it.uppercase() }
        }

    private fun positive(
        json: JsonObject,
        key: String,
    ): Int? = json.num(key)?.takeIf { it > 0 }?.let { kotlin.math.floor(it).toInt() }

    private fun day(value: String?): String? = value?.takeIf { it.length >= DAY_LENGTH }?.substring(0, DAY_LENGTH)

    private suspend fun request(
        method: String,
        urlOrPath: String,
        token: String?,
        json: JsonElement? = null,
        form: String? = null,
    ): Outcome<JsonElement?> {
        val url = if (urlOrPath.startsWith("http")) urlOrPath else "$API$urlOrPath"
        val headers =
            buildMap {
                put("Accept", "application/json")
                put("User-Agent", userAgent)
                if (token != null) put("Authorization", bearer(token))
                if (json != null) put("Content-Type", "application/json")
                if (form != null) put("Content-Type", "application/x-www-form-urlencoded")
            }
        val body = json?.toString() ?: form
        var attempt = 0
        while (true) {
            val answer = transport.answer(TransportRequest(method, url, headers, body)).orReturn { return it }
            if (answer.status == TOO_MANY) {
                val asked = answer.retryAfterSeconds
                if (attempt < RATE_LIMIT_RETRIES && (asked == null || asked <= MAX_INLINE_WAIT_SECONDS)) {
                    attempt++
                    delay(asked?.seconds ?: retryDelay)
                    continue
                }
                return refused(NAME, answer.status, message(answer), asked)
            }
            if (!answer.ok) return refused(NAME, answer.status, message(answer))
            return Outcome.Success(answer.json)
        }
    }

    private fun message(answer: Answer): String? {
        if (answer.status == TrackerAdapter.UNAUTHORIZED) return "unauthorized"
        val json = answer.json.obj
        json?.str("message")?.takeIf { it.isNotEmpty() }?.let { return it }
        val error = json?.str("error")
        val description = json?.str("error_description")
        if (error != null && description != null) return "$error: $description"
        if (error != null) return error
        if (answer.status != TOO_MANY) return null
        return answer.retryAfterSeconds?.let { "too many requests, try again in $it seconds" } ?: "too many requests, try again soon"
    }

    private companion object {
        const val MAX_SCORE = 100
        const val RATING_TO_TEN = 10.0
        const val YEAR_LENGTH = 4
        const val DAY_LENGTH = 10
    }
}
