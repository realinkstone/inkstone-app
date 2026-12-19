package moe.boundless.core.network

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import moe.boundless.core.common.DispatcherProvider
import org.koin.core.module.Module
import org.koin.core.qualifier.named
import org.koin.dsl.module

/** Qualifier for the user agent string, supplied by each app so it can carry its own version. */
public val UserAgentQualifier: org.koin.core.qualifier.Qualifier = named("userAgent")

/**
 * Binds the app's shared [HttpFetcher] and the source engine's [HttpTransport]. The two use separate clients: the
 * transport's keeps no cookies, no cache and no user agent of its own.
 */
public val networkModule: Module =
    module {
        single { createHttpClient(userAgent = get(UserAgentQualifier)) }
        single<HttpFetcher> { KtorHttpFetcher(get()) }
        single<ConnectionTester> { TransportConnectionTester(get(), get(UserAgentQualifier)) }
        single<HttpTransport> {
            KtorHttpTransport(
                createClient = { createTransportClient() },
                scope = CoroutineScope(SupervisorJob() + get<DispatcherProvider>().default),
            )
        }
    }
