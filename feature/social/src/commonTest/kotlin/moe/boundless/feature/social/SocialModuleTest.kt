package moe.boundless.feature.social

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.network.UserAgentQualifier
import moe.boundless.core.testing.FakeHttpTransport
import moe.boundless.data.account.AccountRepository
import moe.boundless.data.account.AccountState
import moe.boundless.feature.social.friends.FriendPrivacyViewModel
import moe.boundless.feature.social.friends.FriendRequestsViewModel
import moe.boundless.feature.social.friends.FriendsListViewModel
import moe.boundless.feature.social.friends.TitleFriendsStripViewModel
import moe.boundless.feature.social.friends.UserProfileActionsViewModel
import moe.boundless.feature.social.guilds.ApplySheetViewModel
import moe.boundless.feature.social.guilds.DiscoverViewModel
import moe.boundless.feature.social.guilds.GuildLookEditorViewModel
import moe.boundless.feature.social.guilds.GuildPageViewModel
import moe.boundless.feature.social.guilds.GuildSettingsViewModel
import moe.boundless.feature.social.guilds.MembersViewModel
import moe.boundless.feature.social.guilds.RanksEditorViewModel
import moe.boundless.feature.social.guilds.RequestsQueueViewModel
import moe.boundless.feature.social.guilds.SeasonEndedViewModel
import moe.boundless.feature.social.home.CommunityHomeViewModel
import org.koin.core.parameter.parametersOf
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.time.Clock

/** The account the graph needs only for its token. */
private class TokenOnlyAccount(
    private val token: String?,
) : AccountRepository {
    override val state: StateFlow<AccountState> get() = error("not used")
    override val signedIn: StateFlow<Boolean> = MutableStateFlow(token != null)

    override suspend fun accessToken(): String? = token

    override suspend fun restore() = error("not used")

    override suspend fun signIn(
        identifier: String,
        password: String,
        captchaToken: String,
    ) = error("not used")

    override suspend fun signOut() = error("not used")

    override suspend fun refreshProfile() = error("not used")

    override suspend fun redeemUnrestrictedCode(code: String) = error("not used")

    override suspend fun register(input: moe.boundless.data.account.RegisterInput) = error("not used")

    override suspend fun deleteAccount(password: String) = error("not used")

    override suspend fun updateProfile(changes: moe.boundless.data.account.ProfileChanges) = error("not used")

    override suspend fun setProfileImage(
        kind: moe.boundless.data.account.ProfileImageKind,
        bytes: ByteArray,
        mime: String,
    ) = error("not used")

    override suspend fun removeProfileImage(kind: moe.boundless.data.account.ProfileImageKind) = error("not used")

    override suspend fun requestDiscordLinkCode() = error("not used")

    override suspend fun unlinkDiscord() = error("not used")
}

class SocialModuleTest {
    @Test
    fun `every screen can be made from the module and the token reaches the request`() =
        runSocialTest { d ->
            val transport = FakeHttpTransport { FakeHttpTransport.ok("""{"entries":[],"items":[],"friends":[],"counts":{}}""") }
            val koin =
                koinApplication {
                    modules(
                        module {
                            single<HttpTransport> { transport }
                            single(UserAgentQualifier) { "UA" }
                            single<Clock> { Clock.System }
                            single<AccountRepository> { TokenOnlyAccount("secret") }
                        },
                        socialFeatureModule,
                    )
                }.koin
            val made =
                listOf(
                    koin.get<CommunityHomeViewModel>(),
                    koin.get<FriendsListViewModel>(),
                    koin.get<FriendRequestsViewModel>(),
                    koin.get<FriendPrivacyViewModel>(),
                    koin.get<UserProfileActionsViewModel> { parametersOf("bo", false) },
                    koin.get<TitleFriendsStripViewModel> { parametersOf("mgd:solo") },
                    koin.get<DiscoverViewModel>(),
                    koin.get<GuildPageViewModel> { parametersOf("night") },
                    koin.get<GuildPageViewModel>(),
                    koin.get<ApplySheetViewModel> { parametersOf("night") },
                    koin.get<RequestsQueueViewModel> { parametersOf("night") },
                    koin.get<RanksEditorViewModel> { parametersOf("night") },
                    koin.get<GuildSettingsViewModel> { parametersOf("night") },
                    koin.get<GuildLookEditorViewModel> { parametersOf("night") },
                    koin.get<MembersViewModel> { parametersOf("night") },
                    koin.get<SeasonEndedViewModel>(),
                )
            d.scheduler.advanceUntilIdle()
            assertEquals(16, made.size)
            assertNotNull(transport.requests.firstOrNull())
            assertEquals(setOf("Bearer secret"), transport.requests.mapNotNull { it.headers["Authorization"] }.toSet())
            koin.close()
        }

    @Test
    fun `a signed out graph answers unauthorized without a request`() =
        runSocialTest { d ->
            val transport = FakeHttpTransport()
            val koin =
                koinApplication {
                    modules(
                        module {
                            single<HttpTransport> { transport }
                            single(UserAgentQualifier) { "UA" }
                            single<Clock> { Clock.System }
                            single<AccountRepository> { TokenOnlyAccount(null) }
                        },
                        socialFeatureModule,
                    )
                }.koin
            val vm = koin.get<FriendsListViewModel>()
            d.scheduler.advanceUntilIdle()
            assertEquals(0, transport.requests.size)
            assertEquals(
                "unauthorized",
                vm.state.value.error
                    ?.code,
            )
            koin.close()
        }
}
