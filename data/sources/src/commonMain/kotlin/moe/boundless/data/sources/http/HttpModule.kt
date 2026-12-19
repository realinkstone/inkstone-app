package moe.boundless.data.sources.http

import org.koin.core.module.Module
import org.koin.dsl.binds
import org.koin.dsl.module
import kotlin.reflect.KClass

/**
 * Wiring for the source HTTP client, the screens' refresh seam over its cache, and rate lanes. `RateLanes` and `RateLaneStatuses` are bound to one single instance,
 * so the status a screen reads is the lane the engine paces on. The client needs the `HttpTransport` of `core/network`,
 * the `ChallengeSessionStore` and `ChallengeSolver` of the challenge module, the `WebViewHostRegistry` of `core/webview`,
 * and the `ErrorLog` and `Clock` of `core/common`.
 */
internal val sourceHttpModule: Module =
    module {
        single<SourceHttpClient> {
            DefaultSourceHttpClient(
                transport = get(),
                sessions = get(),
                solver = get(),
                webView = get(),
                errorLog = get(),
                clock = get(),
            )
        }
        single<ResponseCacheInvalidator> { ResponseCacheInvalidator { get<SourceHttpClient>().invalidateAll() } }
        single { DefaultRateLanes(clock = get()) } binds arrayOf<KClass<*>>(RateLanes::class, RateLaneStatuses::class)
    }
