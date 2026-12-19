package moe.boundless.data.tracking

import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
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
import kotlin.math.roundToInt
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Boundless's Hardcover app (a public, native client: PKCE S256, no secret), app 327 on the owner's Hardcover account. */
public const val HARDCOVER_CLIENT_ID: String = "da547085-a74c-4beb-9a6c-160cb8fab48f"

/** Where Hardcover sends the reader back. */
public const val HARDCOVER_REDIRECT: String = "boundless://auth/hardcover"

/** The issuer a redirect names (`iss`), which the sign in checks before it trusts the code. */
public const val HARDCOVER_ISSUER: String = "https://api.hardcover.app"

private const val AUTHORIZE = "https://hardcover.app/oauth2/authorize"
private const val TOKEN = "https://api.hardcover.app/oauth2/token"
private const val GRAPHQL = "https://api.hardcover.app/v1/graphql"
private const val SCOPES = "read:me read:library write:library read:catalog:search offline_access"
private const val NAME = "Hardcover"
private const val DEFAULT_LIFETIME_SECONDS = 604_800L
private const val REFRESH_SKEW_SECONDS = 3600L
private const val RATE_LIMIT_RETRIES = 2
private const val MAX_INLINE_WAIT_SECONDS = 30
private const val TOO_MANY = 429
private const val PER_PAGE = 20
private const val HALF_STARS_PER_STAR = 2.0

private const val ME = "query { me { id username } }"
private const val SEARCH =
    "query Search(\$query: String!) { search(query: \$query, query_type: \"Book\", per_page: $PER_PAGE, page: 1) { error results } }"
private const val FIND =
    "query Find(\$user: Int!, \$book: Int!) { user_books(where: {user_id: {_eq: \$user}, book_id: {_eq: \$book}}, limit: 1) { id status_id rating } }"
private const val CREATE =
    "mutation Create(\$book: Int!, \$status: Int!) { insert_user_book(object: {book_id: \$book, status_id: \$status}) { id error } }"
private const val UPDATE =
    "mutation Update(\$id: Int!, \$object: UserBookUpdateInput!) { update_user_book(id: \$id, object: \$object) { id error } }"
private const val DELETE = "mutation Delete(\$id: Int!) { delete_user_book(id: \$id) { id } }"

private const val LIST_PAGE = 100
private const val LIST =
    "query List(\$user: Int!, \$limit: Int!, \$offset: Int!) { user_books(where: {user_id: {_eq: \$user}}, limit: \$limit, offset: \$offset, order_by: {id: asc}) { id status_id rating book { id title image { url } } } }"

/**
 * Hardcover: OAuth2 code with PKCE S256 as a public client on the device, and a GraphQL API keyed by the book id (the entry id is the
 * library row's own). A book holds pages of an edition, not chapters, so only the status and the rating are kept: the entry always
 * reads as progress 0 and a status or rating that is already there is not written again (a write is one of 60 requests a minute).
 * Refresh tokens rotate and a spent one is dead, so the newest is always kept. Ratings are half stars, 1 to 10.
 */
