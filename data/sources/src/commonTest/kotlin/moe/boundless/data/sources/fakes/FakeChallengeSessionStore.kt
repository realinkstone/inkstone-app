package moe.boundless.data.sources.fakes

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.data.sources.webview.ChallengeSession
import moe.boundless.data.sources.webview.ChallengeSessionStore

/** An in-memory [ChallengeSessionStore]. [nowEpochMillis] decides what counts as expired. */
internal class FakeChallengeSessionStore(
    private val nowEpochMillis: () -> Long = { 0L },
) : ChallengeSessionStore {
    private val sessions = MutableStateFlow<Map<String, ChallengeSession>>(emptyMap())

    /**
     * When set, a save keeps the session in memory and fails with it, as a refusing keystore would for the cookies, and
     * a removal fails and forgets nothing.
     */
    var failure: AppError? = null

    override var epoch: Long = 0L
        private set

    override suspend fun sessionFor(origin: String): ChallengeSession? = live(sessions.value[origin])

    override fun observe(origin: String): Flow<ChallengeSession?> = sessions.map { live(it[origin]) }

    override fun observeAll(): Flow<List<ChallengeSession>> = sessions.map { held -> held.values.mapNotNull { live(it) } }

    override suspend fun save(session: ChallengeSession): Outcome<Unit> {
        sessions.value = sessions.value + (session.origin to session)
        return refusal() ?: Outcome.Success(Unit)
    }

    override suspend fun invalidate(origin: String): Outcome<Unit> {
        epoch += 1
        refusal()?.let { return it }
        sessions.value = sessions.value - origin
        return Outcome.Success(Unit)
    }

    override suspend fun invalidateAll(): Outcome<Unit> {
        epoch += 1
        refusal()?.let { return it }
        sessions.value = emptyMap()
        return Outcome.Success(Unit)
    }

    private fun refusal(): Outcome.Failure? = failure?.let { Outcome.Failure(it) }

    private fun live(session: ChallengeSession?): ChallengeSession? = session?.takeUnless { it.isExpired(nowEpochMillis()) }
}
