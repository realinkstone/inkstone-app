package moe.boundless.desktop.ui.navsettings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import moe.boundless.desktop.ui.rememberHolder
import moe.boundless.desktop.ui.settings.SettingsMintPage
import moe.boundless.desktop.ui.shell.DesktopTabs
import moe.boundless.feature.shell.NavigationSettingsEvent
import moe.boundless.feature.shell.NavigationSettingsViewModel
import moe.boundless.ui.app.settings.navigation.NavigationPlatform
import org.koin.core.parameter.parametersOf
import moe.boundless.ui.app.settings.navigation.NavigationSettingsScreen as MintNavigationSettingsScreen

/** The sidebar is docked beside the page, so the desktop has no bar to hide, no Continue button and no sidebar choice to offer. */
private val DESKTOP_PLATFORM =
    NavigationPlatform(
        offersHideBarOnScroll = false,
        offersContinueButton = false,
        offersCompactBar = false,
        offersSidebarChoice = false,
        compactBar = false,
        sidebarLooks = emptyList(),
        sidebarLook = "",
    )

/** The Navigation page: the shared Mint screen. */
@Composable
internal fun NavigationSettingsScreen() {
    val holder = rememberHolder<NavigationSettingsViewModel>(parameters = { parametersOf(DesktopTabs.DESKTOP_RULES) })
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: NavigationSettingsEvent -> holder.onEvent(event) } }
    SettingsMintPage { padding, animate, onBack ->
        MintNavigationSettingsScreen(
            state,
            send,
            onBack,
            DESKTOP_PLATFORM,
            onCompactBar = {},
            onSidebarLook = {},
            contentPadding = padding,
            animate = animate,
        )
    }
}