internal class HardcoverTracker(
    private val transport: HttpTransport,
    private val userAgent: String,
    private val random: SecureRandomBytes,
    private val clock: Clock = Clock.System,
    private val retryDelay: Duration = 5.seconds,
    private val clientId: String = HARDCOVER_CLIENT_ID,
) : TrackerAdapter {
    override val id: TrackerId = TrackerId.Hardcover
    override val signIn: TrackerSignInMethod = TrackerSignInMethod.RedirectOnDevice
    override val refreshes: Boolean = true

    // What was last seen of each entry, so an edit that changes nothing sends nothing.
    private val lastStatus = HashMap<String, String>()
    private val lastRating = HashMap<String, Int>()

    override fun authorize(): TrackerAuthChallenge {
        val verifier = Pkce.verifier(random)
        val state = Pkce.state(random)
        val query =
            listOf(
                "response_type=code",
                "client_id=${encode(clientId)}",
                "redirect_uri=${encode(HARDCOVER_REDIRECT)}",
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
                    "client_id" to clientId,
                    "redirect_uri" to HARDCOVER_REDIRECT,
                    "code" to code,
                    "code_verifier" to (verifier ?: return Outcome.Failure(AppError.InvalidInput("$NAME needs the code verifier."))),
                ),
                previousRefresh = null,
            ).orReturn { return it }
        val who = graphql(tokens.accessToken, ME, JsonObject(emptyMap())).orReturn { return it }
        val me = who.list("me")?.firstOrNull().obj ?: who.child("me") ?: return parseFailure(NAME, "the profile had no user")
        val userId = me.idText("id") ?: return parseFailure(NAME, "the profile had no user id")
        val name = me.str("username")?.takeIf { it.isNotBlank() } ?: userId
        return Outcome.Success(TrackerSignIn(tokens, TrackerIdentity(userId, name)))
    }

    // The refresh token is spent by this call: the answer holds its replacement, which the caller must keep.
    override suspend fun refresh(refreshToken: String): Outcome<TrackerTokens> =
        tokenRequest(
            mapOf("grant_type" to "refresh_token", "client_id" to clientId, "refresh_token" to refreshToken),
            previousRefresh = refreshToken,
        )

    // An access token lasts a week; refresh an hour early. A date that cannot be read counts as expired.
    override fun isExpired(
        expiresAt: String,
        now: Instant,
    ): Boolean = endsWithin(expiresAt, now, REFRESH_SKEW_SECONDS)

    override suspend fun search(
        token: String,
        query: String,
    ): Outcome<List<TrackSearchResult>> {
        val data = graphql(token, SEARCH, buildJsonObject { put("query", query) }).orReturn { return it }
        val found = data.child("search") ?: return parseFailure(NAME, "the search had no answer")
        found.str("error")?.takeIf { it.isNotBlank() }?.let { return parseFailure(NAME, it) }
        // The results are Typesense's own answer: hits, each with the book as `document`.
        val hits = found.child("results")?.list("hits") ?: return Outcome.Success(emptyList())
        return Outcome.Success(hits.mapNotNull { it.obj?.child("document") }.mapNotNull(::searchResult))
    }

    override suspend fun findEntry(
        token: String,
        trackerUserId: String,
        remoteId: String,
    ): Outcome<TrackLibraryEntry?> {
        val user = trackerUserId.toIntOrNull() ?: return Outcome.Failure(AppError.InvalidInput("$NAME has no user id for this account."))
        val book = remoteId.toIntOrNull() ?: return Outcome.Failure(AppError.InvalidInput("$NAME needs a number for the book."))
        val data =
            graphql(
                token,
                FIND,
                buildJsonObject {
                    put("user", user)
                    put("book", book)
                },
            ).orReturn { return it }
        val row = data.list("user_books")?.firstOrNull().obj
        if (row == null) {
            lastStatus.remove(remoteId)
            return Outcome.Success(null)
        }
        val entryId = row.idText("id") ?: return parseFailure(NAME, "the entry had no id")
        val status = row.int("status_id")?.toString() ?: PLAN_TO_READ
        val score = row.num("rating")?.let { (it * HALF_STARS_PER_STAR).roundToInt() }?.takeIf { it > 0 }
        lastStatus[entryId] = status
        if (score != null) lastRating[entryId] = score else lastRating.remove(entryId)
        return Outcome.Success(
            TrackLibraryEntry(libraryEntryId = entryId, progress = 0, status = status, score = score, completedAt = null),
        )
    }

    override val hasLibraryList: Boolean = true

    override suspend fun listLibrary(
        token: String,
        trackerUserId: String,
        cursor: String?,
    ): Outcome<RemoteLibraryPage> {
        val user = trackerUserId.toIntOrNull() ?: return Outcome.Failure(AppError.InvalidInput("$NAME has no user id for this account."))
        val offset = cursor?.toIntOrNull() ?: 0
        val data =
            graphql(
                token,
                LIST,
                buildJsonObject {
                    put("user", user)
                    put("limit", LIST_PAGE)
                    put("offset", offset)
                },
            ).orReturn { return it }
        val rows = data.list("user_books").orEmpty().mapNotNull { it.obj }
        val items =
            rows.mapNotNull { row ->
                val book = row.child("book") ?: return@mapNotNull null
                RemoteLibraryItem(
                    tracker = id,
                    remoteId = book.idText("id") ?: return@mapNotNull null,
                    entryId = row.idText("id"),
                    title = book.str("title")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null,
                    coverUrl = book.child("image")?.str("url"),
                    status = row.int("status_id")?.toString()?.let(::parseStatus),
                    score = row.num("rating")?.let { (it * HALF_STARS_PER_STAR).roundToInt() }?.takeIf { it > 0 },
                )
            }
        return Outcome.Success(RemoteLibraryPage(items, if (rows.size >= LIST_PAGE) (offset + LIST_PAGE).toString() else null))
    }

    override suspend fun createEntry(
        token: String,
        remoteId: String,
        progress: Int,
        status: LocalTrackStatus,
    ): Outcome<String> {
        val book = remoteId.toIntOrNull() ?: return Outcome.Failure(AppError.InvalidInput("$NAME needs a number for the book."))
        val data =
            graphql(
                token,
                CREATE,
                buildJsonObject {
                    put("book", book)
                    put("status", wire(status).toInt())
                },
            ).orReturn { return it }
        val made = data.child("insert_user_book") ?: return parseFailure(NAME, "the book was not added")
        made.str("error")?.takeIf { it.isNotBlank() }?.let { return parseFailure(NAME, it) }
        val entryId = made.idText("id") ?: return parseFailure(NAME, "the new entry had no id")
        lastStatus[entryId] = wire(status)
        return Outcome.Success(entryId)
    }

    override suspend fun updateEntry(
        token: String,
        entryId: String,
        progress: Int,
        status: LocalTrackStatus,
        options: UpdateLibraryEntryOptions,
    ): Outcome<Unit> {
        val id = entryId.toIntOrNull() ?: return Outcome.Failure(AppError.InvalidInput("$NAME needs a number for the entry."))
        val wire = wire(status)
        val statusChanged = lastStatus[entryId] != wire
        val score = options.score
        val ratingChanged = score != null && (if (score <= 0) lastRating.containsKey(entryId) else lastRating[entryId] != score)
        if (!statusChanged && !ratingChanged) return Outcome.Success(Unit)
        val changes =
            buildJsonObject {
                if (statusChanged) put("status_id", wire.toInt())
                if (ratingChanged) {
                    if (score <= 0) put("rating", JsonNull) else put("rating", score / HALF_STARS_PER_STAR)
                }
            }
        val data =
            graphql(
                token,
                UPDATE,
                buildJsonObject {
                    put("id", id)
                    put("object", changes)
                },
            ).orReturn { return it }
        data
            .child("update_user_book")
            ?.str("error")
            ?.takeIf { it.isNotBlank() }
            ?.let { return parseFailure(NAME, it) }
        if (statusChanged) lastStatus[entryId] = wire
        if (ratingChanged) {
            if (score <= 0) {
                lastRating.remove(entryId)
            } else {
                lastRating[entryId] = score
            }
        }
        return Outcome.Success(Unit)
    }

    override suspend fun deleteEntry(
        token: String,
        entryId: String,
    ): Outcome<Unit> {
        val id = entryId.toIntOrNull() ?: return Outcome.Failure(AppError.InvalidInput("$NAME needs a number for the entry."))
        graphql(token, DELETE, buildJsonObject { put("id", id) }).orReturn { return it }
        lastStatus.remove(entryId)
        lastRating.remove(entryId)
        return Outcome.Success(Unit)
    }

    // Hardcover's status ids: 1 want to read, 2 reading, 3 read, 4 paused, 5 did not finish. Ignored (6) is not a reading state.
    override fun parseStatus(wire: String): LocalTrackStatus? =
        when (wire) {
            "1" -> LocalTrackStatus.PlanToRead
            "2" -> LocalTrackStatus.Reading
            "3" -> LocalTrackStatus.Completed
            "4" -> LocalTrackStatus.OnHold
            "5" -> LocalTrackStatus.Dropped
            else -> null
        }

    // A re-read is Reading again: Hardcover starts a new read when a book that is Read is set to Reading.
    private fun wire(status: LocalTrackStatus): String =
        when (status) {
            LocalTrackStatus.PlanToRead -> PLAN_TO_READ
            LocalTrackStatus.Reading, LocalTrackStatus.Repeating -> "2"
            LocalTrackStatus.Completed -> "3"
            LocalTrackStatus.OnHold -> "4"
            LocalTrackStatus.Dropped -> "5"
        }

    private fun searchResult(book: JsonObject): TrackSearchResult? {
        val id = book.idText("id") ?: return null
        val title = book.str("title")?.takeIf { it.isNotBlank() } ?: return null
        val author = book.list("author_names")?.firstOrNull()?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }
        return TrackSearchResult(
            tracker = this.id,
            remoteId = id,
            title = if (author.isNullOrBlank()) title else "$title by $author",
            coverUrl = book.child("image")?.str("url"),
            meanScore = book.num("rating")?.takeIf { it > 0 }?.times(HALF_STARS_PER_STAR),
            year = book.int("release_year")?.takeIf { it > 0 },
        )
    }

    private suspend fun tokenRequest(
        fields: Map<String, String>,
        previousRefresh: String?,
    ): Outcome<TrackerTokens> {
        if (clientId.isBlank()) return Outcome.Failure(AppError.InvalidInput("$NAME is not set up in this build yet."))
        val answer = post(TOKEN, mapOf("Content-Type" to "application/x-www-form-urlencoded"), formBody(fields)).orReturn { return it }
        val json = answer.json.obj
        val access = json?.str("access_token")?.takeIf { it.isNotEmpty() } ?: return parseFailure(NAME, "sign in returned no access token")
        val lifetime = json.long("expires_in") ?: DEFAULT_LIFETIME_SECONDS
        // A refresh answers with the next refresh token; the old one is spent, so it is only kept if the answer has none.
        val refresh = json.str("refresh_token")?.takeIf { it.isNotEmpty() } ?: previousRefresh
        return Outcome.Success(TrackerTokens(access, refresh, expiryText(clock.now(), lifetime)))
    }

    private suspend fun graphql(
        token: String,
        query: String,
        variables: JsonObject,
    ): Outcome<JsonObject> {
        val body =
            buildJsonObject {
                put("query", query)
                put("variables", variables)
            }
        val headers = mapOf("Content-Type" to "application/json", "Authorization" to bearer(token))
        val answer = post(GRAPHQL, headers, body.toString(), repeatable = onlyReads(query)).orReturn { return it }
        val json = answer.json.obj
        val errors = json?.list("errors")
        if (errors != null && errors.isNotEmpty()) {
            val first = errors.firstOrNull()
            val message = first.obj?.str("message") ?: (first as? kotlinx.serialization.json.JsonPrimitive)?.content
            return refused(NAME, answer.status, message)
        }
        return json?.child("data")?.let { Outcome.Success(it) } ?: parseFailure(NAME, "the answer had no data")
    }

    // One POST. A 429 waits out its Retry-After (or a fixed delay) twice before it is given up.
    private suspend fun post(
        url: String,
        extraHeaders: Map<String, String>,
        body: String,
        repeatable: Boolean = false,
    ): Outcome<Answer> {
        val headers = mapOf("Accept" to "application/json", "User-Agent" to userAgent) + extraHeaders
        var attempt = 0
        while (true) {
            val answer = transport.answer(TransportRequest("POST", url, headers, body, repeatable = repeatable)).orReturn { return it }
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
            return Outcome.Success(answer)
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
        return if (answer.status == TOO_MANY) "too many requests, try again soon" else null
    }

    private companion object {
        const val PLAN_TO_READ = "1"
    }
}
