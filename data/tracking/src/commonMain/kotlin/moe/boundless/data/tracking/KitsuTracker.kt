package moe.boundless.data.tracking

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.tracking.LocalTrackStatus
import moe.boundless.core.model.tracking.RemoteLibraryItem
import moe.boundless.core.model.tracking.RemoteLibraryPage
import moe.boundless.core.model.tracking.TrackFormats
import moe.boundless.core.model.tracking.TrackLibraryEntry
import moe.boundless.core.model.tracking.TrackSearchResult
import moe.boundless.core.model.tracking.TrackerId
import moe.boundless.core.model.tracking.UpdateLibraryEntryOptions
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.network.TransportRequest
import kotlin.time.Instant

// Boundless's Kitsu client. Both values are public in the registration: a password grant sends no redirect.
private const val CLIENT_ID = "dd031b32d2f56c990b1425efe6c42ad847e7fe3ab46bf1299f05ecd856bdb7dd"
private const val CLIENT_SECRET = "54d7307928f63414defd96399fc31ba847961ceaecef3a5fd93144e960c0e151"
private const val TOKEN = "https://kitsu.app/api/oauth/token"
private const val GRAPHQL = "https://kitsu.app/api/graphql"
private const val NAME = "Kitsu"
private const val HOUR = 3600L

private const val ME = "query { currentAccount { id profile { name } } }"
private const val SEARCH =
    "query Search(\$title: String!) { searchMangaByTitle(title: \$title, first: 20) { nodes { id subtype titles { canonical } posterImage { original { url } } chapterCount } } }"
private const val FIND = "query (\$id: ID!) { findMangaById(id: \$id) { myLibraryEntry { id progress status rating finishedAt } } }"
private const val CREATE =
    "mutation Create(\$mediaId: ID!, \$status: LibraryEntryStatus!, \$progress: Int!) { libraryEntry: createManga: createLibraryEntry(input: { manga: { id: \$mediaId }, status: \$status, progress: \$progress, private: false }) { libraryEntry { id } errors { messages } } }"

// A variable that is not sent leaves its field as it is: the rating and the finish date go only when the update sets them (a null
// rating is how Kitsu clears one), and the entry's privacy is never sent, where `private: false` made a private entry public.
private const val UPDATE =
    "mutation Update(\$id: ID!, \$status: LibraryEntryStatus!, \$progress: Int!, \$rating: Float, \$finishedAt: ISO8601DateTime) { updateLibraryEntry(input: { id: \$id, status: \$status, progress: \$progress, rating: \$rating, finishedAt: \$finishedAt }) { libraryEntry { id } errors { messages } } }"
private const val DELETE = "mutation Delete(\$id: ID!) { deleteLibraryEntry(input: { id: \$id }) { details { id } } }"

private const val LIST =
    "query List(\$after: String) { currentAccount { profile { library { all(mediaType: MANGA, first: 40, after: \$after) { nodes { id status progress rating media { id titles { canonical } posterImage { original { url } } ... on Manga { chapterCount subtype } } } pageInfo { hasNextPage endCursor } } } } } }"

/**
 * Kitsu: a password grant (no browser) and a GraphQL API. The score is on Kitsu's own 2 to 20 scale. Rereading does not exist, so
 * the adapter refuses it before any request.
 */
