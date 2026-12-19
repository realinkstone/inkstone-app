package moe.boundless.data.account

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.network.UserAgentQualifier
import moe.boundless.data.account.leaderboard.DefaultLeaderboardRepository
import moe.boundless.data.account.leaderboard.LeaderboardRepository
import moe.boundless.data.account.push.DefaultDeviceTokens
import moe.boundless.data.account.push.DeviceTokens
import moe.boundless.data.account.sync.CloudHistoryApi
import moe.boundless.data.account.sync.CloudLibraryApi
import moe.boundless.data.account.sync.CloudShelvesApi
import moe.boundless.data.account.sync.DefaultAccountStreakSource
import moe.boundless.data.account.sync.DefaultLibrarySync
import moe.boundless.data.account.sync.DefaultReadStateCloud
import moe.boundless.data.account.sync.LibrarySync
import moe.boundless.data.account.sync.ReadStateCloud
import moe.boundless.data.account.tracking.DefaultTrackingCloud
import moe.boundless.data.account.tracking.TrackingCloud
import moe.boundless.data.content.AccountGate
import moe.boundless.data.library.AccountStreakSource
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Wiring for the account. It needs the `HttpTransport` and the user agent of `networkModule`, the `SecretStore` of
 * `securityModule` and the `Clock` of `commonModule`. An `AdvancedContentSink` is bound by whoever owns the preference store.
 * Library sync also needs the `LibraryBackup` and `LibraryRepository` of `libraryModule`. It also binds the [AccountGate], so it must be loaded after `contentModule`, which binds the signed out default.
 */
public val accountDataModule: Module =
    module {
        single<AccountRepository> {
            val agent: String = get(UserAgentQualifier)
            DefaultAccountRepository(
                auth = GoTrueClient(transport = get(), userAgent = agent, clock = get()),
                api = AccountApi(transport = get(), userAgent = agent),
                store = SessionStore(get()),
                clock = get(),
                advancedContent = getOrNull<AdvancedContentSink>() ?: AdvancedContentSink { },
            )
        }
        single<LibrarySync> {
            DefaultLibrarySync(
                accounts = get(),
                cloud = CloudLibraryApi(transport = get(), userAgent = get(UserAgentQualifier)),
                shelves = CloudShelvesApi(transport = get(), userAgent = get(UserAgentQualifier)),
                reading = CloudHistoryApi(transport = get(), userAgent = get(UserAgentQualifier)),
                history = getOrNull(),
                linked = getOrNull(),
                backup = get(),
                library = get(),
                store = get(),
                sources = get(),
                clock = get(),
            )
        }
        single<ReadStateCloud> {
            DefaultReadStateCloud(accounts = get(), api = CloudHistoryApi(transport = get(), userAgent = get(UserAgentQualifier)))
        }
        // Replaces the quiet default of the library module: the Stats tab and the widgets show the server's streak.
        single<AccountStreakSource> {
            DefaultAccountStreakSource(
                accounts = get(),
                transport = get(),
                userAgent = get(UserAgentQualifier),
                scope = CoroutineScope(SupervisorJob() + get<DispatcherProvider>().default),
            )
        }
        single<LeaderboardRepository> {
            DefaultLeaderboardRepository(accounts = get(), transport = get(), userAgent = get(UserAgentQualifier))
        }
        single<TrackingCloud> {
            DefaultTrackingCloud(accounts = get(), transport = get(), userAgent = get(UserAgentQualifier), clock = get())
        }
        single<DeviceTokens> {
            DefaultDeviceTokens(accounts = get(), transport = get(), userAgent = get(UserAgentQualifier), clock = get())
        }
        // Replaces the signed out gate that `contentModule` binds: the content rules now read the real account.
        single<AccountGate> {
            val accounts: AccountRepository = get()
            object : AccountGate {
                override val signedIn = accounts.signedIn
            }
        }
    }
