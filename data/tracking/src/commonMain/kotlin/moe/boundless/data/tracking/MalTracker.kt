package moe.boundless.data.tracking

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
import kotlin.time.Clock
import kotlin.time.Instant

/** Boundless's MyAnimeList client. Public: the PKCE flow never sends a secret beside it. */
public const val MAL_CLIENT_ID: String = "a37a9942bd7d6a3ea8f6898618d9569a"

/** Where MyAnimeList sends the reader back. */
public const val MAL_REDIRECT: String = "boundless://auth/mal"

private const val AUTHORIZE = "https://myanimelist.net/v1/oauth2/authorize"
private const val TOKEN = "https://myanimelist.net/v1/oauth2/token"
private const val API = "https://api.myanimelist.net/v2"
private const val NAME = "MyAnimeList"
private const val HOUR = 3600L

private const val LIST_PAGE = 100
private const val LIST_FIELDS =
    "list_status{status,score,num_chapters_read,is_rereading},num_chapters,media_type,alternative_titles,main_picture"

/**
 * MyAnimeList: OAuth2 PKCE with the `plain` challenge (it does not take S256) and a token exchange that runs on the device, because
 * a public client sends an empty secret. REST v2 with a bearer token. MAL has no re-reading status: Rereading is written as reading
 * with `is_rereading`, and read back as a synthetic `rereading` the adapter alone knows.
 */