internal class KitsuTracker(
    private val transport: HttpTransport,
    private val userAgent: String,
    private val clock: kotlin.time.Clock = kotlin.time.Clock.System,
) : TrackerAdapter {
    override val id: TrackerId = TrackerId.Kitsu
    override val signIn: TrackerSignInMethod = TrackerSignInMethod.Credentials
    override val refreshes: Boolean = true

    override suspend fun login(
        identifier: String,
        password: String,
    ): Outcome<TrackerSignIn> {
        val tokens =
            tokenRequest(
                mapOf(
                    "grant_type" to "password",
                    "username" to identifier,
                    "password" to password,
                    "client_id" to CLIENT_ID,
                    "client_secret" to CLIENT_SECRET,
                ),
            ).orReturn { return it }
        val data = graphql(tokens.accessToken, ME, JsonObject(emptyMap())).orReturn { return it }
        val account = data.child("currentAccount") ?: return parseFailure(NAME, "the account was missing")
        val userId = account.idText("id") ?: return parseFailure(NAME, "the account had no id")
        return Outcome.Success(TrackerSignIn(tokens, TrackerIdentity(userId, account.child("profile")?.str("name").orEmpty())))
    }

    override suspend fun refresh(refreshToken: String): Outcome<TrackerTokens> =
        tokenRequest(
            mapOf(
                "grant_type" to "refresh_token",
                "refresh_token" to refreshToken,
                "client_id" to CLIENT_ID,
                "client_secret" to CLIENT_SECRET,
            ),
        )

    override fun isExpired(
        expiresAt: String,
        now: Instant,
    ): Boolean = endsWithin(expiresAt, now, HOUR)

    override suspend fun search(
        token: String,
        query: String,
    ): Outcome<List<TrackSearchResult>> {
        val data = graphql(token, SEARCH, buildJsonObject { put("title", query) }).orReturn { return it }
        val nodes = data.child("searchMangaByTitle")?.list("nodes") ?: return parseFailure(NAME, "the search had no results list")
        return Outcome.Success(
            nodes.mapNotNull { it.obj }.mapNotNull { n ->
                TrackSearchResult(
                    tracker = id,
                    remoteId = n.idText("id") ?: return@mapNotNull null,
                    title = n.child("titles")?.str("canonical") ?: return@mapNotNull null,
                    coverUrl = n.child("posterImage")?.child("original")?.str("url"),
                    totalChapters = n.int("chapterCount"),
                    format = TrackFormats.label(n.str("subtype")),
                )
            },
        )
    }

    override suspend fun findEntry(
        token: String,
        trackerUserId: String,
        remoteId: String,
    ): Outcome<TrackLibraryEntry?> {
        val data = graphql(token, FIND, buildJsonObject { put("id", remoteId) }).orReturn { return it }
        val entry = data.child("findMangaById")?.child("myLibraryEntry") ?: return Outcome.Success(null)
        val finished = entry.str("finishedAt")
        return Outcome.Success(
            TrackLibraryEntry(
                libraryEntryId = entry.idText("id") ?: return parseFailure(NAME, "the entry had no id"),
                progress = entry.int("progress") ?: 0,
                status = entry.str("status") ?: return parseFailure(NAME, "the entry had no status"),
                score = entry.int("rating"),
                completedAt = finished?.takeIf { it.length >= DATE_LENGTH }?.substring(0, DATE_LENGTH),
            ),
        )
    }

    override val hasLibraryList: Boolean = true

    override suspend fun listLibrary(
        token: String,
        trackerUserId: String,
        cursor: String?,
    ): Outcome<RemoteLibraryPage> {
        val data =
            graphql(token, LIST, buildJsonObject { put("after", cursor?.let { JsonPrimitive(it) } ?: JsonNull) }).orReturn { return it }
        val all =
            data
                .child("currentAccount")
                ?.child("profile")
                ?.child("library")
                ?.child("all")
                ?: return parseFailure(NAME, "the list had no entries")
        val items =
            all.list("nodes").orEmpty().mapNotNull { it.obj }.mapNotNull { entry ->
                val media = entry.child("media") ?: return@mapNotNull null
                RemoteLibraryItem(
                    tracker = id,
                    remoteId = media.idText("id") ?: return@mapNotNull null,
                    entryId = entry.idText("id"),
                    title = media.child("titles")?.str("canonical") ?: return@mapNotNull null,
                    coverUrl = media.child("posterImage")?.child("original")?.str("url"),
                    status = entry.str("status")?.let(::parseStatus),
                    progress = entry.int("progress") ?: 0,
                    totalChapters = media.int("chapterCount")?.takeIf { it > 0 },
                    score = entry.int("rating"),
                    format = TrackFormats.label(media.str("subtype")),
                )
            }
        val page = all.child("pageInfo")
        val next = page?.str("endCursor")?.takeIf { page.flag("hasNextPage") == true }
        return Outcome.Success(RemoteLibraryPage(items, next))
    }

    override suspend fun createEntry(
        token: String,
        remoteId: String,
        progress: Int,
        status: LocalTrackStatus,
    ): Outcome<String> {
        val wire = wire(status) ?: return unsupported()
        val data =
            graphql(
                token,
                CREATE,
                buildJsonObject {
                    put("mediaId", remoteId)
                    put("status", wire)
                    put("progress", progress)
                },
            ).orReturn { return it }
        val result = data.child("libraryEntry") ?: return parseFailure(NAME, "the new entry was missing")
        mutationErrors(result)?.let { return it }
        return result.child("libraryEntry")?.idText("id")?.let { Outcome.Success(it) } ?: parseFailure(NAME, "the new entry had no id")
    }

    override suspend fun updateEntry(
        token: String,
        entryId: String,
        progress: Int,
        status: LocalTrackStatus,
        options: UpdateLibraryEntryOptions,
    ): Outcome<Unit> {
        val wire = wire(status) ?: return unsupported()
        val data =
            graphql(
                token,
                UPDATE,
                buildJsonObject {
                    put("id", entryId)
                    put("status", wire)
                    put("progress", progress)
                    // 0 is not a legal Kitsu rating: a score of 0 clears the rating with a null, and no score leaves it alone.
                    options.score?.let { score -> if (score > 0) put("rating", score) else put("rating", JsonNull) }
                    options.completedAt?.let { put("finishedAt", "${it}T00:00:00.000Z") }
                },
            ).orReturn { return it }
        data.child("updateLibraryEntry")?.let { mutationErrors(it)?.let { failure -> return failure } }
        return Outcome.Success(Unit)
    }

    override suspend fun deleteEntry(
        token: String,
        entryId: String,
    ): Outcome<Unit> {
        graphql(token, DELETE, buildJsonObject { put("id", entryId) }).orReturn { return it }
        return Outcome.Success(Unit)
    }

    override fun parseStatus(wire: String): LocalTrackStatus? =
        when (wire) {
            "CURRENT" -> LocalTrackStatus.Reading
            "COMPLETED" -> LocalTrackStatus.Completed
            "PLANNED" -> LocalTrackStatus.PlanToRead
            "DROPPED" -> LocalTrackStatus.Dropped
            "ON_HOLD" -> LocalTrackStatus.OnHold
            else -> null
        }

    private fun wire(status: LocalTrackStatus): String? =
        when (status) {
            LocalTrackStatus.Reading -> "CURRENT"
            LocalTrackStatus.Completed -> "COMPLETED"
            LocalTrackStatus.PlanToRead -> "PLANNED"
            LocalTrackStatus.Dropped -> "DROPPED"
            LocalTrackStatus.OnHold -> "ON_HOLD"
            LocalTrackStatus.Repeating -> null
        }

    private fun <T> unsupported(): Outcome<T> = Outcome.Failure(AppError.InvalidInput("$NAME has no Rereading status."))

    private fun mutationErrors(result: JsonObject): Outcome.Failure? {
        val errors = result.list("errors")?.takeIf { it.isNotEmpty() } ?: return null
        val messages =
            errors.mapNotNull { it.obj }.joinToString("; ") { e ->
                e.list("messages")?.joinToString(", ") { m -> m.toString().trim('"') }
                    ?: "unknown error"
            }
        return Outcome.Failure(AppError.Http(MUTATION_STATUS, "$NAME: mutation failed: $messages"))
    }

    private suspend fun tokenRequest(fields: Map<String, String>): Outcome<TrackerTokens> {
        val headers =
            mapOf("User-Agent" to userAgent, "Accept" to "application/json", "Content-Type" to "application/x-www-form-urlencoded")
        val answer = transport.answer(TransportRequest("POST", TOKEN, headers, formBody(fields))).orReturn { return it }
        val json = answer.json.obj
        if (!answer.ok) return refused(NAME, answer.status, json?.str("error_description") ?: json?.str("error"))
        val access = json?.str("access_token") ?: return parseFailure(NAME, "sign in returned no access token")
        val created = json.long("created_at") ?: return parseFailure(NAME, "sign in returned no creation time")
        val lifetime = json.long("expires_in") ?: return parseFailure(NAME, "sign in returned no lifetime")
        return Outcome.Success(TrackerTokens(access, json.str("refresh_token"), Instant.fromEpochSeconds(created + lifetime).toString()))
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
        val headers =
            mapOf(
                "User-Agent" to userAgent,
                "Accept" to "application/json",
                "Content-Type" to "application/json",
                "Authorization" to bearer(token),
            )
        val request = TransportRequest("POST", GRAPHQL, headers, body.toString(), repeatable = onlyReads(query))
        val answer = transport.answer(request).orReturn { return it }
        val json = answer.json.obj
        val errors = json?.list("errors")
        if (!answer.ok ||
            (errors != null && errors.isNotEmpty())
        ) {
            return refused(NAME, answer.status, errors?.firstOrNull().obj?.str("message"))
        }
        return json?.child("data")?.let { Outcome.Success(it) } ?: parseFailure(NAME, "the answer had no data")
    }

    private companion object {
        const val DATE_LENGTH = 10
        const val MUTATION_STATUS = 422
    }
}
