package moe.boundless.data.sources.webview

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome

/**
 * How a site's solved check behaves on a follow-up request. Some bind clearance to the cookie alone, so a plain request
 * that carries it succeeds. Others bind it to the connection's own fingerprint, so only a web view can load the page.
 * The first solve of a site finds out which, and the answer is kept.
 */
internal enum class ChallengeMode {
    CookieBridge,
    WebviewPassthrough,
}

/**
 * One site's solved check or saved login: the identity it was issued to and how to reuse it. Kept per origin, not per
 * URL. A Cloudflare solve and a reader's login share the one record, because both are "the cookies this site gave us".
 */
internal data class ChallengeSession(
    val origin: String,
    /** Secret: persisted in the `SecretStore`, never in SQLite. */
    val cookieHeader: String,
    /** Blank means the browser did not say; it is then treated as absent, never sent as an empty `User-Agent`. */
    val userAgent: String,
    val mode: ChallengeMode,
    val solvedAtEpochMillis: Long,
    /** From the clearance cookie. Null is treated as already expired after [solvedAtEpochMillis]: it never means forever. */
    val expiresAtEpochMillis: Long?,
) {
    fun isExpired(nowEpochMillis: Long): Boolean = nowEpochMillis > (expiresAtEpochMillis ?: solvedAtEpochMillis)
}

/**
 * Remembers solved checks and logins, in memory for speed and persisted so a relaunch does not ask again. The cookies
 * are secrets, so keeping and forgetting them can fail with [AppError.Storage] when the platform's secure store refuses.
 * A caller never learns of that failure from anything but the [Outcome], which is why every write returns one.
 */
internal interface ChallengeSessionStore {
    /**
     * The live session for [origin], or null when none exists, it has expired, or its row survived without its cookies
     * (a restored backup keeps the database but not the secrets file, a reset Keystore cannot open what it sealed). Such
     * a session is no session: `hasSession` is not true for it, and a request never goes out with an empty `Cookie`
     * header. The next solve or login saves a whole one.
     */
    suspend fun sessionFor(origin: String): ChallengeSession?

    /**
     * The live session for [origin] now and after every save or removal, with the same rule as [sessionFor] for a row
     * whose cookies are gone. Expiry by the passing of time alone does not emit: the value changes when something is
     * saved or forgotten, as in the Flutter store.
     */
    fun observe(origin: String): Flow<ChallengeSession?>

    /**
     * Every live session now and after every save or removal, for the Security Checks page. A store that cannot list its
     * sessions reports none.
     */
    fun observeAll(): Flow<List<ChallengeSession>> = flowOf(emptyList())

    /**
     * Keeps [session] for its origin. It is live in memory before anything is persisted, so it serves the current run
     * even when this fails. Fails with [AppError.Storage] when its cookies could not be put in the `SecretStore`: no row
     * is written then and a relaunch will not find the session. The caller decides what that means: the challenge
     * coordinator logs a warning and still answers its waiters, `SourceSessions.logIn` reports the failure.
     */
    suspend fun save(session: ChallengeSession): Outcome<Unit>

    /**
     * Counts the times sessions were forgotten, [invalidate] and [invalidateAll] each once. A solve or a login reads it when it
     * begins and saves with [saveIfCurrent], so one that finishes after the reader cleared their sessions cannot put the cleared
     * cookies back.
     */
    val epoch: Long get() = 0L

    /**
     * [save] unless sessions were forgotten since [readAtEpoch] was read from [epoch]: the session is then dropped and this
     * succeeds, because the reader asked for exactly that. A store overrides it to check and save under one lock.
     */
    suspend fun saveIfCurrent(
        session: ChallengeSession,
        readAtEpoch: Long,
    ): Outcome<Unit> = if (epoch != readAtEpoch) Outcome.Success(Unit) else save(session)

    /**
     * Forgets [origin]. The cookies leave the `SecretStore` first and the row and the memory entry after, so a refusal
     * fails with [AppError.Storage] and changes nothing: the session is still saved, the caller says so, and calling
     * again finishes the job. Succeeds when there is no session.
     */
    suspend fun invalidate(origin: String): Outcome<Unit>

    /** Forgets every site, for a reader's "clear saved logins and browser data", with the same order and failure as [invalidate]. */
    suspend fun invalidateAll(): Outcome<Unit>
}
