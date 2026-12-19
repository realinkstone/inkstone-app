package moe.boundless.data.tracking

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
import moe.boundless.core.model.tracking.TrackFormats
import moe.boundless.core.model.tracking.TrackLibraryEntry
import moe.boundless.core.model.tracking.TrackSearchResult
import moe.boundless.core.model.tracking.TrackerId
import moe.boundless.core.model.tracking.UpdateLibraryEntryOptions
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.network.TransportRequest
import moe.boundless.core.security.SecureRandomBytes

/** Boundless's Shikimori client, a public value of the registration. The server holds the secret and exchanges the code. */
public const val SHIKIMORI_CLIENT_ID: String = "ov9oCeDNRFqY2PurVvTjVxytyu_Sf1AXuDrSj-zvJr8"

private const val AUTHORIZE =
    "https://shikimori.io/oauth/authorize?client_id=$SHIKIMORI_CLIENT_ID&redirect_uri=boundless%3A%2F%2Fauth%2Fshikimori&response_type=code"
private const val ORIGIN = "https://shikimori.io"
private const val API = "$ORIGIN/api"
private const val NAME = "Shikimori"

private const val LIST_PAGE = 50

/**
 * Shikimori: a confidential OAuth client whose code exchange is the server's, and a REST API that wants a real `User-Agent` on every
 * request (it refuses the default of an HTTP library). A 404 on a read is "not on the list".
 */