internal class MalTracker(
    private val transport: HttpTransport,
    private val userAgent: String,
    private val random: SecureRandomBytes,
    private val clock: Clock = Clock.System,
) : TrackerAdapter {
    override val id: TrackerId = TrackerId.MyAnimeList
    override val signIn: TrackerSignInMethod = TrackerSignInMethod.RedirectOnDevice
    override val refreshes: Boolean = true

    override fun authorize(): TrackerAuthChallenge {
        val verifier = Pkce.verifier(random, VERIFIER_LENGTH, Pkce.MAL_CHARS)
        val state = Pkce.state(random)
        val query =
            listOf(
                "response_type=code",
                "client_id=${encode(MAL_CLIENT_ID)}",
                "code_challenge=${encode(verifier)}",
                "code_challenge_method=plain",
                "redirect_uri=${encode(MAL_REDIRECT)}",
                "state=${encode(state)}",
            ).joinToString("&")
        return TrackerAuthChallenge("$AUTHORIZE?$query", verifier = verifier, state = state)
    }

    override suspend fun exchangeCode(
        code: String,
        verifier: String?,
    ): Outcome<TrackerSignIn> {
        val raw =
            token(
                mapOf(
                    "client_id" to MAL_CLIENT_ID,
                    "client_secret" to "",
                    "grant_type" to "authorization_code",
                    "code" to code,
                    "code_verifier" to (verifier ?: return Outcome.Failure(AppError.InvalidInput("$NAME needs the code verifier."))),
                    "redirect_uri" to MAL_REDIRECT,
                ),
            ).orReturn { return it }
        val user = call("GET", "$API/users/@me?fields=name", raw.accessToken).orReturn { return it }.obj
        val userId = user?.idText("id") ?: return parseFailure(NAME, "the account had no id")
        return Outcome.Success(TrackerSignIn(raw, TrackerIdentity(userId, user.str("name") ?: userId)))
    }

    override suspend fun refresh(refreshToken: String): Outcome<TrackerTokens> =
        token(
            mapOf("client_id" to MAL_CLIENT_ID, "client_secret" to "", "grant_type" to "refresh_token", "refresh_token" to refreshToken),
        )

    // Refresh an hour before the end, the Mihon convention.
    override fun isExpired(
        expiresAt: String,
        now: Instant,
    ): Boolean = endsWithin(expiresAt, now, HOUR)

    override suspend fun search(
        token: String,
        query: String,
    ): Outcome<List<TrackSearchResult>> {
        val data =
            call(
                "GET",
                "$API/manga?q=${encode(query)}&limit=20&fields=id,title,main_picture,num_chapters,mean,media_type",
                token,
            ).orReturn {
                return it
            }
        val results = data.obj?.list("data") ?: return parseFailure(NAME, "the search had no results list")
        return Outcome.Success(
            results.mapNotNull { it.obj?.child("node") }.mapNotNull { node ->
                val picture = node.child("main_picture")
                TrackSearchResult(
                    tracker = id,
                    remoteId = node.idText("id") ?: return@mapNotNull null,
                    title = node.str("title") ?: return@mapNotNull null,
                    coverUrl = picture?.str("large") ?: picture?.str("medium"),
                    totalChapters = node.int("num_chapters")?.takeIf { it != 0 },
                    meanScore = node.num("mean"),
                    format = TrackFormats.label(node.str("media_type")),
                )
            },
        )
    }

    override suspend fun findEntry(
        token: String,
        trackerUserId: String,
        remoteId: String,
    ): Outcome<TrackLibraryEntry?> {
        val data =
            call(
                "GET",
                "$API/manga/$remoteId?fields=num_chapters,mean,my_list_status{status,score,num_chapters_read,is_rereading,finish_date}",
                token,
            ).orReturn { return it }.obj
        val entry = data?.child("my_list_status") ?: return Outcome.Success(null)
        val wire = entry.str("status") ?: return parseFailure(NAME, "the entry had no status")
        val rereading = entry.flag("is_rereading") ?: false
        return Outcome.Success(
            TrackLibraryEntry(
                libraryEntryId = remoteId,
                progress = entry.int("num_chapters_read") ?: 0,
                status = if (wire == "reading" && rereading) REREADING else wire,
                score = entry.int("score")?.takeIf { it > 0 },
                completedAt = entry.str("finish_date"),
                meanScore = data.num("mean"),
            ),
        )
    }

    override val hasLibraryList: Boolean = true

    override suspend fun listLibrary(
        token: String,
        trackerUserId: String,
        cursor: String?,
    ): Outcome<RemoteLibraryPage> {
        val offset = cursor?.toIntOrNull() ?: 0
        val root =
            call(
                "GET",
                "$API/users/@me/mangalist?fields=${encode(LIST_FIELDS)}&nsfw=true&limit=$LIST_PAGE&offset=$offset",
                token,
            ).orReturn { return it }.obj ?: return parseFailure(NAME, "the list had no data")
        val items =
            root.list("data").orEmpty().mapNotNull { it.obj }.mapNotNull { row ->
                val node = row.child("node") ?: return@mapNotNull null
                val title = node.str("title") ?: return@mapNotNull null
                val state = row.child("list_status")
                val wire = state?.str("status")
                val alt = node.child("alternative_titles")
                RemoteLibraryItem(
                    tracker = id,
                    remoteId = node.idText("id") ?: return@mapNotNull null,
                    entryId = node.idText("id"),
                    title = title,
                    altTitles =
                        (
                            listOfNotNull(alt?.str("en"), alt?.str("ja")) +
                                alt?.list("synonyms").orEmpty().mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }
                        ).filter { it.isNotBlank() && it != title }.distinct(),
                    coverUrl = node.child("main_picture")?.let { it.str("large") ?: it.str("medium") },
                    status = wire?.let { listStatus(it, state.flag("is_rereading") == true) },
                    progress = state?.int("num_chapters_read") ?: 0,
                    totalChapters = node.int("num_chapters")?.takeIf { it > 0 },
                    score = state?.int("score")?.takeIf { it > 0 },
                    format = TrackFormats.label(node.str("media_type")),
                )
            }
        val more = root.child("paging")?.str("next") != null
        return Outcome.Success(RemoteLibraryPage(items, if (more) (offset + LIST_PAGE).toString() else null))
    }

    private fun listStatus(
        wire: String,
        rereading: Boolean,
    ): LocalTrackStatus? = if (wire == "reading" && rereading) LocalTrackStatus.Repeating else parseStatus(wire)

    // MAL has no entry id apart from the manga id, which is also the entry id.
    override suspend fun createEntry(
        token: String,
        remoteId: String,
        progress: Int,
        status: LocalTrackStatus,
    ): Outcome<String> {
        upsert(token, remoteId, progress, status, UpdateLibraryEntryOptions()).orReturn { return it }
        return Outcome.Success(remoteId)
    }

    override suspend fun updateEntry(
        token: String,
        entryId: String,
        progress: Int,
        status: LocalTrackStatus,
        options: UpdateLibraryEntryOptions,
    ): Outcome<Unit> = upsert(token, entryId, progress, status, options)

    override suspend fun deleteEntry(
        token: String,
        entryId: String,
    ): Outcome<Unit> {
        call("DELETE", "$API/manga/$entryId/my_list_status", token).orReturn { return it }
        return Outcome.Success(Unit)
    }

    override fun parseStatus(wire: String): LocalTrackStatus? =
        when (wire) {
            "reading" -> LocalTrackStatus.Reading
            "completed" -> LocalTrackStatus.Completed
            "plan_to_read" -> LocalTrackStatus.PlanToRead
            "on_hold" -> LocalTrackStatus.OnHold
            "dropped" -> LocalTrackStatus.Dropped
            REREADING -> LocalTrackStatus.Repeating
            else -> null
        }

    private fun wire(status: LocalTrackStatus): String =
        when (status) {
            LocalTrackStatus.Reading, LocalTrackStatus.Repeating -> "reading"
            LocalTrackStatus.Completed -> "completed"
            LocalTrackStatus.PlanToRead -> "plan_to_read"
            LocalTrackStatus.Dropped -> "dropped"
            LocalTrackStatus.OnHold -> "on_hold"
        }

    private suspend fun upsert(
        token: String,
        mangaId: String,
        progress: Int,
        status: LocalTrackStatus,
        options: UpdateLibraryEntryOptions,
    ): Outcome<Unit> {
        val fields =
            linkedMapOf(
                "status" to wire(status),
                "num_chapters_read" to "$progress",
                "is_rereading" to "${status == LocalTrackStatus.Repeating}",
            )
        options.score?.let { fields["score"] = "$it" }
        options.completedAt?.let { fields["finish_date"] = it }
        call("PUT", "$API/manga/$mangaId/my_list_status", token, formBody(fields)).orReturn { return it }
        return Outcome.Success(Unit)
    }

    private suspend fun token(fields: Map<String, String>): Outcome<TrackerTokens> {
        val json = call("POST", TOKEN, null, formBody(fields)).orReturn { return it }.obj
        val access = json?.str("access_token") ?: return parseFailure(NAME, "sign in returned no access token")
        val lifetime = json.long("expires_in") ?: return parseFailure(NAME, "sign in returned no lifetime")
        return Outcome.Success(TrackerTokens(access, json.str("refresh_token"), expiryText(clock.now(), lifetime)))
    }

    private suspend fun call(
        method: String,
        url: String,
        token: String?,
        form: String? = null,
    ): Outcome<kotlinx.serialization.json.JsonElement?> {
        val headers =
            buildMap {
                put("User-Agent", userAgent)
                put("Accept", "application/json")
                if (token != null) put("Authorization", bearer(token))
                if (form != null) put("Content-Type", "application/x-www-form-urlencoded")
            }
        val answer = transport.answer(TransportRequest(method, url, headers, form)).orReturn { return it }
        if (!answer.ok) {
            val body = answer.json.obj
            return refused(NAME, answer.status, body?.str("message") ?: body?.str("error"))
        }
        return Outcome.Success(answer.json)
    }

    private companion object {
        const val REREADING = "rereading"
        const val VERIFIER_LENGTH = 96
    }
}
