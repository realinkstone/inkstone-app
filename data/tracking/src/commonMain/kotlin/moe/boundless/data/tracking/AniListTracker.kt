package moe.boundless.data.tracking

import kotlinx.serialization.json.JsonArray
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
import moe.boundless.core.security.SecureRandomBytes

/** Boundless's AniList client. A public value of the registration; the Boundless Server holds the secret and exchanges the code. */
public const val ANILIST_CLIENT_ID: String = "49597"

private const val ANILIST_AUTHORIZE =
    "https://anilist.co/api/v2/oauth/authorize?client_id=$ANILIST_CLIENT_ID&redirect_uri=boundless%3A%2F%2Fauth%2Fanilist&response_type=code"
private const val GRAPHQL = "https://graphql.anilist.co"
private const val NAME = "AniList"

// AniList allows 30 requests a minute while it is degraded (90 otherwise), counted over any minute: the burst and a minute of the
// steady rate together must stay under that. Eight and one every two seconds made 38 in the first minute of a long score refresh,
// which AniList answered with Too Many Requests; five and one every two and a half seconds make 29.
internal const val ANILIST_BURST = 5
internal const val ANILIST_REFILL_MS = 2_500L
private const val MAX_FIELDS = 3
private const val MAX_ERROR_TEXT = 240

private const val SEARCH =
    "query Search(\$query: String) { Page(perPage: 20) { media(search: \$query, type: MANGA) { id format title { userPreferred } coverImage { large } chapters } } }"
private const val FIND =
    "query (\$id: Int!, \$manga_id: Int!) { Page { mediaList(userId: \$id, type: MANGA, mediaId: \$manga_id) { id status progress scoreRaw: score(format: POINT_100) completedAt { year month day } } } }"
private const val ADD =
    "mutation AddManga(\$mangaId: Int, \$progress: Int, \$status: MediaListStatus) { SaveMediaListEntry(mediaId: \$mangaId, progress: \$progress, status: \$status) { id } }"

// A variable that is not sent leaves its field as it is, which is what an update that does not touch it must do: an explicit null for
// the score is refused ("The score raw must be an integer"), one for the date erases it, and `private: false` made a private entry
// public. So the score and the date go only when the update sets them, and the entry's privacy is never sent.
private const val UPDATE =
    "mutation UpdateManga(\$listId: Int, \$progress: Int, \$status: MediaListStatus, \$score: Int, \$completedAt: FuzzyDateInput) { SaveMediaListEntry(id: \$listId, progress: \$progress, status: \$status, scoreRaw: \$score, completedAt: \$completedAt) { id } }"
private const val DELETE = "mutation DeleteManga(\$listId: Int) { DeleteMediaListEntry(id: \$listId) { deleted } }"

private const val LIST =
    "query (\$id: Int!, \$chunk: Int!) { MediaListCollection(userId: \$id, type: MANGA, chunk: \$chunk, perChunk: 100) { hasNextChunk lists { entries { id status progress scoreRaw: score(format: POINT_100) media { id format chapters coverImage { large } title { userPreferred english romaji native } synonyms } } } } }"

/**
 * AniList: GraphQL over HTTP with a bearer token. Scores use `scoreRaw`, the 0 to 100 alias that ignores the reader's own score
 * format, as Mihon does. The code exchange is the server's, so this adapter has no sign in of its own.
 */