internal class ShikimoriTracker(
    private val transport: HttpTransport,
    private val userAgent: String,
    private val random: SecureRandomBytes,
) : TrackerAdapter {
    override val id: TrackerId = TrackerId.Shikimori
    override val signIn: TrackerSignInMethod = TrackerSignInMethod.RedirectViaServer

    override fun authorize(): TrackerAuthChallenge {
        val state = Pkce.state(random)
        return TrackerAuthChallenge("$AUTHORIZE&state=${encode(state)}", state = state)
    }

    override fun isAuthError(error: AppError): Boolean = super.isAuthError(error) || error.message.contains("invalid_token")

    override suspend fun search(
        token: String,
        query: String,
    ): Outcome<List<TrackSearchResult>> {
        val results =
            call("GET", "/mangas?search=${encode(query)}&limit=20", token).orReturn { return it }?.arr
                ?: return Outcome.Success(emptyList())
        return Outcome.Success(
            results.mapNotNull { it.obj }.mapNotNull { m ->
                val cover = m.child("image")?.str("original")
                TrackSearchResult(
                    tracker = id,
                    remoteId = m.idText("id") ?: return@mapNotNull null,
                    title = m.str("name") ?: m.str("russian") ?: return@mapNotNull null,
                    coverUrl = cover?.let { if (it.startsWith("http")) it else "$ORIGIN$it" },
                    meanScore = m.num("score"),
                )
            },
        )
    }

    override suspend fun findEntry(
        token: String,
        trackerUserId: String,
        remoteId: String,
    ): Outcome<TrackLibraryEntry?> {
        val results =
            call(
                "GET",
                "/v2/user_rates?user_id=$trackerUserId&target_type=Manga&target_id=$remoteId",
                token,
            ).orReturn { return it }?.arr
        val entry = results?.firstOrNull().obj ?: return Outcome.Success(null)
        return Outcome.Success(
            TrackLibraryEntry(
                libraryEntryId = entry.idText("id") ?: return parseFailure(NAME, "the entry had no id"),
                progress = entry.int("chapters") ?: 0,
                status = entry.str("status") ?: return parseFailure(NAME, "the entry had no status"),
                score = entry.int("score")?.takeIf { it != 0 },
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
        val page = cursor?.toIntOrNull() ?: 1
        val rates = call("GET", "/users/$trackerUserId/manga_rates?limit=$LIST_PAGE&page=$page", token).orReturn { return it }?.arr
        val rows = rates?.mapNotNull { it.obj }.orEmpty()
        val items =
            rows.mapNotNull { rate ->
                val manga = rate.child("manga") ?: return@mapNotNull null
                val title = manga.str("name") ?: manga.str("russian") ?: return@mapNotNull null
                val cover = manga.child("image")?.str("original")
                RemoteLibraryItem(
                    tracker = id,
                    remoteId = manga.idText("id") ?: return@mapNotNull null,
                    entryId = rate.idText("id"),
                    title = title,
                    altTitles = listOfNotNull(manga.str("russian")).filter { it.isNotBlank() && it != title },
                    coverUrl = cover?.let { if (it.startsWith("http")) it else "$ORIGIN$it" },
                    status = rate.str("status")?.let(::parseStatus),
                    progress = rate.int("chapters") ?: 0,
                    totalChapters = manga.int("chapters")?.takeIf { it > 0 },
                    score = rate.int("score")?.takeIf { it != 0 },
                    format = TrackFormats.label(manga.str("kind")),
                )
            }
        // A full page may be followed by another; a short one ends the list.
        return Outcome.Success(RemoteLibraryPage(items, if (rows.size >= LIST_PAGE) (page + 1).toString() else null))
    }

    override suspend fun createEntry(
        token: String,
        remoteId: String,
        progress: Int,
        status: LocalTrackStatus,
    ): Outcome<String> {
        val me =
            call("GET", "/users/whoami", token).orReturn { return it }.obj?.long("id") ?: return parseFailure(NAME, "the account had no id")
        val target = remoteId.toLongOrNull() ?: return Outcome.Failure(AppError.InvalidInput("$NAME needs a number for the title."))
        val body =
            buildJsonObject {
                put(
                    "user_rate",
                    buildJsonObject {
                        put("user_id", me)
                        put("target_id", target)
                        put("target_type", "Manga")
                        put("status", wire(status))
                        put("chapters", progress)
                    },
                )
            }
        val created = call("POST", "/v2/user_rates", token, body).orReturn { return it }.obj
        return created?.idText("id")?.let { Outcome.Success(it) } ?: parseFailure(NAME, "the new entry had no id")
    }

    override suspend fun updateEntry(
        token: String,
        entryId: String,
        progress: Int,
        status: LocalTrackStatus,
        options: UpdateLibraryEntryOptions,
    ): Outcome<Unit> {
        val body =
            buildJsonObject {
                put(
                    "user_rate",
                    buildJsonObject {
                        put("status", wire(status))
                        put("chapters", progress)
                        options.score?.let { put("score", it) }
                    },
                )
            }
        call("PATCH", "/v2/user_rates/$entryId", token, body).orReturn { return it }
        return Outcome.Success(Unit)
    }

    override suspend fun deleteEntry(
        token: String,
        entryId: String,
    ): Outcome<Unit> {
        call("DELETE", "/v2/user_rates/$entryId", token).orReturn { return it }
        return Outcome.Success(Unit)
    }

    override fun parseStatus(wire: String): LocalTrackStatus? =
        when (wire) {
            "watching" -> LocalTrackStatus.Reading
            "completed" -> LocalTrackStatus.Completed
            "planned" -> LocalTrackStatus.PlanToRead
            "on_hold" -> LocalTrackStatus.OnHold
            "dropped" -> LocalTrackStatus.Dropped
            "rewatching" -> LocalTrackStatus.Repeating
            else -> null
        }

    private fun wire(status: LocalTrackStatus): String =
        when (status) {
            LocalTrackStatus.Reading -> "watching"
            LocalTrackStatus.Completed -> "completed"
            LocalTrackStatus.PlanToRead -> "planned"
            LocalTrackStatus.OnHold -> "on_hold"
            LocalTrackStatus.Dropped -> "dropped"
            LocalTrackStatus.Repeating -> "rewatching"
        }

    // A 404 answers null, which a read takes as "not there".
    private suspend fun call(
        method: String,
        path: String,
        token: String,
        body: JsonObject? = null,
    ): Outcome<JsonElement?> {
        val headers =
            buildMap {
                put("User-Agent", userAgent)
                put("Accept", "application/json")
                put("Authorization", bearer(token))
                if (body != null) put("Content-Type", "application/json")
            }
        val answer = transport.answer(TransportRequest(method, "$API$path", headers, body?.toString())).orReturn { return it }
        if (answer.status == NOT_FOUND) return Outcome.Success(null)
        if (!answer.ok) {
            if (answer.json.obj?.str("error") == "invalid_token") return refused(NAME, AUTH, "unauthorized (invalid_token)")
            return refused(NAME, answer.status, "HTTP ${answer.status}")
        }
        return Outcome.Success(answer.json ?: JsonNull)
    }

    private companion object {
        const val NOT_FOUND = 404
        const val AUTH = 401
    }
}
