package moe.boundless.data.sources.webview.challenge

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import moe.boundless.core.common.AppError
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.security.SecretStore
import moe.boundless.data.sources.SecretKeys
import moe.boundless.data.sources.webview.ChallengeMode
import moe.boundless.data.sources.webview.ChallengeSession
import moe.boundless.data.sources.webview.ChallengeSessionStore
import kotlin.time.Clock

/**
 * [ChallengeSessionStore] in memory, over the `challengeSessionEntity` table (migration 2) and the `SecretStore`. A row
 * holds what is not secret (the agent, the mode and the times); the cookies, which are a login, live in the
 * `SecretStore` under [SecretKeys.sessionCookies]. No table ever holds one.
 *
 * Memory is what requests read, so the common case costs no query. A site is looked up in SQLite once, the first time
 * it is asked about, and the answer, including "none", is kept. A row whose cookies cannot be read is no session: a
 * restored Android backup keeps the database but not the secrets file, a reset Keystore cannot open what it sealed, and
 * a request must never go out with an empty `Cookie` header. Such an orphan row stays until the next [save] replaces it
 * or [invalidate] removes it. A read the `SecretStore` refuses (a locked keychain) is logged and also reads as no
 * session, but is not remembered, so the session comes back once the keychain opens.
 *
 * Writes follow the order that leaves nothing half done. [save] puts the session in memory, then its cookies in the
 * `SecretStore`, then the row. [invalidate] and [invalidateAll] remove the cookies first and the row and the memory
 * entry after, so a refusal changes nothing. All writes and the first look-up of a site share one lock, so a look-up
 * can never put an old row back over a newer save.
 */
