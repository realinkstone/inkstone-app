package moe.boundless.data.tracking

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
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

/** Boundless's Bangumi client, a public value of the registration. */
public const val BANGUMI_CLIENT_ID: String = "bgm70586a9b48df37994"

private const val AUTHORIZE =
    "https://bgm.tv/oauth/authorize?client_id=$BANGUMI_CLIENT_ID&redirect_uri=boundless%3A%2F%2Fauth%2Fbangumi&response_type=code"
private const val API = "https://api.bgm.tv"
private const val NAME = "Bangumi"

/**
 * Bangumi (bgm.tv): a server mediated code exchange and a REST v0 API whose one quirk is an `Authorization` header with no
 * "Bearer " prefix. It has no delete: removing an entry resets it to the wish list. The subject id doubles as the entry id.
 */
internal class BangumiTracker(
    private val transport: HttpTransport,
    private val userAgent: String,
    private val random: SecureRandomBytes,
) : TrackerAdapter {
    override val id: TrackerId = TrackerId.Bangumi
    override val signIn: TrackerSignInMethod = TrackerSignInMethod.RedirectViaServer

    override fun authorize(): TrackerAuthChallenge {
        val state = Pkce.state(random)
        return TrackerAuthChallenge("$AUTHORIZE&state=${encode(state)}", state = state)
    }

    override suspend fun search(
        token: String,
        query: String,
    ): Outcome<List<TrackSearchResult>> {
        // Type 1 is Bangumi's book bucket, which holds comics and novels both; each result says which in `platform`. The v0 search is a
        // POST: a GET on the same path is a 404.
        val body =
            buildJsonObject {
                put("keyword", query)
                put(
                    "filter",
                    buildJsonObject { put("type", buildJsonArray { add(JsonPrimitive(BOOK_TYPE)) }) },
                )
            }
        val data = call("POST", "/v0/search/subjects?limit=$PER_PAGE", token, body, reads = true).orReturn { return it }.obj
        val list = data?.list("data") ?: return Outcome.Success(emptyList())
        return Outcome.Success(
            list.mapNotNull { it.obj }.mapNotNull { s ->
                val images = s.child("images")
                TrackSearchResult(
                    tracker = id,
                    remoteId = s.idText("id") ?: return@mapNotNull null,
                    title = s.str("name_cn")?.takeIf { it.isNotEmpty() } ?: s.str("name") ?: return@mapNotNull null,
                    coverUrl = images?.str("large") ?: images?.str("common") ?: images?.str("medium"),
                    totalChapters = s.int("eps"),
                    meanScore = s.child("rating")?.num("score"),
                    format = TrackFormats.label(s.str("platform")),
                )
            },
        )
    }

    override suspend fun findEntry(
        token: String,
        trackerUserId: String,
        remoteId: String,
    ): Outcome<TrackLibraryEntry?> {
        val data = call("GET", "/v0/users/-/collections/$remoteId", token).orReturn { return it }.obj ?: return Outcome.Success(null)
        val rate = data.int("rate")
        return Outcome.Success(
            TrackLibraryEntry(
                libraryEntryId = remoteId,
                progress = data.int("ep_status") ?: 0,
                status = data.int("type")?.toString() ?: return parseFailure(NAME, "the collection had no type"),
                score = rate?.takeIf { it != 0 },
                completedAt = null,
            ),
        )
    }

    override val hasLibraryList: Boolean = true

    override suspend fun listLibrary(
        token: String,
        trackerUserId: String,
        cursor: String?,
    ): Outcome<RemoteLibraryPage> {
        val parts = cursor?.split(CURSOR_SEPARATOR, limit = 2)
        val offset = parts?.getOrNull(1)?.toIntOrNull() ?: 0
        val username =
            parts?.firstOrNull()?.takeIf { it.isNotEmpty() }
                ?: call("GET", "/v0/me", token).orReturn { return it }.obj?.str("username")
                ?: return parseFailure(NAME, "the account had no username")
        val root =
            call("GET", "/v0/users/${encode(username)}/collections?subject_type=$BOOK_TYPE&limit=$LIST_PAGE&offset=$offset", token)
                .orReturn { return it }
                .obj ?: return parseFailure(NAME, "the list had no data")
        val items =
            root.list("data").orEmpty().mapNotNull { it.obj }.mapNotNull { row ->
                val subject = row.child("subject") ?: return@mapNotNull null
                val native = subject.str("name")
                val chinese = subject.str("name_cn")?.takeIf { it.isNotEmpty() }
                val title = chinese ?: native ?: return@mapNotNull null
                val images = subject.child("images")
                RemoteLibraryItem(
                    tracker = id,
                    remoteId = subject.idText("id") ?: row.idText("subject_id") ?: return@mapNotNull null,
                    entryId = subject.idText("id") ?: row.idText("subject_id"),
                    title = title,
                    altTitles = listOfNotNull(native).filter { it.isNotBlank() && it != title },
                    coverUrl = images?.str("large") ?: images?.str("common") ?: images?.str("medium"),
                    status = row.int("type")?.toString()?.let(::parseStatus),
                    progress = row.int("ep_status") ?: 0,
                    totalChapters = subject.int("eps")?.takeIf { it > 0 },
                    score = row.int("rate")?.takeIf { it != 0 },
                    format = TrackFormats.label(subject.str("platform")),
                )
            }
        val total = root.int("total") ?: 0
        val next = offset + LIST_PAGE
        return Outcome.Success(RemoteLibraryPage(items, if (next < total) "$username$CURSOR_SEPARATOR$next" else null))
    }

    override suspend fun createEntry(
        token: String,
        remoteId: String,
        progress: Int,
        status: LocalTrackStatus,
    ): Outcome<String> {
        upsert(token, remoteId, status, progress, null).orReturn { return it }
        return Outcome.Success(remoteId)
    }

    override suspend fun updateEntry(
        token: String,
        entryId: String,
        progress: Int,
        status: LocalTrackStatus,
        options: UpdateLibraryEntryOptions,
    ): Outcome<Unit> = upsert(token, entryId, status, progress, options.score)

    // No true delete exists: a reset to the wish list is the nearest.
    override suspend fun deleteEntry(
        token: String,
        entryId: String,
    ): Outcome<Unit> = upsert(token, entryId, LocalTrackStatus.PlanToRead, 0, null)

    override fun parseStatus(wire: String): LocalTrackStatus? =
        when (wire.toIntOrNull()) {
            1 -> LocalTrackStatus.PlanToRead
            2 -> LocalTrackStatus.Completed
            3 -> LocalTrackStatus.Reading
            4 -> LocalTrackStatus.OnHold
            5 -> LocalTrackStatus.Dropped
            else -> null
        }

    private fun type(status: LocalTrackStatus): Int? =
        when (status) {
            LocalTrackStatus.PlanToRead -> 1
            LocalTrackStatus.Completed -> 2
            LocalTrackStatus.Reading -> 3
            LocalTrackStatus.OnHold -> 4
            LocalTrackStatus.Dropped -> 5
            LocalTrackStatus.Repeating -> null
        }

    private suspend fun upsert(
        token: String,
        subjectId: String,
        status: LocalTrackStatus,
        progress: Int,
        score: Int?,
    ): Outcome<Unit> {
        val type = type(status) ?: return Outcome.Failure(AppError.InvalidInput("$NAME has no Rereading status."))
        val body =
            buildJsonObject {
                put("type", type)
                put("ep_status", progress)
                score?.let { put("rate", it) }
            }
        call("PATCH", "/v0/users/-/collections/$subjectId", token, body).orReturn { return it }
        return Outcome.Success(Unit)
    }

    private suspend fun call(
        method: String,
        path: String,
        token: String,
        body: JsonObject? = null,
        reads: Boolean = false,
    ): Outcome<JsonElement?> {
        val headers =
            buildMap {
                put("User-Agent", userAgent)
                put("Accept", "application/json")
                // No "Bearer " prefix: the v0 API wants the bare token.
                put("Authorization", token)
                if (body != null) put("Content-Type", "application/json")
            }
        val request = TransportRequest(method, "$API$path", headers, body?.toString(), repeatable = reads)
        val answer = transport.answer(request).orReturn { return it }
        if (answer.status == NOT_FOUND) return Outcome.Success(null)
        if (!answer.ok) return refused(NAME, answer.status, "HTTP ${answer.status}")
        return Outcome.Success(answer.json ?: JsonNull)
    }

    private companion object {
        const val NOT_FOUND = 404
        const val BOOK_TYPE = 1
        const val PER_PAGE = 20
        const val LIST_PAGE = 50
        const val CURSOR_SEPARATOR = "|"
    }
}
