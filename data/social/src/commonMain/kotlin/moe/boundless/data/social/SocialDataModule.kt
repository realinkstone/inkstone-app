package moe.boundless.data.social

import moe.boundless.core.network.UserAgentQualifier
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Wiring for community. It needs the `HttpTransport` and user agent of `networkModule` and a [CommunityAuth], which the feature
 * layer binds to the account.
 */
public val socialDataModule: Module =
    module {
        single { CommunityHttp(auth = get(), transport = get(), userAgent = get(UserAgentQualifier)) }
        single<FriendsRepository> { DefaultFriendsRepository(get()) }
        single<GuildsRepository> { DefaultGuildsRepository(get()) }
        single<CommunityBoardsRepository> { DefaultCommunityBoardsRepository(get()) }
        single<SharesRepository> { DefaultSharesRepository(get()) }
    }
