package moe.boundless.feature.shell

import kotlinx.coroutines.flow.map
import moe.boundless.core.common.CommunityHandoff
import moe.boundless.core.preferences.AppLockPreferences
import moe.boundless.data.account.AccountRepository
import moe.boundless.data.account.AccountState
import moe.boundless.feature.shell.presence.CoverVetter
import moe.boundless.feature.shell.presence.DiscordIpc
import moe.boundless.feature.shell.presence.DiscordPresenceService
import moe.boundless.feature.shell.presence.NoCoverVetter
import moe.boundless.feature.shell.presence.NoDiscordIpc
import moe.boundless.feature.shell.resume.ResumeStores
import moe.boundless.feature.shell.widgets.NoWidgets
import moe.boundless.feature.shell.widgets.WidgetPublisher
import moe.boundless.feature.shell.widgets.WidgetSnapshotService
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * The shell and the Navigation settings page, and the two mailboxes the platform entry points write to. The mailboxes are
 * singles: the Android activity asks for them by type, and the Apple URL and shortcut handlers through `Services`, which are
 * places outside a module definition that ask Koin for a type (ARCHITECTURE.md). `ShellViewModel` takes `isMac` as its one
 * parameter: `parametersOf(true)` on a Mac, nothing elsewhere. It reads History, the library pages, the read marks, the content
 * rules, the installed sources, the source runtime and the incognito switch for the Continue Reading button, the link and the
 * Mac sidebar, so the graph that lists this module must bind those (the data modules and the preferences do).
 */
public val shellFeatureModule: Module =
    module {
        single { TabSwitchRequests() }
        single { AppLinkRequests() }
        single { HandoffRequests() }
        factory { params ->
            ShellViewModel(
                isMac = params.getOrNull<Boolean>() ?: false,
                layoutPreferences = get(),
                sidebarPreferences = get(),
                tabRequests = get(),
                linkRequests = get(),
                trackerCallbacks = getOrNull(),
                errorLog = get(),
                clock = get(),
                stores =
                    ResumeStores(
                        history = get(),
                        readMarks = get(),
                        pages = get(),
                        content = get(),
                        libraryContent = get(),
                        installed = get(),
                        runtime = get(),
                        incognito = get(),
                    ),
                tracer = get(),
                searchHandoff = get(),
                handoffRequests = get(),
                // A graph without the library feature has no check to start, and a double tap then only selects the tab.
                libraryUpdates = getOrNull(),
                ownUsername = getOrNull<AccountRepository>().let { accounts -> { accounts.signedInUsername() } },
                layers = params.size() > 1 && params.get<Boolean>(1),
                communityHandoff = get(),
            )
        }
        // Like the shell, it takes `parametersOf(true)` where the sidebar is always docked (a Mac, the Windows app), which has room for every tab. A second `true` turns on the layers of a phone bar (Apple), where the shown tabs past the bar's five wait one swipe along it.
        factory { params ->
            NavigationSettingsViewModel(
                get(),
                get(),
                docked = params.getOrNull<Boolean>() ?: false,
                layers = params.size() > 1 && params.get<Boolean>(1),
            )
        }
        // The wire and the cover check are the platform's: the Mac binds both after this module, and every other platform keeps the quiet defaults.
        single<DiscordIpc> { NoDiscordIpc }
        single<CoverVetter> { NoCoverVetter }
        single { DiscordPresenceService(get(), get(), get(), get(), get(), get(), get(), get()) }
        single<WidgetPublisher> { NoWidgets }
        single {
            WidgetSnapshotService(
                get(),
                get(),
                get(),
                get(),
                get(),
                get(),
                get(),
                get(),
                get(),
                get(),
                locked = get<AppLockPreferences>().settings.map { it.isEnabled },
            )
        }
    }

private fun AccountRepository?.signedInUsername(): String? = ((this?.state?.value as? AccountState.SignedIn)?.profile)?.username
