package moe.boundless.kmp.navsettings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.feature.shell.NavigationSettingsEvent
import moe.boundless.feature.shell.NavigationSettingsViewModel
import moe.boundless.kmp.R
import moe.boundless.kmp.ui.MintPage
import moe.boundless.ui.app.settings.navigation.NavigationChoice
import moe.boundless.ui.app.settings.navigation.NavigationPlatform
import moe.boundless.ui.app.settings.navigation.NavigationSettingsScreen
import org.koin.compose.viewmodel.koinViewModel

private const val STANDARD = "standard"
private const val CINEMATIC = "cinematic"

/** The Navigation page over the shared Mint [NavigationSettingsScreen]; the sidebar choice and look show in a tablet sized window. */
@Composable
fun NavigationSettingsRoute(onBack: () -> Unit) {
    val viewModel = koinViewModel<NavigationSettingsViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (NavigationSettingsEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    val window = LocalWindowInfo.current.containerDpSize
    val sidebar = showsSidebarChoice(window.width.value, window.height.value)
    val cinematic = rememberCinematicSidebar()
    val standardTitle = stringResource(R.string.navsettings_sidebar_style_standard)
    val cinematicTitle = stringResource(R.string.navsettings_sidebar_style_cinematic)
    val platform =
        NavigationPlatform(
            offersHideBarOnScroll = true,
            offersContinueButton = true,
            offersCompactBar = false,
            offersSidebarChoice = sidebar,
            compactBar = false,
            sidebarLooks =
                if (sidebar) {
                    listOf(
                        NavigationChoice(STANDARD, standardTitle, null),
                        NavigationChoice(CINEMATIC, cinematicTitle, null),
                    )
                } else {
                    emptyList()
                },
            sidebarLook = if (cinematic.on) CINEMATIC else STANDARD,
        )
    MintPage { padding, animate ->
        NavigationSettingsScreen(
            state,
            onEvent,
            onBack,
            platform,
            onCompactBar = {},
            onSidebarLook = { cinematic.set(it == CINEMATIC) },
            contentPadding = padding,
            animate = animate,
        )
    }
}
