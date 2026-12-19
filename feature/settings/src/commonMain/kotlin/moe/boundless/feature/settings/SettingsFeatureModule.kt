package moe.boundless.feature.settings

import kotlinx.coroutines.flow.first
import moe.boundless.core.network.UserAgentQualifier
import moe.boundless.core.preferences.ContentPreferences
import moe.boundless.data.account.AccountRepository
import moe.boundless.data.account.AdvancedContentSink
import moe.boundless.data.account.accountDataModule
import moe.boundless.data.downloads.DownloadStore
import moe.boundless.data.library.ReadingHistory
import moe.boundless.data.local.LocalLibrary
import moe.boundless.data.local.localDataModule
import moe.boundless.data.moderation.moderationDataModule
import moe.boundless.data.servers.serversDataModule
import moe.boundless.data.translation.translationDataModule
import moe.boundless.data.tts.NoVoicePlayground
import moe.boundless.data.tts.VoicePlayground
import moe.boundless.data.upscale.upscaleDataModule
import moe.boundless.feature.settings.account.AccountAutoSync
import moe.boundless.feature.settings.account.AccountViewModel
import moe.boundless.feature.settings.appearance.AppearanceViewModel
import moe.boundless.feature.settings.appearance.LookEnvironmentHub
import moe.boundless.feature.settings.appearance.LookService
import moe.boundless.feature.settings.cards.CardBadgesViewModel
import moe.boundless.feature.settings.cards.LibraryCardsViewModel
import moe.boundless.feature.settings.discord.DiscordSettingsViewModel
import moe.boundless.feature.settings.errorlog.ErrorLogViewModel
import moe.boundless.feature.settings.frame.FrameRateViewModel
import moe.boundless.feature.settings.leaderboard.LeaderboardViewModel
import moe.boundless.feature.settings.local.LocalFilesViewModel
import moe.boundless.feature.settings.local.folders.LibraryFoldersViewModel
import moe.boundless.feature.settings.moderation.ModerationViewModel
import moe.boundless.feature.settings.network.NetworkViewModel
import moe.boundless.feature.settings.network.security.SecurityChecksViewModel
import moe.boundless.feature.settings.network.security.SiteVerifier
import moe.boundless.feature.settings.notifications.NoNotificationsPlatform
import moe.boundless.feature.settings.notifications.NoPushClient
import moe.boundless.feature.settings.notifications.NotificationsPlatform
import moe.boundless.feature.settings.notifications.NotificationsViewModel
import moe.boundless.feature.settings.notifications.PushClient
import moe.boundless.feature.settings.notifications.PushRegistration
import moe.boundless.feature.settings.notifications.ReminderPlans
import moe.boundless.feature.settings.onboarding.OnboardingViewModel
import moe.boundless.feature.settings.panorama.CoverPanoramaViewModel
import moe.boundless.feature.settings.permissions.NoPermissionsPlatform
import moe.boundless.feature.settings.permissions.PermissionsPlatform
import moe.boundless.feature.settings.permissions.PermissionsViewModel
import moe.boundless.feature.settings.search.SettingsPlatform
import moe.boundless.feature.settings.search.SettingsSearchViewModel
import moe.boundless.feature.settings.series.SeriesPageViewModel
import moe.boundless.feature.settings.storage.StorageViewModel
import moe.boundless.feature.settings.textreplace.TextReplaceViewModel
import moe.boundless.feature.settings.translation.TranslationViewModel
import moe.boundless.feature.settings.tts.TtsViewModel
import moe.boundless.feature.settings.updates.AppUpdatesViewModel
import moe.boundless.feature.settings.updates.GithubReleaseChecker
import moe.boundless.feature.settings.updates.ReleaseChecker
import moe.boundless.feature.settings.updates.UpdateCenter
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Binds the Settings state holders. An app lists it with the other feature modules. The look service and its environment hub
 * are single because the whole app shares one look; the app root starts the service. The account's data module comes with it: the
 * Account page is the only screen that needs it so far.
 */
public val settingsFeatureModule: Module =
    module {
        includes(accountDataModule, moderationDataModule, localDataModule, serversDataModule, translationDataModule, upscaleDataModule)
        // The account's entitlement lands in the content preferences, which lift the restricted floor.
        single<AdvancedContentSink> {
            val content: ContentPreferences = get()
            AdvancedContentSink { unlocked -> content.setUnrestrictedUnlocked(unlocked) }
        }
        factory { SettingsViewModel(get(), get(), get(), get(), get(), getOrNull()) }
        single { LookEnvironmentHub() }
        single { LookService(get(), get(), get(), get()) }
        factory { AppearanceViewModel(get(), get(), get(), getOrNull(), getOrNull()) }
        factory { OnboardingViewModel(get(), get()) }
        factory { DiscordSettingsViewModel(get()) }
        factory { LeaderboardViewModel(get()) }
        single<ReleaseChecker> { GithubReleaseChecker(get(), get(UserAgentQualifier)) }
        single { UpdateCenter(get(), get(), get()) }
        factory { AppUpdatesViewModel(get()) }
        factory { AccountViewModel(get(), get(), getOrNull(), getOrNull(), getOrNull()) }
        single { AccountAutoSync(get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }
        factory { NetworkViewModel(get(), get(), getOrNull()) }
        factory { TtsViewModel(get(), get(), getOrNull<VoicePlayground>() ?: NoVoicePlayground) }
        factory { SecurityChecksViewModel(get()) }
        single { SiteVerifier(get(), get()) }
        factory { CoverPanoramaViewModel(get()) }
        factory { ModerationViewModel(get(), get()) }
        factory { FrameRateViewModel(get()) }
        factory { ErrorLogViewModel(get(), get(), get(), get()) }
        factory { LocalFilesViewModel(get(), get(), get(), watchedFolders = getOrNull()) }
        factory { LibraryFoldersViewModel(get(), get(), get()) }
        factory {
            moe.boundless.feature.settings.servers
                .ServersViewModel(get(), get())
        }
        factory { TranslationViewModel(get(), get(), get(), get(), get(), get(), get(), get()) }
        factory { TextReplaceViewModel(get(), get(), get(), get()) }
        factory {
            NotificationsViewModel(
                get(),
                get<ReadingHistory>().records,
                getOrNull<NotificationsPlatform>() ?: NoNotificationsPlatform,
                get(),
                get(),
            )
        }
        factory { PermissionsViewModel(getOrNull<PermissionsPlatform>() ?: NoPermissionsPlatform) }
        single { PushRegistration(get(), get(), getOrNull<PushClient>() ?: NoPushClient, get<AccountRepository>().signedIn) }
        single { ReminderPlans(get(), get<ReadingHistory>().records, get()) }
        factory { CardBadgesViewModel(get()) }
        factory { LibraryCardsViewModel(get(), getOrNull()) }
        factory { SeriesPageViewModel(get(), get()) }
        factory {
            StorageViewModel(
                { get<DownloadStore>().observeTotalBytes().first() },
                { get<LocalLibrary>().totalBytes() },
                get(),
                get(),
                getOrNull(),
                getOrNull(),
                getOrNull(),
                getOrNull(),
            )
        }
        // The platform is the one thing only the app knows, so it is passed in when the screen is made.
        factory { params -> SettingsSearchViewModel(params.get<SettingsPlatform>()) }
    }
