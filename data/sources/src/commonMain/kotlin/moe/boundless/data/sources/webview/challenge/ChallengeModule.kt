package moe.boundless.data.sources.webview.challenge

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import moe.boundless.core.common.AppForeground
import moe.boundless.core.preferences.NetworkPreferences
import moe.boundless.core.webview.ChallengeSolver
import moe.boundless.data.sources.webview.ChallengeSessionStore
import moe.boundless.data.sources.webview.SourceSessions
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Wiring for the challenge coordinator, the session store and `SourceSessions`. The store needs the `BoundlessDatabase`
 * of `core/database`, the `SecretStore` of `core/security` and the `DispatcherProvider`, `ErrorLog` and `Clock` of
 * `core/common`. The coordinator and the sessions facade read the `WebViewHostRegistry` of `core/webview`, and the
 * facade empties the `SourceHttpClient`'s response cache. [RetryOfferPolicy] is one instance, so its three minute cooldown
 * is shared by every screen that offers a manual check.
 */
internal val webViewChallengeModule: Module =
    module {
        single<ChallengeSessionStore> {
            SqlChallengeSessionStore(database = get(), secrets = get(), dispatchers = get(), errorLog = get(), clock = get())
        }
        single { SecurityStatusBoard(clock = get()) }
        single<ChallengeSolver> {
            ChallengeCoordinator(
                sessions = get(),
                webView = get(),
                dispatchers = get(),
                errorLog = get(),
                clock = get(),
                board = get(),
                autoOpen = autoOpenSetting(),
            )
        }
        single<SecurityChecks> {
            DefaultSecurityChecks(
                sessions = get(),
                board = get(),
                solver = get(),
                webView = get(),
                autoOpen = autoOpenSetting(),
                clock = get(),
            )
        }
        single {
            KeepSitesVerified(
                sessions = get(),
                solver = get(),
                webView = get(),
                preferences = get(),
                board = get(),
                errorLog = get(),
                clock = get(),
                dispatchers = get(),
                inFront = getOrNull<AppForeground>()?.isForeground ?: MutableStateFlow(true),
            )
        }
        single<SourceSessions> { DefaultSourceSessions(store = get(), webView = get(), httpClient = get(), clock = get()) }
        single { RetryOfferPolicy() }
    }

/** Open the Browser for Me, read from the network preferences. Without them the browser stays closed. */
private fun org.koin.core.scope.Scope.autoOpenSetting(): Flow<Boolean> =
    getOrNull<NetworkPreferences>()?.settings?.map { it.autoOpenSecurityChecks }?.distinctUntilChanged() ?: flowOf(false)
