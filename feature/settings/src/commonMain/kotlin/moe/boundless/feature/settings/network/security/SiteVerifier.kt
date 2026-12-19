package moe.boundless.feature.settings.network.security

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.data.sources.webview.challenge.SecurityChecks

/**
 * Opens a site's browser so the reader can finish its security check, for the Verify button on a screen that failed because of one.
 * The origin must come from a [moe.boundless.core.common.ScreenError.challengeOrigin], which the engine already checked against the
 * source's allowed hosts, never from text a script chose.
 */
public class SiteVerifier internal constructor(
    private val checks: SecurityChecks,
    dispatchers: DispatcherProvider,
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.default)

    /** Reports whether the check cleared. */
    public fun interface Done {
        public fun onResult(cleared: Boolean)
    }

    /** Opens the browser for [origin] and waits for the reader. True when the check cleared. */
    public suspend fun verify(origin: String): Boolean = checks.verify(origin)

    /** The same as [verify] for Swift, which cannot wait on a coroutine: [done] is called once, on any thread. */
    public fun verifyAsync(
        origin: String,
        done: Done,
    ) {
        scope.launch { done.onResult(checks.verify(origin)) }
    }
}