internal class AniListTracker(
    private val transport: HttpTransport,
    private val userAgent: String,
    private val random: SecureRandomBytes,
    private val bucket: RequestBucket = RequestBucket(capacity = ANILIST_BURST, refillMs = ANILIST_REFILL_MS),
) : TrackerAdapter {
    override val id: TrackerId = TrackerId.AniList
    override val signIn: TrackerSignInMethod = TrackerSignInMethod.RedirectViaServer

    override fun authorize(): TrackerAuthChallenge {
        val state = Pkce.state(random)
        return TrackerAuthChallenge("$ANILIST_AUTHORIZE&state=${encode(state)}", state = state)
    }

    override suspend fun search(
        token: String,
        query: String,
    ): Outcome<List<TrackSearchResult>> {
        val data = graphql(token, SEARCH, buildJsonObject { put("query", query) }).orReturn { return it }
        val media = data.child("Page")?.list("media") ?: return parseFailure(NAME, "the search had no results list")
        return Outcome.Success(
            media.mapNotNull { it.obj }.mapNotNull { m ->
                val title = m.child("title")?.str("userPreferred") ?: return@mapNotNull null
                TrackSearchResult(
                    tracker = id,
                    remoteId = m.idText("id") ?: return@mapNotNull null,
                    title = title,
                    coverUrl = m.child("coverImage")?.str("large"),
                    totalChapters = m.int("chapters"),
                    format = TrackFormats.label(m.str("format")),
                )
            },
        )
    }

    override suspend fun findEntry(
        token: String,
        trackerUserId: String,
        remoteId: String,
    ): Outcome<TrackLibraryEntry?> {
        val userId = trackerUserId.toLongOrNull() ?: return Outcome.Failure(AppError.InvalidInput("$NAME has no user id for this account."))
        val mangaId = remoteId.toLongOrNull() ?: return Outcome.Failure(AppError.InvalidInput("$NAME needs a number for the title."))
        val data =
            graphql(
                token,
                FIND,
                buildJsonObject {
                    put("id", userId)
                    put("manga_id", mangaId)
                },
            ).orReturn { return it }
        val entry =
            data
                .child("Page")
                ?.list("mediaList")
                ?.firstOrNull()
                .obj ?: return Outcome.Success(null)
        return Outcome.Success(
            TrackLibraryEntry(
                libraryEntryId = entry.idText("id") ?: return parseFailure(NAME, "the entry had no id"),
                progress = entry.int("progress") ?: 0,
                status = entry.str("status") ?: return parseFailure(NAME, "the entry had no status"),
                score = entry.int("scoreRaw")?.takeIf { it > 0 },
                completedAt = fuzzyToDate(entry.child("completedAt")),
            ),
        )
    }

    override val hasLibraryList: Boolean = true

    override suspend fun listLibrary(
        token: String,
        trackerUserId: String,
        cursor: String?,
    ): Outcome<RemoteLibraryPage> {
        val userId = trackerUserId.toLongOrNull() ?: return Outcome.Failure(AppError.InvalidInput("$NAME has no user id for this account."))
        val chunk = cursor?.toIntOrNull() ?: 1
        val data =
            graphql(
                token,
                LIST,
                buildJsonObject {
                    put("id", userId)
                    put("chunk", chunk)
                },
            ).orReturn { return it }
        val collection = data.child("MediaListCollection") ?: return parseFailure(NAME, "the list had no collection")
        val items =
            collection
                .list("lists")
                .orEmpty()
                .mapNotNull { it.obj }
                .flatMap { group ->
                    group.list("entries").orEmpty().mapNotNull { it.obj }
                }.mapNotNull { entry ->
                    val media = entry.child("media") ?: return@mapNotNull null
                    val titles = media.child("title")
                    val title = titles?.str("userPreferred") ?: return@mapNotNull null
                    RemoteLibraryItem(
                        tracker = id,
                        remoteId = media.idText("id") ?: return@mapNotNull null,
                        entryId = entry.idText("id"),
                        title = title,
                        altTitles =
                            (
                                listOfNotNull(
                                    titles.str("english"),
                                    titles.str("romaji"),
                                    titles.str("native"),
                                ) + synonyms(media)
                            ).minus(title).distinct(),
                        coverUrl = media.child("coverImage")?.str("large"),
                        status = entry.str("status")?.let(::parseStatus),
                        progress = entry.int("progress") ?: 0,
                        totalChapters = media.int("chapters"),
                        score = entry.int("scoreRaw")?.takeIf { it > 0 },
                        format = TrackFormats.label(media.str("format")),
                    )
                }
        return Outcome.Success(RemoteLibraryPage(items, if (collection.flag("hasNextChunk") == true) (chunk + 1).toString() else null))
    }

    override suspend fun createEntry(
        token: String,
        remoteId: String,
        progress: Int,
        status: LocalTrackStatus,
    ): Outcome<String> {
        val mangaId = remoteId.toLongOrNull() ?: return Outcome.Failure(AppError.InvalidInput("$NAME needs a number for the title."))
        val data =
            graphql(
                token,
                ADD,
                buildJsonObject {
                    put("mangaId", mangaId)
                    put("progress", progress)
                    put("status", wire(status))
                },
            ).orReturn { return it }
        return data.child("SaveMediaListEntry")?.idText("id")?.let { Outcome.Success(it) } ?: parseFailure(NAME, "the new entry had no id")
    }

    override suspend fun updateEntry(
        token: String,
        entryId: String,
        progress: Int,
        status: LocalTrackStatus,
        options: UpdateLibraryEntryOptions,
    ): Outcome<Unit> {
        val listId = entryId.toLongOrNull() ?: return Outcome.Failure(AppError.InvalidInput("$NAME needs a number for the entry."))
        val completed =
            options.completedAt?.let {
                dateToFuzzy(it)
                    ?: return Outcome.Failure(AppError.InvalidInput("$NAME needs a date as yyyy-MM-dd."))
            }
        graphql(
            token,
            UPDATE,
            buildJsonObject {
                put("listId", listId)
                put("progress", progress)
                put("status", wire(status))
                options.score?.let { put("score", it) }
                completed?.let { put("completedAt", it) }
            },
        ).orReturn { return it }
        return Outcome.Success(Unit)
    }

    override suspend fun deleteEntry(
        token: String,
        entryId: String,
    ): Outcome<Unit> {
        val listId = entryId.toLongOrNull() ?: return Outcome.Failure(AppError.InvalidInput("$NAME needs a number for the entry."))
        graphql(token, DELETE, buildJsonObject { put("listId", listId) }).orReturn { return it }
        return Outcome.Success(Unit)
    }

    override fun parseStatus(wire: String): LocalTrackStatus? =
        when (wire) {
            "CURRENT" -> LocalTrackStatus.Reading
            "COMPLETED" -> LocalTrackStatus.Completed
            "PLANNING" -> LocalTrackStatus.PlanToRead
            "DROPPED" -> LocalTrackStatus.Dropped
            "PAUSED" -> LocalTrackStatus.OnHold
            "REPEATING" -> LocalTrackStatus.Repeating
            else -> null
        }

    private fun wire(status: LocalTrackStatus): String =
        when (status) {
            LocalTrackStatus.Reading -> "CURRENT"
            LocalTrackStatus.Completed -> "COMPLETED"
            LocalTrackStatus.PlanToRead -> "PLANNING"
            LocalTrackStatus.Dropped -> "DROPPED"
            LocalTrackStatus.OnHold -> "PAUSED"
            LocalTrackStatus.Repeating -> "REPEATING"
        }

    private suspend fun graphql(
        token: String?,
        query: String,
        variables: JsonObject,
    ): Outcome<JsonObject> {
        val body =
            buildJsonObject {
                put("query", query)
                put("variables", variables)
            }
        val headers =
            buildMap {
                put("User-Agent", userAgent)
                put("Accept", "application/json")
                put("Content-Type", "application/json")
                if (token != null) put("Authorization", bearer(token))
            }
        bucket.take()
        val request = TransportRequest("POST", GRAPHQL, headers, body.toString(), repeatable = onlyReads(query))
        val answer = transport.answer(request).orReturn { return it }
        val json = answer.json.obj
        val errors = json?.list("errors")
        if (!answer.ok || (errors != null && errors.isNotEmpty())) {
            return refused(NAME, answer.status, errorText(errors?.firstOrNull().obj), answer.retryAfterSeconds)
        }
        return json?.child("data")?.let { Outcome.Success(it) } ?: parseFailure(NAME, "the answer had no data")
    }

    // AniList's own words, and for a refused field which one it was: `validation` alone says nothing about what to fix.
    private fun errorText(error: JsonObject?): String? {
        val message = error?.str("message") ?: return null
        val fields = error.child("validation") ?: return message
        val named =
            fields.entries
                .take(MAX_FIELDS)
                .joinToString("; ") { (field, why) ->
                    val reason = (why as? JsonArray)?.firstOrNull()?.let { (it as? JsonPrimitive)?.content }
                    if (reason.isNullOrBlank()) field else "$field: $reason"
                }
        return if (named.isBlank()) message else "$message ($named)".take(MAX_ERROR_TEXT)
    }

    private fun synonyms(media: JsonObject): List<String> =
        media.list("synonyms").orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }

    private fun dateToFuzzy(date: String): JsonObject? {
        val parts = date.split('-')
        if (parts.size != 3) return null
        val (y, m, d) = parts.map { it.toIntOrNull() ?: return null }
        return buildJsonObject {
            put("year", y)
            put("month", m)
            put("day", d)
        }
    }

    private fun fuzzyToDate(fuzzy: JsonObject?): String? {
        val y = fuzzy?.int("year") ?: return null
        val m = fuzzy.int("month") ?: return null
        val d = fuzzy.int("day") ?: return null
        return "${y.toString().padStart(4, '0')}-${m.toString().padStart(2, '0')}-${d.toString().padStart(2, '0')}"
    }
}
