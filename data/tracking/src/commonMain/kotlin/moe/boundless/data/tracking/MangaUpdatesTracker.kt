package moe.boundless.data.tracking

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
import moe.boundless.core.model.tracking.TrackFormats
import moe.boundless.core.model.tracking.TrackLibraryEntry
import moe.boundless.core.model.tracking.TrackSearchResult
import moe.boundless.core.model.tracking.TrackerId
import moe.boundless.core.model.tracking.UpdateLibraryEntryOptions
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.network.TransportRequest
import kotlin.math.roundToInt

private const val API = "https://api.mangaupdates.com/v1"
private const val NAME = "MangaUpdates"

private const val LIST_PAGE = 100
private const val LAST_LIST = 4

/**
 * MangaUpdates: a username and password login that answers a session token, with no refresh and no expiry, so a dead token only
 * shows as a 401. The entry id is "listId:seriesId". Dropped is its Unfinished list, and Rereading does not exist.
 */
internal class MangaUpdatesTracker(
    private val transport: HttpTransport,
    private val userAgent: String,
) : TrackerAdapter {
    override val id: TrackerId = TrackerId.MangaUpdates
    override val signIn: TrackerSignInMethod = TrackerSignInMethod.Credentials

    override suspend fun login(
        identifier: String,
        password: String,
    ): Outcome<TrackerSignIn> {
        val body =
            buildJsonObject {
                put("username", identifier)
                put("password", password)
            }
        val data = call("PUT", "/account/login", null, body).orReturn { return it }.obj
        val context = data?.child("context") ?: return parseFailure(NAME, "the login had no account")
        val token = context.str("session_token") ?: return parseFailure(NAME, "the login had no session")
        val uid = context.idText("uid") ?: return parseFailure(NAME, "the login had no user id")
        return Outcome.Success(TrackerSignIn(TrackerTokens(token, null, null), TrackerIdentity(uid, context.str("username") ?: uid)))
    }

    override suspend fun search(
        token: String,
        query: String,
    ): Outcome<List<TrackSearchResult>> {
        val body =
            buildJsonObject {
                put("search", query)
                put("page", 1)
                put("perpage", PER_PAGE)
            }
        val data = call("POST", "/series/search", token, body, reads = true).orReturn { return it }.obj
        val results = data?.list("results") ?: return parseFailure(NAME, "the search had no results list")
        return Outcome.Success(
            results.mapNotNull { it.obj?.child("record") }.mapNotNull { r ->
                TrackSearchResult(
                    tracker = id,
                    remoteId = r.idText("series_id") ?: return@mapNotNull null,
                    title = r.str("title") ?: return@mapNotNull null,
                    coverUrl = r.child("image")?.child("url")?.str("original"),
                    meanScore = r.num("bayesian_rating"),
                    format = TrackFormats.label(r.str("type")),
                )
            },
        )
    }

    override suspend fun findEntry(
        token: String,
        trackerUserId: String,
        remoteId: String,
    ): Outcome<TrackLibraryEntry?> {
        val data = call("GET", "/lists/series/$remoteId", token).orReturn { return it }.obj ?: return Outcome.Success(null)
        val status = data.child("status") ?: return parseFailure(NAME, "the entry had no progress")
        val listId = data.idText("list_id") ?: return parseFailure(NAME, "the entry had no list")
        return Outcome.Success(
            TrackLibraryEntry(
                libraryEntryId = "$listId:$remoteId",
                progress = status.int("chapter") ?: 0,
                status = listId,
                score = null,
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
        val parts = cursor?.split(':')
        val listId = parts?.getOrNull(0)?.toIntOrNull() ?: 0
        val page = parts?.getOrNull(1)?.toIntOrNull() ?: 1
        val body =
            buildJsonObject {
                put("page", page)
                put("perpage", LIST_PAGE)
            }
        val root =
            call("POST", "/lists/$listId/search", token, body, reads = true).orReturn { return it }.obj
                ?: return parseFailure(NAME, "the list had no data")
        val items =
            root.list("results").orEmpty().mapNotNull { it.obj }.mapNotNull { hit ->
                val record = hit.child("record") ?: return@mapNotNull null
                val series = record.child("series") ?: return@mapNotNull null
                val seriesId = series.idText("id") ?: return@mapNotNull null
                val meta = hit.child("metadata")
                RemoteLibraryItem(
                    tracker = id,
                    remoteId = seriesId,
                    entryId = "$listId:$seriesId",
                    title = series.str("title") ?: return@mapNotNull null,
                    coverUrl =
                        meta
                            ?.child("series")
                            ?.child("image")
                            ?.child("url")
                            ?.str("original"),
                    status = parseStatus(listId.toString()),
                    progress = record.child("status")?.int("chapter") ?: 0,
                    score = meta?.num("user_rating")?.roundToInt()?.takeIf { it > 0 },
                    format = TrackFormats.label(meta?.child("series")?.str("type")),
                )
            }
        val shown = page * (root.int("per_page") ?: LIST_PAGE)
        val next =
            when {
                shown < (root.int("total_hits") ?: 0) -> "$listId:${page + 1}"
                listId < LAST_LIST -> "${listId + 1}:1"
                else -> null
            }
        return Outcome.Success(RemoteLibraryPage(items, next))
    }

    override suspend fun createEntry(
        token: String,
        remoteId: String,
        progress: Int,
        status: LocalTrackStatus,
    ): Outcome<String> {
        val listId = listId(status) ?: return unsupported()
        val seriesId = remoteId.toLongOrNull() ?: return Outcome.Failure(AppError.InvalidInput("$NAME needs a number for the title."))
        val add =
            buildJsonArray {
                add(
                    buildJsonObject {
                        put("series", buildJsonObject { put("id", seriesId) })
                        put("list_id", listId)
                    },
                )
            }
        call("POST", "/lists/series", token, add).orReturn { return it }
        setProgress(token, seriesId, listId, progress).orReturn { return it }
        return Outcome.Success("$listId:$remoteId")
    }

    override suspend fun updateEntry(
        token: String,
        entryId: String,
        progress: Int,
        status: LocalTrackStatus,
        options: UpdateLibraryEntryOptions,
    ): Outcome<Unit> {
        val seriesId =
            entryId.substringAfterLast(':').toLongOrNull()
                ?: return Outcome.Failure(AppError.InvalidInput("$NAME needs a number for the entry."))
        val listId = listId(status) ?: return unsupported()
        setProgress(token, seriesId, listId, progress).orReturn { return it }
        options.score?.let { score ->
            call("PUT", "/series/$seriesId/rating", token, buildJsonObject { put("rating", score) }).orReturn { return it }
        }
        return Outcome.Success(Unit)
    }

    override suspend fun deleteEntry(
        token: String,
        entryId: String,
    ): Outcome<Unit> {
        call("DELETE", "/lists/series/${entryId.substringAfterLast(':')}", token).orReturn { return it }
        return Outcome.Success(Unit)
    }

    override fun parseStatus(wire: String): LocalTrackStatus? =
        when (wire.toIntOrNull()) {
            0 -> LocalTrackStatus.Reading
            1 -> LocalTrackStatus.PlanToRead
            2 -> LocalTrackStatus.Completed
            3 -> LocalTrackStatus.Dropped
            4 -> LocalTrackStatus.OnHold
            else -> null
        }

    private fun listId(status: LocalTrackStatus): Int? =
        when (status) {
            LocalTrackStatus.Reading -> 0
            LocalTrackStatus.PlanToRead -> 1
            LocalTrackStatus.Completed -> 2
            LocalTrackStatus.Dropped -> 3
            LocalTrackStatus.OnHold -> 4
            LocalTrackStatus.Repeating -> null
        }

    private fun <T> unsupported(): Outcome<T> = Outcome.Failure(AppError.InvalidInput("$NAME has no Rereading status."))

    private suspend fun setProgress(
        token: String,
        seriesId: Long,
        listId: Int,
        progress: Int,
    ): Outcome<JsonElement?> {
        val body =
            buildJsonArray {
                add(
                    buildJsonObject {
                        put("series", buildJsonObject { put("id", seriesId) })
                        put("list_id", listId)
                        put("status", buildJsonObject { put("chapter", progress) })
                    },
                )
            }
        return call("POST", "/lists/series/update", token, body)
    }

    // A 404 answers null, which a read takes as "not there".
    private suspend fun call(
        method: String,
        path: String,
        token: String?,
        body: JsonElement? = null,
        reads: Boolean = false,
    ): Outcome<JsonElement?> {
        val headers =
            buildMap {
                put("User-Agent", userAgent)
                put("Accept", "application/json")
                put("Content-Type", "application/json")
                if (token != null) put("Authorization", bearer(token))
            }
        val request = TransportRequest(method, "$API$path", headers, body?.toString(), repeatable = reads)
        val answer = transport.answer(request).orReturn { return it }
        if (answer.status == NOT_FOUND) return Outcome.Success(null)
        if (!answer.ok) {
            val json = answer.json.obj
            return refused(NAME, answer.status, json?.str("reason") ?: json?.str("message") ?: answer.text.takeIf { it.isNotEmpty() })
        }
        return Outcome.Success(answer.json ?: JsonNull)
    }

    private companion object {
        const val NOT_FOUND = 404
        const val PER_PAGE = 20
    }
}
