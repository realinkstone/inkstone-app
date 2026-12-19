package moe.boundless.feature.social

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import moe.boundless.core.common.CommunityHandoff
import moe.boundless.core.model.community.ShareBox
import moe.boundless.core.model.community.ShareDraft
import moe.boundless.core.model.community.TitleShare
import moe.boundless.data.account.AccountRepository
import moe.boundless.data.social.CommunityAuth
import moe.boundless.data.social.socialDataModule
import moe.boundless.feature.social.friends.FriendPrivacyViewModel
import moe.boundless.feature.social.friends.FriendRequestsViewModel
import moe.boundless.feature.social.friends.FriendsListViewModel
import moe.boundless.feature.social.friends.TitleFriendsStripViewModel
import moe.boundless.feature.social.friends.UserProfileActionsViewModel
import moe.boundless.feature.social.guilds.ApplySheetViewModel
import moe.boundless.feature.social.guilds.DataStoreSeasonSeenStore
import moe.boundless.feature.social.guilds.DiscoverViewModel
import moe.boundless.feature.social.guilds.GuildLookEditorViewModel
import moe.boundless.feature.social.guilds.GuildPageViewModel
import moe.boundless.feature.social.guilds.GuildSettingsViewModel
import moe.boundless.feature.social.guilds.MembersViewModel
import moe.boundless.feature.social.guilds.MemorySeasonSeenStore
import moe.boundless.feature.social.guilds.RanksEditorViewModel
import moe.boundless.feature.social.guilds.RequestsQueueViewModel
import moe.boundless.feature.social.guilds.SeasonEndedViewModel
import moe.boundless.feature.social.guilds.SeasonSeenStore
import moe.boundless.feature.social.home.CommunityHomeViewModel
import moe.boundless.feature.social.shares.ShareCardViewModel
import moe.boundless.feature.social.shares.ShareInboxViewModel
import moe.boundless.feature.social.shares.ShareSendViewModel
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Binds the Community state holders. An app lists it with the other feature modules, after `settingsFeatureModule`, whose
 * account module it needs for the token. The screens that name a guild, a reader or a title take it as the one parameter:
 * a slug, a username (with whether they are known to be a friend) or a catalog key. The guild page takes none for the reader's
 * own guild. The share screens also need the installed sources, the library and the content rules from the app's graph, and the
 * send sheet takes a `ShareDraft`, the card a `TitleShare` and optionally the `ShareBox` it came from. [SeasonSeenStore] is kept in the app's preferences when the graph has them, else in memory.
 */
public val socialFeatureModule: Module =
    module {
        includes(socialDataModule)
        single<CommunityAuth> {
            val accounts: AccountRepository = get()
            CommunityAuth { accounts.accessToken() }
        }
        single<SeasonSeenStore> { getOrNull<DataStore<Preferences>>()?.let { DataStoreSeasonSeenStore(it) } ?: MemorySeasonSeenStore() }
        factory { CommunityHomeViewModel(get(), get(), getOrNull() ?: CommunityHandoff()) }
        factory { FriendsListViewModel(get()) }
        factory { FriendRequestsViewModel(get()) }
        factory { FriendPrivacyViewModel(get()) }
        factory { params -> UserProfileActionsViewModel(params.get<String>(), params.get<Boolean>(), get()) }
        factory { params -> TitleFriendsStripViewModel(params.get<String>(), get()) }
        factory { DiscoverViewModel(get()) }
        factory { params -> GuildPageViewModel(params.getOrNull<String>(), get(), get()) }
        factory { params -> ApplySheetViewModel(params.get<String>(), get(), get()) }
        factory { params -> RequestsQueueViewModel(params.get<String>(), get()) }
        factory { params -> RanksEditorViewModel(params.get<String>(), get()) }
        factory { params -> GuildSettingsViewModel(params.get<String>(), get()) }
        factory { params -> GuildLookEditorViewModel(params.get<String>(), get()) }
        factory { params -> MembersViewModel(params.get<String>(), get()) }
        factory { SeasonEndedViewModel(get(), get()) }
        factory { params -> ShareSendViewModel(params.get<ShareDraft>(), get(), get(), get(), get()) }
        factory { ShareInboxViewModel(get(), get(), get(), get()) }
        factory { params ->
            ShareCardViewModel(params.get<TitleShare>(), params.getOrNull<ShareBox>() ?: ShareBox.In, get(), get(), get(), get(), get())
        }
    }
