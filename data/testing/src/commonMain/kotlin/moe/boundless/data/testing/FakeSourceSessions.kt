package moe.boundless.data.testing

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.data.sources.webview.SourceSessions

/**
 * A [SourceSessions] over a set of site addresses a test marks as logged in. [logInGate], [forgetGate] and
 * [forgetAllGate] hold the matching call open, to look at a busy flag or to leave the screen while it is in flight. A call
 * is recorded before it waits, and a gate is used once: after it completes, later calls pass.
 */
public class FakeSourceSessions : SourceSessions {
    private val loggedIn = MutableStateFlow<Set<String>>(emptySet())

    /** What [logIn] answers: true saves a session, false is the reader backing out. */
    public var logInResult: Outcome<Boolean> = Outcome.Success(true)

    /** Fails [forget] with this error while set. */
    public var forgetFailure: AppError? = null

    /** Fails [forgetAll] with this error while set. */
    public var forgetAllFailure: AppError? = null

    /** Holds [logIn] open until completed. */
    public var logInGate: CompletableDeferred<Unit>? = null

    /** Holds [forget] open until completed. */
    public var forgetGate: CompletableDeferred<Unit>? = null

    /** Holds [forgetAll] open until completed. */
    public var forgetAllGate: CompletableDeferred<Unit>? = null

    /** The sites logged in to, in order. */
    public val logIns: MutableList<String> = mutableListOf()

    /** The sites forgotten, in order. */
    public val forgets: MutableList<String> = mutableListOf()

    /** How many times every login was forgotten. */
    public var forgetAllCalls: Int = 0
        private set

    /** Marks [siteUrl] as having a saved login. */
    public fun markLoggedIn(siteUrl: String) {
        loggedIn.value = loggedIn.value + siteUrl
    }

    override fun hasSession(siteUrl: String): Flow<Boolean> = loggedIn.map { siteUrl in it }

    override suspend fun logIn(siteUrl: String): Outcome<Boolean> {
        logIns += siteUrl
        logInGate?.await()
        if ((logInResult as? Outcome.Success)?.value == true) markLoggedIn(siteUrl)
        return logInResult
    }

    override suspend fun forget(siteUrl: String): Outcome<Unit> {
        forgets += siteUrl
        forgetGate?.await()
        forgetFailure?.let { return Outcome.Failure(it) }
        loggedIn.value = loggedIn.value - siteUrl
        return Outcome.Success(Unit)
    }

    override suspend fun forgetAll(): Outcome<Unit> {
        forgetAllCalls += 1
        forgetAllGate?.await()
        forgetAllFailure?.let { return Outcome.Failure(it) }
        loggedIn.value = emptySet()
        return Outcome.Success(Unit)
    }
}
