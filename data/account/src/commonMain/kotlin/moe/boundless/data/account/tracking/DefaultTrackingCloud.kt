package moe.boundless.data.account.tracking

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.ServerSourceIds
import moe.boundless.core.model.backup.TrackingLink
import moe.boundless.core.model.tracking.TrackerAccount
import moe.boundless.core.model.tracking.TrackerId
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.network.TransportRequest
import moe.boundless.data.account.AccountRepository
import moe.boundless.data.account.AccountState
import moe.boundless.data.account.JsonHttp
import moe.boundless.data.account.SUPABASE_URL
import moe.boundless.data.account.flag
import moe.boundless.data.account.sync.percentEncode
import moe.boundless.data.account.sync.postgrestHeaders
import moe.boundless.data.account.text
import kotlin.time.Clock

private const val ACCOUNTS = "$SUPABASE_URL/rest/v1/tracking_accounts"
private const val LINKS = "$SUPABASE_URL/rest/v1/tracking_links"
private const val FUNCTIONS = "$SUPABASE_URL/functions/v1"
private const val SIGN_IN_FIRST = "Sign in to your Boundless account to use trackers."
private const val PAGE = 1_000

/** The PostgREST and edge function calls of tracking, as the Flutter `TrackingStore` makes them. */
internal class DefaultTrackingCloud(
    private val accounts: AccountRepository,
    transport: HttpTransport,
    private val userAgent: String,
    private val clock: Clock,
) : TrackingCloud {
    private val http = JsonHttp(transport)

    override fun isSignedIn(): Boolean = accounts.signedIn.value

    override suspend fun load(): Outcome<TrackingSnapshot> {
        val who = identity().let { if (it is Outcome.Failure) return it else (it as Outcome.Success).value }
        val rows =
            read(ACCOUNTS, who, "user_id=eq.${percentEncode(who.userId)}").let {
                if (it is Outcome.Failure) return it else (it as Outcome.Success).value
            }
        val links =
            read(LINKS, who, "user_id=eq.${percentEncode(who.userId)}").let {
                if (it is Outcome.Failure) return it else (it as Outcome.Success).value
            }
        return Outcome.Success(TrackingSnapshot(rows.mapNotNull(::accountOf), links.mapNotNull(::linkOf)))
    }

    override suspend fun account(tracker: TrackerId): Outcome<TrackerAccount?> {
        val who = identity().let { if (it is Outcome.Failure) return it else (it as Outcome.Success).value }
        val rows = read(ACCOUNTS, who, "user_id=eq.${percentEncode(who.userId)}&tracker=eq.${tracker.storedName}")
        return when (rows) {
            is Outcome.Failure -> rows
            is Outcome.Success -> Outcome.Success(rows.value.firstNotNullOfOrNull(::accountOf))
        }
    }

    override suspend fun saveAccount(account: TrackerAccount): Outcome<Unit> {
        val who = identity().let { if (it is Outcome.Failure) return it else (it as Outcome.Success).value }
        val row =
            buildJsonObject {
                put("user_id", who.userId)
                put("tracker", account.tracker.storedName)
                put("access_token", account.accessToken)
                put("refresh_token", account.refreshToken?.let { kotlinx.serialization.json.JsonPrimitive(it) } ?: JsonNull)
                put("expires_at", account.expiresAt?.let { kotlinx.serialization.json.JsonPrimitive(it) } ?: JsonNull)
                put("tracker_user_id", account.trackerUserId?.let { kotlinx.serialization.json.JsonPrimitive(it) } ?: JsonNull)
                put("tracker_username", account.trackerUsername?.let { kotlinx.serialization.json.JsonPrimitive(it) } ?: JsonNull)
                put("needs_reauth", account.needsReauth)
                put("updated_at", clock.now().toString())
            }
        return upsert(ACCOUNTS, "user_id,tracker", who, buildJsonArray { add(row) })
    }

    override suspend fun markNeedsReauth(tracker: TrackerId): Outcome<Unit> {
        val who = identity().let { if (it is Outcome.Failure) return it else (it as Outcome.Success).value }
        val request =
            TransportRequest(
                "PATCH",
                "$ACCOUNTS?user_id=eq.${percentEncode(who.userId)}&tracker=eq.${tracker.storedName}",
                postgrestHeaders(who.token, userAgent) + ("Content-Type" to "application/json") + ("Prefer" to "return=minimal"),
                buildJsonObject { put("needs_reauth", true) }.toString(),
            )
        return unit(http.send(request, bodyExpected = false))
    }

    override suspend fun removeTracker(tracker: TrackerId): Outcome<Unit> {
        val who = identity().let { if (it is Outcome.Failure) return it else (it as Outcome.Success).value }
        val filter = "user_id=eq.${percentEncode(who.userId)}&tracker=eq.${tracker.storedName}"
        val links = delete(LINKS, who, filter)
        if (links is Outcome.Failure) return links
        return delete(ACCOUNTS, who, filter)
    }

    override suspend fun saveLink(link: TrackingLink): Outcome<Unit> {
        // The link stays on this device: a title of the reader's own server is never sent to ours.
        if (ServerSourceIds.isServer(link.series.sourceId)) return Outcome.Success(Unit)
        val who = identity().let { if (it is Outcome.Failure) return it else (it as Outcome.Success).value }
        val row =
            buildJsonObject {
                put("user_id", who.userId)
                put("source_id", link.series.sourceId)
                put("manga_id", link.series.mangaId)
                put("tracker", link.tracker)
                put("tracker_media_id", link.trackerMediaId)
            }
        return upsert(LINKS, "user_id,source_id,manga_id,tracker", who, buildJsonArray { add(row) })
    }

    override suspend fun removeLink(
        series: SeriesRef,
        tracker: TrackerId,
    ): Outcome<Unit> {
        if (ServerSourceIds.isServer(series.sourceId)) return Outcome.Success(Unit)
        val who = identity().let { if (it is Outcome.Failure) return it else (it as Outcome.Success).value }
        return delete(
            LINKS,
            who,
            "user_id=eq.${percentEncode(
                who.userId,
            )}&source_id=eq.${percentEncode(
                series.sourceId,
            )}&manga_id=eq.${percentEncode(series.mangaId)}&tracker=eq.${tracker.storedName}",
        )
    }

    override suspend fun exchangeCode(
        tracker: TrackerId,
        code: String,
    ): Outcome<TrackerAccount> {
        val who = identity().let { if (it is Outcome.Failure) return it else (it as Outcome.Success).value }
        val function =
            when (tracker) {
                TrackerId.AniList -> "anilist-auth"
                TrackerId.Bangumi -> "bangumi-auth"
                TrackerId.Shikimori -> "shikimori-auth"
                else -> return Outcome.Failure(AppError.InvalidInput("${tracker.displayName} does not use the server to sign in."))
            }
        val body =
            buildJsonObject {
                put("code", code)
                if (tracker != TrackerId.AniList) {
                    put("grant_type", "authorization_code")
                    put("redirect_uri", "boundless://auth/${tracker.storedName}")
                }
            }
        val request =
            TransportRequest(
                "POST",
                "$FUNCTIONS/$function",
                postgrestHeaders(who.token, userAgent) + ("Content-Type" to "application/json"),
                body.toString(),
            )
        val answer = http.send(request)
        val data = if (answer is Outcome.Failure) return answer else (answer as Outcome.Success).value
        if (data.flag("ok") != true) {
            return Outcome.Failure(
                AppError.Http(EXCHANGE_FAILED, "${tracker.displayName}: ${data.text("error") ?: "the sign in could not be completed"}"),
            )
        }
        if (tracker == TrackerId.Shikimori) {
            // Shikimori's function does not write the row: the envelope comes back to be saved here.
            val account =
                TrackerAccount(
                    tracker = tracker,
                    accessToken =
                        data.text(
                            "accessToken",
                        ) ?: return Outcome.Failure(AppError.Parse("Shikimori: the sign in had no token.")),
                    refreshToken = data.text("refreshToken"),
                    expiresAt = data.text("expiresAt"),
                    trackerUserId = data.text("trackerUserId"),
                    trackerUsername = data.text("trackerUsername"),
                )
            val saved = saveAccount(account)
            return if (saved is Outcome.Failure) saved else Outcome.Success(account)
        }
        // AniList and Bangumi write the row themselves, so it is read back whatever the function answers.
        return when (val row = account(tracker)) {
            is Outcome.Failure -> {
                row
            }

            is Outcome.Success -> {
                row.value?.let { Outcome.Success(it) }
                    ?: Outcome.Failure(AppError.Parse("${tracker.displayName}: the sign in succeeded but no account was found."))
            }
        }
    }

    private class Who(
        val token: String,
        val userId: String,
    )

    private suspend fun identity(): Outcome<Who> {
        val state = accounts.state.value
        val session = (state as? AccountState.SignedIn)?.session
        if (session == null || !session.isSignedIn) return Outcome.Failure(AppError.InvalidInput(SIGN_IN_FIRST))
        val token = accounts.accessToken() ?: return Outcome.Failure(AppError.InvalidInput(SIGN_IN_FIRST))
        return Outcome.Success(Who(token, session.userId))
    }

    private suspend fun read(
        table: String,
        who: Who,
        filter: String,
    ): Outcome<List<JsonObject>> {
        val rows = mutableListOf<JsonObject>()
        var offset = 0
        while (true) {
            val url = "$table?select=*&$filter&limit=$PAGE&offset=$offset"
            when (val page = http.sendArray(TransportRequest("GET", url, postgrestHeaders(who.token, userAgent)))) {
                is Outcome.Failure -> {
                    return page
                }

                is Outcome.Success -> {
                    rows += page.value.mapNotNull { it as? JsonObject }
                    if (page.value.size < PAGE) return Outcome.Success(rows)
                    offset += PAGE
                }
            }
        }
    }

    private suspend fun upsert(
        table: String,
        conflict: String,
        who: Who,
        body: JsonArray,
    ): Outcome<Unit> =
        unit(
            http.send(
                TransportRequest(
                    "POST",
                    "$table?on_conflict=$conflict",
                    postgrestHeaders(who.token, userAgent) + ("Content-Type" to "application/json") +
                        ("Prefer" to "resolution=merge-duplicates,return=minimal"),
                    body.toString(),
                    // An upsert sets the rows it names, so twice is the same as once.
                    repeatable = true,
                ),
                bodyExpected = false,
            ),
        )

    private suspend fun delete(
        table: String,
        who: Who,
        filter: String,
    ): Outcome<Unit> =
        unit(
            http.send(
                TransportRequest("DELETE", "$table?$filter", postgrestHeaders(who.token, userAgent) + ("Prefer" to "return=minimal")),
                bodyExpected = false,
            ),
        )

    private fun unit(outcome: Outcome<JsonObject>): Outcome<Unit> =
        when (outcome) {
            is Outcome.Failure -> outcome
            is Outcome.Success -> Outcome.Success(Unit)
        }

    private fun accountOf(row: JsonObject): TrackerAccount? {
        val tracker = row.text("tracker")?.let(TrackerId::of) ?: return null
        val access = row.text("access_token")?.takeIf { it.isNotEmpty() } ?: return null
        return TrackerAccount(
            tracker = tracker,
            accessToken = access,
            refreshToken = row.text("refresh_token"),
            expiresAt = row.text("expires_at"),
            trackerUserId = row.text("tracker_user_id"),
            trackerUsername = row.text("tracker_username"),
            needsReauth = row.flag("needs_reauth") ?: false,
        )
    }

    private fun linkOf(row: JsonObject): TrackingLink? {
        val source = row.text("source_id")?.takeIf(String::isNotBlank) ?: return null
        val manga = row.text("manga_id")?.takeIf(String::isNotBlank) ?: return null
        val tracker = row.text("tracker")?.takeIf { TrackerId.of(it) != null } ?: return null
        val media = row.text("tracker_media_id")?.takeIf(String::isNotBlank) ?: return null
        return TrackingLink(SeriesRef(source, manga), tracker, media)
    }

    private companion object {
        const val EXCHANGE_FAILED = 502
    }
}
