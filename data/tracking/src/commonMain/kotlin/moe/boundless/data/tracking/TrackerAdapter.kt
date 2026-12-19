package moe.boundless.data.tracking

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.tracking.LocalTrackStatus
import moe.boundless.core.model.tracking.RemoteLibraryPage
import moe.boundless.core.model.tracking.TrackLibraryEntry
import moe.boundless.core.model.tracking.TrackSearchResult
import moe.boundless.core.model.tracking.TrackerId
import moe.boundless.core.model.tracking.UpdateLibraryEntryOptions
import kotlin.time.Instant

/** The tokens a tracker handed out. [expiresAt] is ISO-8601 in UTC, or null for a token that never expires. */
public data class TrackerTokens(
    val accessToken: String,
    val refreshToken: String?,
    val expiresAt: String?,
)

/** Who the reader is at a tracker. */
public data class TrackerIdentity(
    val userId: String,
    val username: String,
)

/** A finished sign in: the tokens and who they belong to. */
public data class TrackerSignIn(
    val tokens: TrackerTokens,
    val identity: TrackerIdentity,
)

/** Where to send the reader to approve the app, and what must be kept until the redirect comes back. */
public data class TrackerAuthChallenge(
    val url: String,
    /** The PKCE code verifier (MyAnimeList and MangaBaka). */
    val verifier: String? = null,
    /** The OAuth `state` the redirect must echo. */
    val state: String? = null,
)

/** How a tracker signs the reader in. */
public enum class TrackerSignInMethod {
    /** A browser redirect, and the code is exchanged here on the device (MyAnimeList, MangaBaka). */
    RedirectOnDevice,

    /** A browser redirect, and the Boundless Server exchanges the code (AniList, Shikimori, Bangumi). */
    RedirectViaServer,

    /** An identifier and a password, with no browser (Kitsu, MangaUpdates). */
    Credentials,
}

/**
 * One tracker as the app uses it (the Flutter `TrackerAdapter`). Every call takes the token it works with, and none throws:
 * a failure is an [AppError], an unauthorized one is [isAuthError].
 */
public interface TrackerAdapter {
    public val id: TrackerId
    public val signIn: TrackerSignInMethod

    public suspend fun search(
        token: String,
        query: String,
    ): Outcome<List<TrackSearchResult>>

    /** The reader's entry for [remoteId], or null when the title is not on their list. */
    public suspend fun findEntry(
        token: String,
        trackerUserId: String,
        remoteId: String,
    ): Outcome<TrackLibraryEntry?>

    /** True where the tracker keeps a change feed of the whole list ([libraryChanges]), so many titles refresh in one walk (MangaBaka). */
    public val hasLibraryChanges: Boolean get() = false

    /**
     * One page of the reader's list changes after [cursor], or the whole list as pages when [cursor] is null. A cursor the tracker
     * refuses is an [AppError.Http] with status 400: read from the start again. Only for adapters with [hasLibraryChanges].
     */
    public suspend fun libraryChanges(
        token: String,
        cursor: String?,
    ): Outcome<LibraryChangesPage> = Outcome.Failure(AppError.InvalidInput("${id.displayName} has no change feed."))

    /** True where the adapter can read the reader's whole list ([listLibrary]), for the Tracker Library page and Auto Link. */
    public val hasLibraryList: Boolean get() = false

    /**
     * One page of the reader's whole list at the tracker, from the start when [cursor] is null. [RemoteLibraryPage.next] is the cursor
     * of the following page, or null at the end. Only for adapters with [hasLibraryList].
     */
    public suspend fun listLibrary(
        token: String,
        trackerUserId: String,
        cursor: String?,
    ): Outcome<RemoteLibraryPage> = Outcome.Failure(AppError.InvalidInput("${id.displayName} cannot list your library."))

    /** Puts the title on the list and answers the id of the entry. */
    public suspend fun createEntry(
        token: String,
        remoteId: String,
        progress: Int,
        status: LocalTrackStatus,
    ): Outcome<String>

    public suspend fun updateEntry(
        token: String,
        entryId: String,
        progress: Int,
        status: LocalTrackStatus,
        options: UpdateLibraryEntryOptions = UpdateLibraryEntryOptions(),
    ): Outcome<Unit>

    public suspend fun deleteEntry(
        token: String,
        entryId: String,
    ): Outcome<Unit>

    /** The reader's status for a wire status, or null for one this build does not know. */
    public fun parseStatus(wire: String): LocalTrackStatus?

    /** The page to approve the app at, for a tracker that signs in by redirect. */
    public fun authorize(): TrackerAuthChallenge? = null

    /** Exchanges the redirect's [code] on the device, for the trackers that do (MyAnimeList, MangaBaka). */
    public suspend fun exchangeCode(
        code: String,
        verifier: String?,
    ): Outcome<TrackerSignIn> = Outcome.Failure(AppError.InvalidInput("${id.displayName} signs in through the server."))

    /** Signs in with an identifier and a password (Kitsu, MangaUpdates). */
    public suspend fun login(
        identifier: String,
        password: String,
    ): Outcome<TrackerSignIn> = Outcome.Failure(AppError.InvalidInput("${id.displayName} signs in through the browser."))

    /** True where tokens are refreshed before they end (Kitsu, MyAnimeList, MangaBaka). */
    public val refreshes: Boolean get() = false

    public suspend fun refresh(refreshToken: String): Outcome<TrackerTokens> =
        Outcome.Failure(AppError.InvalidInput("${id.displayName} tokens are not refreshed."))

    /** Whether a token that ends at [expiresAt] should be refreshed now. */
    public fun isExpired(
        expiresAt: String,
        now: Instant,
    ): Boolean = false

    /** The reader's preferred score step on a 0 to 100 tracker, or null where there is none. */
    public suspend fun scoreStep(token: String): Outcome<Int?> = Outcome.Success(null)

    /** Whether [error] means the token is no longer good. */
    public fun isAuthError(error: AppError): Boolean = error is AppError.Http && error.status == UNAUTHORIZED

    public companion object {
        public const val UNAUTHORIZED: Int = 401
    }
}