internal class SqlChallengeSessionStore(
    database: BoundlessDatabase,
    private val secrets: SecretStore,
    private val dispatchers: DispatcherProvider,
    private val errorLog: ErrorLog,
    private val clock: Clock,
) : ChallengeSessionStore {
    private val queries = database.challengeSessionEntityQueries
    private val lock = Mutex()

    /** Every site asked about so far. A null value is "looked, found none", so a site without a session costs one query. */
    private val remembered = MutableStateFlow<Map<String, ChallengeSession?>>(emptyMap())
    private val changes = MutableStateFlow(0)
    private val forgotten = MutableStateFlow(0L)

    override val epoch: Long get() = forgotten.value

    override suspend fun sessionFor(origin: String): ChallengeSession? {
        val known = remembered.value
        if (origin in known) return live(known[origin])
        return lock.withLock {
            val again = remembered.value
            if (origin in again) live(again[origin]) else load(origin)
        }
    }

    override fun observe(origin: String): Flow<ChallengeSession?> = changes.map { sessionFor(origin) }.distinctUntilChanged()

    override fun observeAll(): Flow<List<ChallengeSession>> =
        changes
            .map {
                val origins =
                    when (val read = sql(COULD_NOT_READ) { queries.selectAll { origin, _, _, _, _ -> origin }.executeAsList() }) {
                        is Outcome.Failure -> emptyList()
                        is Outcome.Success -> read.value
                    }
                origins.mapNotNull { sessionFor(it) }
            }.distinctUntilChanged()

    override suspend fun saveIfCurrent(
        session: ChallengeSession,
        readAtEpoch: Long,
    ): Outcome<Unit> =
        lock.withLock {
            if (epoch != readAtEpoch) Outcome.Success(Unit) else saveLocked(session)
        }

    override suspend fun save(session: ChallengeSession): Outcome<Unit> = lock.withLock { saveLocked(session) }

    private suspend fun saveLocked(session: ChallengeSession): Outcome<Unit> {
        remembered.update { it + (session.origin to session) }
        announceChange()
        val stored = secrets.put(SecretKeys.sessionCookies(session.origin), session.cookieHeader)
        if (stored is Outcome.Failure) return stored
        return write(COULD_NOT_KEEP) {
            queries.upsert(
                session.origin,
                session.userAgent,
                session.mode.name,
                session.solvedAtEpochMillis,
                session.expiresAtEpochMillis,
            )
        }
    }

    override suspend fun invalidate(origin: String): Outcome<Unit> =
        lock.withLock {
            forgotten.update { it + 1 }
            val removed = secrets.remove(SecretKeys.sessionCookies(origin))
            if (removed is Outcome.Failure) return@withLock removed
            val deleted = write(COULD_NOT_FORGET) { queries.deleteByOrigin(origin) }
            if (deleted is Outcome.Success) {
                remembered.update { it + (origin to null) }
                announceChange()
            }
            deleted
        }

    override suspend fun invalidateAll(): Outcome<Unit> =
        lock.withLock {
            forgotten.update { it + 1 }
            val removed = secrets.removeAllWithPrefix(SecretKeys.ALL_SESSION_COOKIES)
            if (removed is Outcome.Failure) return@withLock removed
            val deleted = write(COULD_NOT_FORGET) { queries.deleteAll() }
            if (deleted is Outcome.Success) {
                remembered.value = emptyMap()
                announceChange()
            }
            deleted
        }

    /** Reads the row and its cookies. Called with the lock held. */
    private suspend fun load(origin: String): ChallengeSession? {
        val row =
            when (val read = sql(COULD_NOT_READ) { queries.selectByOrigin(origin, ::bareSession).executeAsOneOrNull() }) {
                is Outcome.Failure -> return null
                is Outcome.Success -> read.value
            }
        // An expired row is judged before its cookies are fetched: a keychain read is the costly part.
        if (row == null || row.isExpired(nowMillis())) return remember(origin, null)
        val cookies =
            when (val read = secrets.get(SecretKeys.sessionCookies(origin))) {
                is Outcome.Failure -> {
                    errorLog.record("Could not read the saved ${hostOfOrigin(origin)} session: ${read.error.message}", LogLevel.Warning)
                    return null
                }

                is Outcome.Success -> {
                    read.value
                }
            }
        if (cookies.isNullOrBlank()) return remember(origin, null)
        return remember(origin, row.copy(cookieHeader = cookies))
    }

    private fun remember(
        origin: String,
        session: ChallengeSession?,
    ): ChallengeSession? {
        remembered.update { it + (origin to session) }
        return session
    }

    private fun live(session: ChallengeSession?): ChallengeSession? = session?.takeUnless { it.isExpired(nowMillis()) }

    private fun nowMillis(): Long = clock.now().toEpochMilliseconds()

    private fun announceChange() = changes.update { it + 1 }

    /** A row has no cookies; they are read from the `SecretStore` and put in. */
    private fun bareSession(
        origin: String,
        userAgent: String,
        mode: String,
        solvedAtEpochMillis: Long,
        expiresAtEpochMillis: Long?,
    ) = ChallengeSession(
        origin = origin,
        cookieHeader = "",
        userAgent = userAgent,
        mode = ChallengeMode.entries.firstOrNull { it.name == mode } ?: ChallengeMode.CookieBridge,
        solvedAtEpochMillis = solvedAtEpochMillis,
        expiresAtEpochMillis = expiresAtEpochMillis,
    )

    private suspend fun write(
        failureMessage: String,
        block: () -> Unit,
    ): Outcome<Unit> = sql(failureMessage, block)

    /** SQLite refusing (a full disk) becomes the failure the caller sees; only cancellation is thrown. */
    @Suppress("TooGenericExceptionCaught")
    private suspend fun <T> sql(
        failureMessage: String,
        block: () -> T,
    ): Outcome<T> =
        withContext(dispatchers.io) {
            try {
                Outcome.Success(block())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                errorLog.record("$failureMessage ${failure.message.orEmpty()}".trim(), LogLevel.Error)
                Outcome.Failure(AppError.Storage(failureMessage))
            }
        }

    private companion object {
        const val COULD_NOT_KEEP = "Could not keep the session. The device storage may be full."
        const val COULD_NOT_FORGET = "Could not forget the session."
        const val COULD_NOT_READ = "Could not read the saved sessions."
    }
}
