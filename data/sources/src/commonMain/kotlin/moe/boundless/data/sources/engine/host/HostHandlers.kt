package moe.boundless.data.sources.engine.host

import moe.boundless.core.common.DefaultDispatcherProvider
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.data.sources.engine.HostChannelHandler

/**
 * The handlers for every channel that reaches outside the script: requests, rate limits, state, descrambling, web view
 * scripts and browser verification. The engine adds `settle`, `console` and `timer` itself. The handlers keep no state of
 * their own: everything they use comes with the message's context, so one list serves every engine.
 *
 * [dispatchers] is where the descrambler's heavy work runs.
 */
internal fun defaultHostHandlers(dispatchers: DispatcherProvider = DefaultDispatcherProvider): List<HostChannelHandler> =
    listOf(
        RequestHandler(),
        RateLimitHandler(),
        StateStoreHandler(),
        StateRetrieveHandler(),
        DescrambleHandler(dispatchers),
        VerifyHandler(),
        WebViewHandler(),
    )
