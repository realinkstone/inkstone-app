package moe.boundless.data.sources.webview.challenge

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.parseWebUrl
import moe.boundless.core.webview.LoginRequest
import moe.boundless.core.webview.LoginResult
import moe.boundless.core.webview.WebViewHost
import moe.boundless.core.webview.WebViewHostRegistry
import moe.boundless.data.sources.SourceLimits
import moe.boundless.data.sources.http.SourceHttpClient
import moe.boundless.data.sources.webview.ChallengeSessionStore
import moe.boundless.data.sources.webview.SourceSessions
import kotlin.time.Clock

/**
 * [SourceSessions] over the session store and the installed `WebViewHost`: what the source settings screen and the
 * network screen call. Port of `SourceLoginScreen`, the account section of `ExtensionSettingsScreen` and
 * `clearSavedLoginsAndBrowserData`.
 *
 * A login and a solved Cloudflare check are one record per origin, so [hasSession] is true after either. The host is
 * read from the registry on every call, so a host the UI installs late is still the one used.
 */
internal class DefaultSourceSessions(
    private val store: ChallengeSessionStore,
    private val webView: WebViewHostRegistry,
    private val httpClient: SourceHttpClient,
    private val clock: Clock,
) : SourceSessions {
    override fun hasSession(siteUrl: String): Flow<Boolean> {
        val site = parseWebUrl(siteUrl) ?: return flowOf(false)
        return store.observe(site.origin).map { it != null }.distinctUntilChanged()
    }

    override suspend fun logIn(siteUrl: String): Outcome<Boolean> {
        val site = parseWebUrl(siteUrl) ?: return Outcome.Failure(AppError.InvalidInput(NOT_WEB_ADDRESS))
        val host = webView.host
        val epoch = store.epoch
        val result = captureLogin(host, LoginRequest(url = siteUrl, origin = site.origin, userAgent = host.userAgent))
        val session = sessionFromLogin(site.origin, result, clock.now().toEpochMilliseconds()) ?: return Outcome.Success(false)
        // A refused save leaves the session in memory, so the login works until the app closes and the screen can say so.
        return when (val saved = store.saveIfCurrent(session, epoch)) {
            is Outcome.Success -> Outcome.Success(true)
            is Outcome.Failure -> saved
        }
    }

    override suspend fun forget(siteUrl: String): Outcome<Unit> {
        // An address that is not http or https can have no session.
        val site = parseWebUrl(siteUrl) ?: return Outcome.Success(Unit)
        try {
            return store.invalidate(site.origin)
        } finally {
            // A response kept for 90 seconds was fetched with the cookies just forgotten.
            httpClient.invalidateAll()
        }
    }

    override suspend fun forgetAll(): Outcome<Unit> {
        try {
            val sessions = store.invalidateAll()
            // The web view keeps the cookies a later solve or login capture reads, so it is cleared even when the sessions
            // were not: a login forgotten only here would come back on the next solve.
            val browser = clearBrowserData()
            return if (sessions is Outcome.Failure) sessions else browser
        } finally {
            httpClient.invalidateAll()
        }
    }

    private suspend fun captureLogin(
        host: WebViewHost,
        request: LoginRequest,
    ): LoginResult {
        val answer = CompletableDeferred<LoginResult>()
        val handle = host.captureLogin(request) { answer.complete(it) }
        try {
            return answer.await()
        } catch (cancelled: CancellationException) {
            handle.cancel()
            throw cancelled
        }
    }

    /** True from the host means every part was cleared. A refusal and silence both leave data behind, so both fail. */
    private suspend fun clearBrowserData(): Outcome<Unit> {
        val answer = CompletableDeferred<Boolean>()
        val handle = webView.host.clearBrowserData { answer.complete(it) }
        val cleared =
            try {
                withTimeoutOrNull(SourceLimits.clearBrowserData) { answer.await() }
            } catch (cancelled: CancellationException) {
                handle.cancel()
                throw cancelled
            }
        if (cleared == true) return Outcome.Success(Unit)
        handle.cancel()
        return Outcome.Failure(AppError.Storage("The browser could not clear its saved data."))
    }

    private companion object {
        const val NOT_WEB_ADDRESS = "Only http and https addresses can be logged in to."
    }
}
